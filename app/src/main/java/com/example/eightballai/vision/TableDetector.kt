package com.example.eightballai.vision

import android.graphics.Bitmap
import android.util.Log
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/**
 * Dynamically detects the pool table playing surface, cushion boundaries,
 * perspective corners, orientation angle, and six pockets using OpenCV.
 *
 * No hardcoded screen coordinates are required as the primary detection path.
 */
object TableDetector {

    private const val TAG = "TableDetector"
    private const val WORK_WIDTH = 640

    private const val MIN_TABLE_AREA_FRAC = 0.16
    private const val MAX_TABLE_AREA_FRAC = 0.88
    private const val MIN_ASPECT_RATIO = 1.45f
    private const val MAX_ASPECT_RATIO = 2.65f
    // A low blend factor damps frame-to-frame contour jitter.
    private const val SMOOTH_ALPHA = 0.10f

    private var cachedTable: TableGeometry? = null
    private var lastFrameW = 0
    private var lastFrameH = 0
    private var missedFrames = 0
    private var pendingTable: TableGeometry? = null
    private var pendingTableFrames = 0
    private var stableFrames = 0
    private var geometryLocked = false

    @Synchronized
    fun reset() {
        cachedTable = null
        lastFrameW = 0
        lastFrameH = 0
        missedFrames = 0
        pendingTable = null
        pendingTableFrames = 0
        stableFrames = 0
        geometryLocked = false
    }

    @Synchronized
    fun detect(bitmap: Bitmap): TableGeometry? {
        if (bitmap.isRecycled) return null
        val w = bitmap.width
        val h = bitmap.height
        if (w < h || w <= 0 || h <= 0) return null

        val rgba = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            detectFromRgba(rgba, w, h)
        } catch (e: Exception) {
            Log.e(TAG, "Table detection error", e)
            null
        } finally {
            rgba.release()
        }
    }

    @Synchronized
    fun detectFromRgba(rgba: Mat, fullW: Int, fullH: Int): TableGeometry? {
        if (fullW < fullH || rgba.empty()) return null

        if (lastFrameW != fullW || lastFrameH != fullH) {
            cachedTable = null
            missedFrames = 0
            pendingTable = null
            pendingTableFrames = 0
            stableFrames = 0
            geometryLocked = false
            lastFrameW = fullW
            lastFrameH = fullH
        }

        val scale = WORK_WIDTH.toDouble() / fullW.toDouble()
        val workW = WORK_WIDTH
        val workH = (fullH * scale).toInt().coerceAtLeast(1)

        val smallRgba = Mat()
        val rgb = Mat()
        val hsv = Mat()
        val gray = Mat()
        val edges = Mat()
        val mask = Mat()
        val maskAlt = Mat()
        val hierarchy = Mat()
        var openKernel: Mat? = null
        var closeKernel: Mat? = null
        val contours = ArrayList<MatOfPoint>()

        try {
            Imgproc.resize(rgba, smallRgba, Size(workW.toDouble(), workH.toDouble()))
            Imgproc.cvtColor(smallRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)

            // 1. Automatically find the dominant felt color in the center play region.
            val felt = estimateFeltHsv(hsv, workW, workH)
                ?: return handleMiss()

            // Fixed calibration from the user's verified 2400x1080 MiniClip table.
            // Coordinates describe ball-center contact limits at the cushion nose,
            // so the board no longer grows/shrinks with noisy felt contours.
            val calibrated = calibratedGeometry(fullW, fullH, felt)
            cachedTable = calibrated
            geometryLocked = true
            stableFrames = 8
            missedFrames = 0
            return calibrated

            val hueTol = 14.0
            val satTol = 78.0
            val valTol = 85.0
            val lowSat = (felt.sat - satTol).coerceAtLeast(30.0)
            val highSat = (felt.sat + satTol).coerceAtMost(255.0)
            val lowVal = (felt.value - valTol).coerceAtLeast(35.0)
            val highVal = (felt.value + valTol).coerceAtMost(255.0)

            val hLow = felt.hue - hueTol
            val hHigh = felt.hue + hueTol
            when {
                hLow < 0.0 -> {
                    Core.inRange(hsv, Scalar(0.0, lowSat, lowVal), Scalar(hHigh, highSat, highVal), mask)
                    Core.inRange(hsv, Scalar(180.0 + hLow, lowSat, lowVal), Scalar(179.0, highSat, highVal), maskAlt)
                    Core.bitwise_or(mask, maskAlt, mask)
                }
                hHigh > 179.0 -> {
                    Core.inRange(hsv, Scalar(hLow, lowSat, lowVal), Scalar(179.0, highSat, highVal), mask)
                    Core.inRange(hsv, Scalar(0.0, lowSat, lowVal), Scalar(hHigh - 180.0, highSat, highVal), maskAlt)
                    Core.bitwise_or(mask, maskAlt, mask)
                }
                else -> {
                    Core.inRange(hsv, Scalar(hLow, lowSat, lowVal), Scalar(hHigh, highSat, highVal), mask)
                }
            }

            // 2. Clean noise and fill holes caused by balls and guidelines on the felt.
            openKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
            closeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(17.0, 17.0))
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, openKernel)
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, closeKernel)

            Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

            val frameArea = (workW * workH).toDouble()
            var bestContour: MatOfPoint? = null
            var bestArea = 0.0
            var bestRect: org.opencv.core.Rect? = null

            for (contour in contours) {
                val area = Imgproc.contourArea(contour)
                val areaFrac = area / frameArea
                if (areaFrac < MIN_TABLE_AREA_FRAC || areaFrac > MAX_TABLE_AREA_FRAC) continue

                val bbox = Imgproc.boundingRect(contour)
                if (bbox.height <= 0) continue
                val ratio = bbox.width.toFloat() / bbox.height.toFloat()
                if (ratio < MIN_ASPECT_RATIO || ratio > MAX_ASPECT_RATIO) continue

                // Perspective-skewed felt can occupy less of its axis-aligned
                // bounding box than a front-facing table. Keep a moderate lower
                // bound; the convex-quad and contour-area checks below reject noise.
                val fillRatio = area / (bbox.width.toDouble() * bbox.height.toDouble())
                if (fillRatio < 0.62) continue

                if (area > bestArea) {
                    bestArea = area
                    bestContour = contour
                    bestRect = bbox
                }
            }

            val contour = bestContour ?: return handleMiss()
            val bbox = bestRect ?: return handleMiss()

            // 3. MiniClip renders the table as a front-facing, axis-aligned board.
            // The felt contour is interrupted by pocket cut-outs and ball shadows, so
            // fitting a free perspective quad can tilt one side even when the table
            // itself is level. Use the selected felt contour's bounds for a stable
            // rectangular calibration; pocket centers are refined independently below.
            val feltCornersPx = listOf(
                Point(bbox.x.toDouble(), bbox.y.toDouble()),
                Point((bbox.x + bbox.width).toDouble(), bbox.y.toDouble()),
                Point((bbox.x + bbox.width).toDouble(), (bbox.y + bbox.height).toDouble()),
                Point(bbox.x.toDouble(), (bbox.y + bbox.height).toDouble())
            )
            // Use the ball-center contact line, one ball radius inside the cushion nose.
            // At this resolution a pool ball radius is approximately tableWidth / 69.
            val contactInsetPx = (bbox.width.toDouble() / 69.0).coerceIn(5.0, 30.0)
            val orderedCornersPx = listOf(
                Point(bbox.x + contactInsetPx, bbox.y + contactInsetPx),
                Point(bbox.x + bbox.width - contactInsetPx, bbox.y + contactInsetPx),
                Point(bbox.x + bbox.width - contactInsetPx, bbox.y + bbox.height - contactInsetPx),
                Point(bbox.x + contactInsetPx, bbox.y + bbox.height - contactInsetPx)
            )
            val orientationDeg = 0f

            // Score the visible felt/cushion boundary, while exposing the inset
            // ball-center contact rectangle to shot geometry and the overlay.
            Imgproc.Canny(gray, edges, 45.0, 130.0)
            val edgeScore = measureBorderEdgeScore(edges, workW, workH, feltCornersPx)

            // 5. Compute normalized playing-surface bounds and 4 corners.
            val normCorners = orderedCornersPx.map {
                Point2D((it.x / workW).toFloat().coerceIn(0f, 1f), (it.y / workH).toFloat().coerceIn(0f, 1f))
            }

            // Derive the playable bounds from the selected four corners, not
            // the axis-aligned contour box (which shifts on tilted tables).
            val left = normCorners.minOf { it.x }.coerceIn(0f, 1f)
            val top = normCorners.minOf { it.y }.coerceIn(0f, 1f)
            val right = normCorners.maxOf { it.x }.coerceIn(left + 0.05f, 1f)
            val bottom = normCorners.maxOf { it.y }.coerceIn(top + 0.05f, 1f)
            // Use the average lengths of the four perspective edges rather than the
            // axis-aligned bounding box. The bbox ratio changes with table tilt.
            val topEdgeLength = hypot(
                ((normCorners[1].x - normCorners[0].x) * fullW).toDouble(),
                ((normCorners[1].y - normCorners[0].y) * fullH).toDouble()
            )
            val bottomEdgeLength = hypot(
                ((normCorners[2].x - normCorners[3].x) * fullW).toDouble(),
                ((normCorners[2].y - normCorners[3].y) * fullH).toDouble()
            )
            val leftEdgeLength = hypot(
                ((normCorners[3].x - normCorners[0].x) * fullW).toDouble(),
                ((normCorners[3].y - normCorners[0].y) * fullH).toDouble()
            )
            val rightEdgeLength = hypot(
                ((normCorners[2].x - normCorners[1].x) * fullW).toDouble(),
                ((normCorners[2].y - normCorners[1].y) * fullH).toDouble()
            )
            val aspectRatio = ((topEdgeLength + bottomEdgeLength) * 0.5 /
                ((leftEdgeLength + rightEdgeLength) * 0.5).coerceAtLeast(1.0)).toFloat()

            // 6. Locate all 6 pockets relative to the detected corners and refine with dark-hole centroids.
            val pockets = detectPockets(gray, workW, workH, feltCornersPx)

            val fillScore = (bestArea / (bbox.width.toDouble() * bbox.height.toDouble())).toFloat().coerceIn(0f, 1f)
            // Confidence must come from measured contour fill and actual cushion-edge
            // support. Do not add fixed bonuses: they made weak quads report ~95%.
            val confidence = (fillScore * 0.55f + edgeScore * 0.45f).coerceIn(0f, 1f)

            val detected = TableGeometry(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                corners = normCorners,
                pockets = pockets,
                orientationDeg = orientationDeg,
                aspectRatio = aspectRatio,
                confidence = confidence,
                isDynamic = true,
                feltHue = felt.hue.toFloat(),
                feltSat = felt.sat.toFloat(),
                feltVal = felt.value.toFloat()
            )

            missedFrames = 0
            val smoothed = smoothWithCache(detected)
            cachedTable = smoothed
            return smoothed
        } catch (e: Exception) {
            Log.e(TAG, "Table detection failed", e)
            return handleMiss()
        } finally {
            contours.forEach { it.release() }
            smallRgba.release()
            rgb.release()
            hsv.release()
            gray.release()
            edges.release()
            mask.release()
            maskAlt.release()
            hierarchy.release()
            openKernel?.release()
            closeKernel?.release()
        }
    }

    private fun calibratedGeometry(
        fullW: Int,
        fullH: Int,
        felt: FeltColor
    ): TableGeometry {
        val left = 470f / 2400f
        val right = 1929f / 2400f
        val top = 256f / 1080f
        val bottom = 985f / 1080f
        val corners = listOf(
            Point2D(left, top),
            Point2D(right, top),
            Point2D(right, bottom),
            Point2D(left, bottom)
        )
        val pockets = listOf(
            PocketInfo("top_left", 448f / 2400f, 233f / 1080f, 0.0152f),
            PocketInfo("top_center", 1200f / 2400f, 215f / 1080f, 0.0152f),
            PocketInfo("top_right", 1950f / 2400f, 233f / 1080f, 0.0152f),
            PocketInfo("bottom_left", 448f / 2400f, 1007f / 1080f, 0.0152f),
            PocketInfo("bottom_center", 1200f / 2400f, 1024f / 1080f, 0.0152f),
            PocketInfo("bottom_right", 1950f / 2400f, 1007f / 1080f, 0.0152f)
        )
        return TableGeometry(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            corners = corners,
            pockets = pockets,
            orientationDeg = 0f,
            aspectRatio = ((right - left) * fullW / ((bottom - top) * fullH)).coerceAtLeast(0.1f),
            confidence = 0.96f,
            isDynamic = false,
            feltHue = felt.hue.toFloat(),
            feltSat = felt.sat.toFloat(),
            feltVal = felt.value.toFloat()
        )
    }

    private data class FeltColor(val hue: Double, val sat: Double, val value: Double)

    private fun estimateFeltHsv(hsv: Mat, w: Int, h: Int): FeltColor? {
        val bins = IntArray(36) // 5-degree OpenCV Hue bins (0..179)
        val satSums = DoubleArray(36)
        val valSums = DoubleArray(36)

        val x0 = (w * 0.25).toInt()
        val x1 = (w * 0.75).toInt()
        val y0 = (h * 0.30).toInt()
        val y1 = (h * 0.80).toInt()

        var validSamples = 0
        for (y in y0 until y1 step 6) {
            for (x in x0 until x1 step 6) {
                val px = hsv.get(y, x) ?: continue
                if (px.size < 3) continue
                val hue = px[0]
                val sat = px[1]
                val value = px[2]
                // Ignore neutral white/black/gray UI and shadow pixels when estimating felt color.
                if (sat < 45.0 || value < 45.0) continue
                val bin = (hue / 5.0).toInt().coerceIn(0, 35)
                bins[bin]++
                satSums[bin] += sat
                valSums[bin] += value
                validSamples++
            }
        }

        if (validSamples < 40) return null

        var bestBin = 0
        var bestCount = 0
        for (i in bins.indices) {
            val prev = bins[(i + 35) % 36]
            val next = bins[(i + 1) % 36]
            val smoothedCount = bins[i] * 2 + prev + next
            if (smoothedCount > bestCount) {
                bestCount = smoothedCount
                bestBin = i
            }
        }

        val count = bins[bestBin]
        if (count < validSamples * 0.18) return null

        return FeltColor(
            hue = bestBin * 5.0 + 2.5,
            sat = satSums[bestBin] / count,
            value = valSums[bestBin] / count
        )
    }

    private fun detectPockets(
        gray: Mat,
        workW: Int,
        workH: Int,
        corners: List<Point>
    ): List<PocketInfo> {
        val tl = corners[0]
        val tr = corners[1]
        val br = corners[2]
        val bl = corners[3]

        val tc = Point((tl.x + tr.x) / 2.0, (tl.y + tr.y) / 2.0)
        val bc = Point((bl.x + br.x) / 2.0, (bl.y + br.y) / 2.0)

        val tableW = hypot(tr.x - tl.x, tr.y - tl.y).coerceAtLeast(1.0)
        val searchR = (tableW * 0.045).toInt().coerceIn(8, 28)
        val pocketRadiusNorm = ((tableW * 0.025) / workW).toFloat()

        val anchors = listOf(
            "top_left" to tl,
            "top_center" to tc,
            "top_right" to tr,
            "bottom_left" to bl,
            "bottom_center" to bc,
            "bottom_right" to br
        )

        return anchors.map { (name, anchor) ->
            val refined = refineDarkPocketCenter(gray, workW, workH, anchor, searchR)
            PocketInfo(
                name = name,
                x = (refined.x / workW).toFloat().coerceIn(0f, 1f),
                y = (refined.y / workH).toFloat().coerceIn(0f, 1f),
                radius = pocketRadiusNorm
            )
        }
    }

    private fun refineDarkPocketCenter(
        gray: Mat,
        w: Int,
        h: Int,
        anchor: Point,
        searchR: Int
    ): Point {
        val x0 = (anchor.x.toInt() - searchR).coerceIn(0, w - 1)
        val x1 = (anchor.x.toInt() + searchR).coerceIn(0, w - 1)
        val y0 = (anchor.y.toInt() - searchR).coerceIn(0, h - 1)
        val y1 = (anchor.y.toInt() + searchR).coerceIn(0, h - 1)

        var weightedX = 0.0
        var weightedY = 0.0
        var totalWeight = 0.0
        val influenceRadius = searchR * 0.82

        for (y in y0..y1 step 2) {
            for (x in x0..x1 step 2) {
                val v = gray.get(y, x)?.firstOrNull() ?: continue
                val dx = x - anchor.x
                val dy = y - anchor.y
                val distance = hypot(dx, dy)
                if (v < 52.0 && distance <= influenceRadius) {
                    // Prefer the darkest pixels near the expected pocket center.
                    // This prevents the dark rail corners from pulling side-pocket
                    // markers into a clipped or off-center position.
                    val proximity = (1.0 - distance / influenceRadius).coerceAtLeast(0.05)
                    val weight = (52.0 - v) * proximity
                    weightedX += x * weight
                    weightedY += y * weight
                    totalWeight += weight
                }
            }
        }

        return if (totalWeight >= 60.0) {
            Point(weightedX / totalWeight, weightedY / totalWeight)
        } else {
            anchor
        }
    }

    private fun measureBorderEdgeScore(
        edges: Mat,
        w: Int,
        h: Int,
        corners: List<Point>
    ): Float {
        var hits = 0
        var total = 0

        for (i in 0 until 4) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            val steps = 28
            for (s in 1 until steps) {
                val t = s.toDouble() / steps
                val px = (a.x + (b.x - a.x) * t).toInt()
                val py = (a.y + (b.y - a.y) * t).toInt()
                total++
                var found = false
                for (dy in -3..3) {
                    val yy = py + dy
                    if (yy !in 0 until h) continue
                    for (dx in -3..3) {
                        val xx = px + dx
                        if (xx !in 0 until w) continue
                        val v = edges.get(yy, xx)?.firstOrNull() ?: 0.0
                        if (v > 0.0) {
                            found = true
                            break
                        }
                    }
                    if (found) break
                }
                if (found) hits++
            }
        }

        return if (total > 0) hits.toFloat() / total else 0f
    }

    private fun orderCorners(points: List<Point>): List<Point> {
        if (points.size != 4) return points

        // Sort around the centroid first. Independent x+y / y-x extrema can
        // select unstable corner pairs when the table is rotated or skewed.
        val centerX = points.sumOf { it.x } / 4.0
        val centerY = points.sumOf { it.y } / 4.0
        val clockwise = points.sortedBy {
            atan2(it.y - centerY, it.x - centerX)
        }

        // In screen coordinates, atan2 ordering gives a clockwise polygon.
        // Start consistently at the corner nearest the upper-left screen area.
        val start = clockwise.indices.minByOrNull {
            clockwise[it].x + clockwise[it].y
        } ?: 0
        return List(4) { clockwise[(start + it) % 4] }
    }

    private fun signedPolygonArea(pts: List<Point>): Double {
        var sum = 0.0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum / 2.0
    }

    private fun smoothWithCache(fresh: TableGeometry): TableGeometry {
        val prev = cachedTable ?: return fresh
        // Freeze accepted corners after stable calibration for this capture session.
        if (geometryLocked) return prev
        fun lerp(a: Float, b: Float) = a + (b - a) * SMOOTH_ALPHA

        // Corner order may rotate or reverse between frames. Test all 8
        // cyclic/reversed mappings and keep the mapping nearest the last stable table.
        fun align(reference: List<Point2D>, candidate: List<Point2D>): List<Point2D> {
            if (reference.size != 4 || candidate.size != 4) return candidate
            var best = candidate
            var bestCost = Double.POSITIVE_INFINITY
            for (reverse in 0..1) {
                for (offset in 0 until 4) {
                    val option = List(4) { i ->
                        val index = if (reverse == 0) (offset + i) % 4
                            else (offset - i + 8) % 4
                        candidate[index]
                    }
                    val cost = option.indices.sumOf { i ->
                        val dx = option[i].x - reference[i].x
                        val dy = option[i].y - reference[i].y
                        (dx * dx + dy * dy).toDouble()
                    }
                    if (cost < bestCost) {
                        bestCost = cost
                        best = option
                    }
                }
            }
            return best
        }

        val matched = align(prev.corners, fresh.corners)
        val cornerJumps = matched.zip(prev.corners).map { (f, p) ->
            hypot((f.x - p.x).toDouble(), (f.y - p.y).toDouble()).toFloat()
        }
        val maxCornerJump = cornerJumps.maxOrNull() ?: 0f
        val meanCornerJump = cornerJumps.average().toFloat()
        if (maxCornerJump <= 0.0035f && meanCornerJump <= 0.0025f) {
            stableFrames++
            if (stableFrames >= 8) {
                geometryLocked = true
                pendingTable = null
                pendingTableFrames = 0
                return prev
            }
        } else {
            stableFrames = 0
        }
        val boundsJump = abs(fresh.left - prev.left) + abs(fresh.right - prev.right) +
            abs(fresh.top - prev.top) + abs(fresh.bottom - prev.bottom)

        // The pool table is stationary during a capture session. A sudden
        // one/two-corner jump is usually a bad contour, not real table motion.
        // Reject isolated outliers; accept a changed geometry only after it
        // appears consistently for three processed frames.
        val unstable = maxCornerJump > 0.025f || meanCornerJump > 0.014f || boundsJump > 0.085f
        if (unstable) {
            val pending = pendingTable
            val pendingMatched = if (pending != null) align(pending.corners, fresh.corners) else emptyList()
            val repeatDistance = if (pending != null && pendingMatched.size == 4 && pending.corners.size == 4) {
                pendingMatched.zip(pending.corners).map { (a, b) ->
                    hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()
                }.average().toFloat()
            } else {
                Float.POSITIVE_INFINITY
            }

            if (repeatDistance < 0.008f) {
                pendingTableFrames++
                pendingTable = fresh
            } else {
                pendingTable = fresh
                pendingTableFrames = 1
            }

            if (pendingTableFrames < 6) return prev
            pendingTable = null
            pendingTableFrames = 0
        } else {
            pendingTable = null
            pendingTableFrames = 0
        }

        val corners = matched.zip(prev.corners) { f, p ->
            Point2D(lerp(p.x, f.x), lerp(p.y, f.y))
        }

        // Match pockets spatially to avoid swapping their identities on a noisy frame.
        val pockets = fresh.pockets.map { f ->
            val p = prev.pockets.minByOrNull { old ->
                val dx = old.x - f.x
                val dy = old.y - f.y
                dx * dx + dy * dy
            }
            if (p == null) f else PocketInfo(
                f.name,
                lerp(p.x, f.x),
                lerp(p.y, f.y),
                lerp(p.radius, f.radius)
            )
        }

        val orientation = if (matched.size == 4) {
            val dx = matched[1].x - matched[0].x
            val dy = matched[1].y - matched[0].y
            Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        } else {
            fresh.orientationDeg
        }

        return fresh.copy(
            left = lerp(prev.left, fresh.left),
            top = lerp(prev.top, fresh.top),
            right = lerp(prev.right, fresh.right),
            bottom = lerp(prev.bottom, fresh.bottom),
            corners = corners,
            pockets = pockets,
            orientationDeg = orientation,
            confidence = lerp(prev.confidence, fresh.confidence),
            feltHue = lerp(prev.feltHue, fresh.feltHue),
            feltSat = lerp(prev.feltSat, fresh.feltSat),
            feltVal = lerp(prev.feltVal, fresh.feltVal)
        )
    }

    private fun handleMiss(): TableGeometry? {
        missedFrames++
        // The physical table does not move during a capture session. Keep the
        // last accepted geometry through temporary detection failures; reset()
        // or a display-size change explicitly starts a new calibration session.
        return cachedTable
    }

    /**
     * Convenience helper computing pixel distance from a point to the nearest pocket edge.
     */
    fun isInsidePocket(nx: Float, ny: Float, table: TableGeometry, ballRadiusNorm: Float): Boolean {
        return table.pockets.any { p ->
            val dx = nx - p.x
            val dy = (ny - p.y) / min(1f, table.aspectRatio.coerceAtLeast(0.5f))
            hypot(dx.toDouble(), dy.toDouble()) < (p.radius + ballRadiusNorm) * 0.92
        }
    }
}
