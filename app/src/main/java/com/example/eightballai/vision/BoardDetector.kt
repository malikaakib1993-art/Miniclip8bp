package com.example.eightballai.vision

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.example.eightballai.aiming.Ball
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Advanced OpenCV ball detector using:
 * - Dynamic table ROI from TableDetector
 * - Hough Circle Transform scaled to the detected table size
 * - Canny edge perimeter validation
 * - Local non-felt centroid center refinement
 * - HSV color segmentation to classify cue, solid, striped, and black 8 balls
 * - Confidence scoring and duplicate suppression
 */
object BoardDetector {

    private const val TAG = "BoardDetector"

    // Fallback scale only used for estimating ROI resolution.
    private const val REF_TABLE_W = 1502.0
    private const val MIN_CONFIDENCE = 0.42f

    fun detect(bitmap: Bitmap): List<Ball> {
        return detectDetailed(bitmap, null).map { it.toLegacyBall() }
    }

    fun detectDetailed(bitmap: Bitmap, tableGeometry: TableGeometry? = null): List<DetectedBall> {
        if (bitmap.isRecycled) return emptyList()
        val w = bitmap.width
        val h = bitmap.height
        if (w < h || w <= 0 || h <= 0) return emptyList()

        val rgba = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            val table = tableGeometry ?: TableDetector.detectFromRgba(rgba, w, h) ?: return emptyList()
            detectFromRgba(bitmap, rgba, w, h, table)
        } catch (e: Exception) {
            Log.e(TAG, "Detection error", e)
            emptyList()
        } finally {
            rgba.release()
        }
    }

    /**
     * Rectify the detected four-corner table to a fixed 1459x729 playing surface
     * before circle detection. This removes perspective-dependent ball-size and
     * ROI distortion. Results are projected back to the original captured frame.
     */
    fun detectFromRgba(
        bitmap: Bitmap,
        rgba: Mat,
        w: Int,
        h: Int,
        table: TableGeometry
    ): List<DetectedBall> {
        if (w < h || rgba.empty() || table.corners.size != 4 || table.confidence < 0.35f) {
            return emptyList()
        }

        val canonicalW = 1459
        val canonicalH = 729
        val sourcePoints = MatOfPoint2f(*table.corners.map {
            Point((it.x * w).toDouble(), (it.y * h).toDouble())
        }.toTypedArray())
        val destinationPoints = MatOfPoint2f(
            Point(0.0, 0.0),
            Point((canonicalW - 1).toDouble(), 0.0),
            Point((canonicalW - 1).toDouble(), (canonicalH - 1).toDouble()),
            Point(0.0, (canonicalH - 1).toDouble())
        )
        val forward = Imgproc.getPerspectiveTransform(sourcePoints, destinationPoints)
        val inverse = Imgproc.getPerspectiveTransform(destinationPoints, sourcePoints)
        val rectified = Mat()
        val rectifiedBitmap = Bitmap.createBitmap(canonicalW, canonicalH, Bitmap.Config.ARGB_8888)
        val pointInput = MatOfPoint2f()
        val pointOutput = MatOfPoint2f()

        try {
            Imgproc.warpPerspective(
                rgba, rectified, forward,
                org.opencv.core.Size(canonicalW.toDouble(), canonicalH.toDouble()),
                Imgproc.INTER_LINEAR
            )
            Utils.matToBitmap(rectified, rectifiedBitmap)

            val canonicalTable = TableGeometry(
                left = 0f,
                top = 0f,
                right = 1f,
                bottom = 1f,
                corners = listOf(
                    Point2D(0f, 0f), Point2D(1f, 0f),
                    Point2D(1f, 1f), Point2D(0f, 1f)
                ),
                pockets = listOf(
                    PocketInfo("top_left", 0.015f, 0.02f, 0.025f),
                    PocketInfo("top_center", 0.5f, 0.02f, 0.025f),
                    PocketInfo("top_right", 0.985f, 0.02f, 0.025f),
                    PocketInfo("bottom_left", 0.015f, 0.98f, 0.025f),
                    PocketInfo("bottom_center", 0.5f, 0.98f, 0.025f),
                    PocketInfo("bottom_right", 0.985f, 0.98f, 0.025f)
                ),
                orientationDeg = 0f,
                aspectRatio = canonicalW.toFloat() / canonicalH,
                confidence = table.confidence,
                isDynamic = true,
                feltHue = table.feltHue,
                feltSat = table.feltSat,
                feltVal = table.feltVal
            )

            val rectifiedBalls = detectInRectifiedFrame(
                rectifiedBitmap, rectified, canonicalW, canonicalH, canonicalTable
            )
            if (rectifiedBalls.isEmpty()) return emptyList()

            val mapped = ArrayList<DetectedBall>(rectifiedBalls.size)
            for (ball in rectifiedBalls) {
                val cx = ball.x * canonicalW
                val cy = ball.y * canonicalH
                val radiusPx = ball.radius * canonicalW
                pointInput.fromArray(
                    Point(cx.toDouble(), cy.toDouble()),
                    Point((cx + radiusPx).toDouble(), cy.toDouble()),
                    Point(cx.toDouble(), (cy + radiusPx).toDouble())
                )
                Core.perspectiveTransform(pointInput, pointOutput, inverse)
                val points = pointOutput.toArray()
                if (points.size != 3) continue
                val screenX = points[0].x / w
                val screenY = points[0].y / h
                // A perspective transform can stretch a ball differently along X and Y.
                // Measure both local radius vectors and use their geometric mean so
                // the overlay circle does not grow/shrink based on only one axis.
                val radiusX = kotlin.math.hypot(
                    points[1].x - points[0].x,
                    points[1].y - points[0].y
                ) / w
                val radiusY = kotlin.math.hypot(
                    points[2].x - points[0].x,
                    points[2].y - points[0].y
                ) / w
                val screenRadius = kotlin.math.sqrt((radiusX * radiusY).coerceAtLeast(0.0))
                if (screenX !in 0.0..1.0 || screenY !in 0.0..1.0) continue
                mapped.add(
                    ball.copy(
                        x = screenX.toFloat(),
                        y = screenY.toFloat(),
                        radius = screenRadius.toFloat().coerceIn(0.004f, 0.03f)
                    )
                )
            }
            return mapped
        } finally {
            sourcePoints.release()
            destinationPoints.release()
            forward.release()
            inverse.release()
            rectified.release()
            pointInput.release()
            pointOutput.release()
            if (!rectifiedBitmap.isRecycled) rectifiedBitmap.recycle()
        }
    }

    private fun detectInRectifiedFrame(
        bitmap: Bitmap,
        rgba: Mat,
        w: Int,
        h: Int,
        table: TableGeometry
    ): List<DetectedBall> {
        if (w < h || rgba.empty()) return emptyList()

        val left = (table.left * w).toInt().coerceIn(0, w - 2)
        val right = (table.right * w).toInt().coerceIn(left + 1, w)
        val top = (table.top * h).toInt().coerceIn(0, h - 2)
        val bottom = (table.bottom * h).toInt().coerceIn(top + 1, h)

        val tableW = right - left
        val tableH = bottom - top
        if (tableW < 100 || tableH < 50) return emptyList()

        val gray = Mat()
        val roi = Mat()
        val blurred = Mat()
        val edges = Mat()
        val circles = Mat()

        try {
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)

            val rect = org.opencv.core.Rect(left, top, tableW, tableH)
            val tableGray = gray.submat(rect)

            val targetWidth = 1459.0
            val scale = targetWidth / tableW.toDouble()
            val targetHeight = (tableH * scale).toInt().coerceAtLeast(1)

            Imgproc.resize(tableGray, roi, Size(targetWidth, targetHeight.toDouble()))
            tableGray.release()

            Imgproc.GaussianBlur(roi, blurred, Size(7.0, 7.0), 1.5)
            Imgproc.Canny(blurred, edges, 45.0, 125.0)

            // Estimate ball radius from detected table width (standard 8-ball pool proportions).
            val expectedRoiRadius = (targetWidth / 69.0).coerceIn(14.0, 28.0)
            val minRadius = (expectedRoiRadius * 0.72).toInt().coerceAtLeast(12)
            val maxRadius = (expectedRoiRadius * 1.32).toInt().coerceAtLeast(minRadius + 4)

            Imgproc.HoughCircles(
                blurred,
                circles,
                Imgproc.HOUGH_GRADIENT,
                1.2,
                expectedRoiRadius * 1.35,
                85.0,
                22.0,
                minRadius,
                maxRadius
            )

            val rawCandidates = mutableListOf<ScoredCandidate>()
            val expectedNormRadius = (table.width / 69f).coerceIn(0.006f, 0.020f)
            val hsvBuffer = FloatArray(3)

            for (i in 0 until circles.cols()) {
                val c = circles.get(0, i) ?: continue
                if (c.size < 3) continue

                val roiCx = c[0]
                val roiCy = c[1]
                val roiR = c[2]

                val edgeScore = measureCircleEdgeScore(edges, roi.cols(), roi.rows(), roiCx, roiCy, roiR)
                if (edgeScore < 0.22f) continue

                // Map back to full-frame pixel coordinates.
                var px = (left + roiCx / targetWidth * tableW).toFloat()
                var py = (top + roiCy / targetHeight * tableH).toFloat()
                val radPx = (roiR / targetWidth * tableW).toFloat().coerceAtLeast(6f)

                // Reject detections centered directly inside pockets.
                val pocketHit = table.pockets.any { p ->
                    hypot((px - p.x * w).toDouble(), (py - p.y * h).toDouble()) < p.radius * w * 1.05
                }
                if (pocketHit) continue

                // Refine center using weighted centroid of non-felt pixels.
                val refined = refineBallCenter(bitmap, w, h, px, py, radPx, table, hsvBuffer)
                px = refined.first
                py = refined.second

                // Re-check bounds after center refinement.
                val nx = (px / w).coerceIn(0f, 1f)
                val ny = (py / h).coerceIn(0f, 1f)
                val radNorm = (radPx / w).coerceIn(0.004f, 0.025f)

                // Analyze full interior disk using HSV color segmentation.
                val analysis = analyzeBallInterior(bitmap, w, h, px, py, radPx, table, hsvBuffer)
                    ?: continue

                // Reject empty felt circles and hollow aiming target rings, but preserve
                // a strong white-ball candidate: perspective/center error can include
                // some felt pixels around the cue ball in a live frame.
                val cueLike = analysis.whiteFrac >= 0.44f &&
                    analysis.colorFrac <= 0.20f && analysis.blackFrac <= 0.20f &&
                    analysis.innerFeltFrac <= 0.32f
                if ((analysis.feltFrac > 0.36f && !cueLike) ||
                    analysis.innerFeltFrac > 0.42f) continue

                val radiusFit = (1f - abs(radNorm - expectedNormRadius) / expectedNormRadius)
                    .coerceIn(0f, 1f)

                val classification = classifyBall(analysis, edgeScore, radiusFit) ?: continue
                if (classification.confidence < MIN_CONFIDENCE) continue

                rawCandidates.add(
                    ScoredCandidate(
                        ball = DetectedBall(
                            x = nx,
                            y = ny,
                            radius = radNorm,
                            kind = classification.kind,
                            colorName = classification.colorName,
                            confidence = classification.confidence
                        ),
                        cueScore = classification.cueScore,
                        eightScore = classification.eightScore
                    )
                )
            }

            return selectAndDeduplicate(rawCandidates)
        } finally {
            gray.release()
            roi.release()
            blurred.release()
            edges.release()
            circles.release()
        }
    }

    private data class ScoredCandidate(
        val ball: DetectedBall,
        val cueScore: Float,
        val eightScore: Float
    )

    private data class BallAnalysis(
        val feltFrac: Float,
        val innerFeltFrac: Float,
        val whiteFrac: Float,
        val blackFrac: Float,
        val colorFrac: Float,
        val dominantHue: Float,
        val dominantColorName: String
    )

    private data class Classification(
        val kind: BallKind,
        val colorName: String,
        val confidence: Float,
        val cueScore: Float,
        val eightScore: Float
    )

    private fun measureCircleEdgeScore(
        edges: Mat,
        w: Int,
        h: Int,
        cx: Double,
        cy: Double,
        r: Double
    ): Float {
        val samples = 20
        var hits = 0
        for (i in 0 until samples) {
            val angle = i * (2.0 * Math.PI / samples)
            val ux = cos(angle)
            val uy = sin(angle)
            var found = false
            for (dr in -2..2) {
                val rr = r + dr
                val ex = (cx + ux * rr).toInt()
                val ey = (cy + uy * rr).toInt()
                if (ex in 0 until w && ey in 0 until h) {
                    val v = edges.get(ey, ex)?.firstOrNull() ?: 0.0
                    if (v > 0.0) {
                        found = true
                        break
                    }
                }
            }
            if (found) hits++
        }
        return hits.toFloat() / samples
    }

    private fun refineBallCenter(
        bitmap: Bitmap,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        radPx: Float,
        table: TableGeometry,
        hsvOut: FloatArray
    ): Pair<Float, Float> {
        val rInt = (radPx * 1.1f).toInt().coerceIn(4, 34)
        var sumX = 0.0
        var sumY = 0.0
        var weightSum = 0.0

        val y0 = (cy.toInt() - rInt).coerceIn(0, h - 1)
        val y1 = (cy.toInt() + rInt).coerceIn(0, h - 1)
        val x0 = (cx.toInt() - rInt).coerceIn(0, w - 1)
        val x1 = (cx.toInt() + rInt).coerceIn(0, w - 1)
        val maxDistSq = (radPx * 1.1f) * (radPx * 1.1f)

        for (y in y0..y1 step 2) {
            val dy = y - cy
            for (x in x0..x1 step 2) {
                val dx = x - cx
                if (dx * dx + dy * dy > maxDistSq) continue
                val color = bitmap.getPixel(x, y)
                if (!isFeltPixel(color, table, hsvOut)) {
                    sumX += x
                    sumY += y
                    weightSum += 1.0
                }
            }
        }

        if (weightSum < 8.0) return cx to cy
        val refX = (sumX / weightSum).toFloat()
        val refY = (sumY / weightSum).toFloat()
        val shift = hypot((refX - cx).toDouble(), (refY - cy).toDouble()).toFloat()
        val maxShift = radPx * 0.35f
        return if (shift > maxShift && shift > 0f) {
            val k = maxShift / shift
            (cx + (refX - cx) * k) to (cy + (refY - cy) * k)
        } else {
            refX to refY
        }
    }

    private fun analyzeBallInterior(
        bitmap: Bitmap,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        radPx: Float,
        table: TableGeometry,
        hsvOut: FloatArray
    ): BallAnalysis? {
        val sampleR = (radPx * 0.78f).coerceAtLeast(3f)
        val innerR = radPx * 0.42f
        val sampleRSq = sampleR * sampleR
        val innerRSq = innerR * innerR
        val rInt = sampleR.toInt()

        val x0 = (cx.toInt() - rInt).coerceIn(0, w - 1)
        val x1 = (cx.toInt() + rInt).coerceIn(0, w - 1)
        val y0 = (cy.toInt() - rInt).coerceIn(0, h - 1)
        val y1 = (cy.toInt() + rInt).coerceIn(0, h - 1)

        var total = 0
        var feltCount = 0
        var innerTotal = 0
        var innerFeltCount = 0
        var whiteCount = 0
        var blackCount = 0
        var colorCount = 0

        val hueBins = IntArray(36)
        val hueVals = FloatArray(36)
        val hueSats = FloatArray(36)

        val step = if (radPx > 14f) 2 else 1

        for (y in y0..y1 step step) {
            val dy = y - cy
            val dySq = dy * dy
            for (x in x0..x1 step step) {
                val dx = x - cx
                val distSq = dx * dx + dySq
                if (distSq > sampleRSq) continue

                val pixel = bitmap.getPixel(x, y)
                rgbToOpenCvHsv(Color.red(pixel), Color.green(pixel), Color.blue(pixel), hsvOut)
                val hue = hsvOut[0]
                val sat = hsvOut[1]
                val value = hsvOut[2]

                total++
                val isInner = distSq <= innerRSq
                if (isInner) innerTotal++

                if (isFeltHsv(hue, sat, value, table)) {
                    feltCount++
                    if (isInner) innerFeltCount++
                } else if (sat < 54f && value > 162f) {
                    whiteCount++
                } else if (value < 58f) {
                    blackCount++
                } else if (sat >= 52f && value >= 55f) {
                    colorCount++
                    val bin = (hue / 5f).toInt().coerceIn(0, 35)
                    hueBins[bin]++
                    hueVals[bin] += value
                    hueSats[bin] += sat
                }
            }
        }

        if (total < 10) return null

        var bestBin = 0
        var bestBinCount = 0
        for (i in hueBins.indices) {
            if (hueBins[i] > bestBinCount) {
                bestBinCount = hueBins[i]
                bestBin = i
            }
        }

        val domHue = bestBin * 5f + 2.5f
        val domVal = if (bestBinCount > 0) hueVals[bestBin] / bestBinCount else 0f
        val colorName = when {
            colorCount < total * 0.14f -> if (whiteCount >= blackCount) "white" else "black"
            else -> hueToColorName(domHue, domVal)
        }

        return BallAnalysis(
            feltFrac = feltCount.toFloat() / total,
            innerFeltFrac = if (innerTotal > 0) innerFeltCount.toFloat() / innerTotal else 1f,
            whiteFrac = whiteCount.toFloat() / total,
            blackFrac = blackCount.toFloat() / total,
            colorFrac = colorCount.toFloat() / total,
            dominantHue = domHue,
            dominantColorName = colorName
        )
    }

    private fun classifyBall(
        a: BallAnalysis,
        edgeScore: Float,
        radiusFit: Float
    ): Classification? {
        val solidness = (1f - a.feltFrac).coerceIn(0f, 1f)

        // Cue ball must be predominantly pure white with minimal colored pixels.
        // This prevents striped balls (large white area + colored band) from beating the cue ball.
        // The in-game cue ball can contain a small logo/shadow and anti-aliased
        // edges. A strict 72% pure-white threshold was dropping it entirely.
        // Keep a conservative color/black limit so striped balls are not promoted.
        val isCueCandidate = a.whiteFrac >= 0.44f &&
            a.colorFrac <= 0.20f && a.blackFrac <= 0.20f &&
            a.innerFeltFrac <= 0.32f
        val cueScore = a.whiteFrac * 1.55f - a.colorFrac * 1.65f -
            a.blackFrac * 0.90f - a.feltFrac * 1.0f + edgeScore * 0.35f

        val isEightCandidate = a.blackFrac >= 0.42f && a.colorFrac <= 0.24f
        val eightScore = a.blackFrac * 1.3f - a.colorFrac * 0.9f + edgeScore * 0.25f

        val (kind, colorName, clarity) = when {
            isCueCandidate -> Triple(BallKind.CUE, "white", a.whiteFrac)
            isEightCandidate -> Triple(BallKind.EIGHT, "black", a.blackFrac)
            a.whiteFrac >= 0.34f && a.colorFrac >= 0.16f ->
                Triple(BallKind.STRIPE, a.dominantColorName, (a.whiteFrac + a.colorFrac).coerceAtMost(1f))
            a.colorFrac >= 0.30f ->
                Triple(BallKind.SOLID, a.dominantColorName, a.colorFrac)
            a.whiteFrac >= 0.58f && a.colorFrac >= 0.14f ->
                Triple(BallKind.STRIPE, a.dominantColorName, (a.whiteFrac + a.colorFrac).coerceAtMost(1f))
            else -> return null
        }

        val confidence = (edgeScore * 0.35f + solidness * 0.30f + clarity * 0.25f + radiusFit * 0.10f)
            .coerceIn(0f, 1f)

        return Classification(
            kind = kind,
            colorName = colorName,
            confidence = confidence,
            cueScore = if (isCueCandidate) cueScore else -1f,
            eightScore = if (isEightCandidate) eightScore else -1f
        )
    }

    private fun selectAndDeduplicate(candidates: List<ScoredCandidate>): List<DetectedBall> {
        if (candidates.isEmpty()) return emptyList()

        val result = mutableListOf<DetectedBall>()

        // Pick at most one strongest cue ball.
        val cue = candidates.filter { it.ball.kind == BallKind.CUE }.maxByOrNull { it.cueScore }?.ball
        if (cue != null) result.add(cue)

        // Pick at most one strongest 8 ball (not overlapping cue).
        val eight = candidates
            .filter { it.ball.kind == BallKind.EIGHT }
            .sortedByDescending { it.eightScore }
            .firstOrNull { cand -> !overlapsAny(cand.ball, result) }
            ?.ball
        if (eight != null) result.add(eight)

        // Remaining object balls ordered by confidence.
        val remaining = candidates
            .map { it.ball }
            .filter { it != cue && it != eight }
            .sortedByDescending { it.confidence }

        for (ball in remaining) {
            if (overlapsAny(ball, result)) continue
            // Extra cue/eight candidates get reclassified as stripe/solid instead of duplicating unique balls.
            val normalized = when (ball.kind) {
                BallKind.CUE -> ball.copy(kind = BallKind.STRIPE)
                BallKind.EIGHT -> ball.copy(kind = BallKind.SOLID)
                else -> ball
            }
            result.add(normalized)
            if (result.size >= 16) break
        }

        return result
    }

    private fun overlapsAny(ball: DetectedBall, existing: List<DetectedBall>): Boolean {
        return existing.any { other ->
            val minSep = minOf(ball.radius, other.radius) * 1.45f
            hypot((ball.x - other.x).toDouble(), (ball.y - other.y).toDouble()) < maxOf(minSep, 0.014f)
        }
    }

    private fun isFeltPixel(color: Int, table: TableGeometry, hsvOut: FloatArray): Boolean {
        rgbToOpenCvHsv(Color.red(color), Color.green(color), Color.blue(color), hsvOut)
        return isFeltHsv(hsvOut[0], hsvOut[1], hsvOut[2], table)
    }

    private fun isFeltHsv(hue: Float, sat: Float, value: Float, table: TableGeometry): Boolean {
        val rawHueDiff = abs(hue - table.feltHue)
        val hueDiff = minOf(rawHueDiff, 180f - rawHueDiff)
        val satDiff = abs(sat - table.feltSat)
        val valDiff = abs(value - table.feltVal)
        return hueDiff <= 15f && satDiff <= 75f && valDiff <= 85f && sat >= 35f
    }

    private fun rgbToOpenCvHsv(r: Int, g: Int, b: Int, out: FloatArray) {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxC = maxOf(rf, gf, bf)
        val minC = minOf(rf, gf, bf)
        val delta = maxC - minC

        val hueDeg = when {
            delta < 1e-5f -> 0f
            maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
            maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }
        val wrappedHue = if (hueDeg < 0f) hueDeg + 360f else hueDeg
        val sat = if (maxC < 1e-5f) 0f else (delta / maxC) * 255f
        val value = maxC * 255f

        out[0] = wrappedHue / 2f // OpenCV Hue range [0, 180)
        out[1] = sat
        out[2] = value
    }

    private fun hueToColorName(hue: Float, value: Float): String {
        return when {
            hue < 10f || hue >= 165f -> if (value < 115f) "maroon" else "red"
            hue < 24f -> "orange"
            hue < 38f -> "yellow"
            hue < 85f -> "green"
            hue < 130f -> "blue"
            else -> "purple"
        }
    }

    fun demoBalls() = listOf(
        Ball(.30f, .50f, "cue"),
        Ball(.52f, .46f, "solid"),
        Ball(.68f, .40f, "stripe")
    )
}
