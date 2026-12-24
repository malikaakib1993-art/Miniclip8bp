package com.example.eightballai.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.eightballai.aiming.Ball
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

object BoardDetector {

    // Reference inner-felt measurements for 2400 x 1080 landscape capture.
    private const val REF_W = 2400.0
    private const val REF_H = 1080.0

    private const val LEFT = 448.0
    private const val RIGHT = 1950.0
    private const val TOP = 230.0
    private const val BOTTOM = 1012.0

    private const val SAMPLE_ANGLES = 8

    fun detect(bitmap: Bitmap): List<Ball> {
        if (bitmap.isRecycled) return emptyList()

        val w = bitmap.width
        val h = bitmap.height

        // Ignore portrait frames; table coordinates are defined for landscape play.
        if (w < h) return emptyList()

        val sx = w / REF_W
        val sy = h / REF_H

        val left = (LEFT * sx).toInt().coerceIn(0, w - 1)
        val right = (RIGHT * sx).toInt().coerceIn(left + 1, w)
        val top = (TOP * sy).toInt().coerceIn(0, h - 1)
        val bottom = (BOTTOM * sy).toInt().coerceIn(top + 1, h)

        val tableW = right - left
        val tableH = bottom - top

        val rgba = Mat()
        val gray = Mat()
        val roi = Mat()
        val blurred = Mat()
        val circles = Mat()
        val found = mutableListOf<Ball>()

        try {
            Utils.bitmapToMat(bitmap, rgba)

            Imgproc.cvtColor(
                rgba, gray, Imgproc.COLOR_RGBA2GRAY
            )

            val rect = org.opencv.core.Rect(left, top, tableW, tableH)
            val table = gray.submat(rect)

            val targetWidth = 1459
            val scale = targetWidth.toDouble() / table.cols()
            val targetHeight = (table.rows() * scale).toInt()

            Imgproc.resize(
                table, roi,
                Size(targetWidth.toDouble(), targetHeight.toDouble())
            )

            table.release()

            Imgproc.GaussianBlur(
                roi, blurred,
                Size(7.0, 7.0), 1.5
            )

            // Approximate ball radius at scaled reference resolution.
            val minRadius = 16
            val maxRadius = 28

            Imgproc.HoughCircles(
                blurred,
                circles,
                Imgproc.HOUGH_GRADIENT,
                1.2,
                26.0,
                90.0,
                24.0,
                minRadius,
                maxRadius
            )

            val pockets = listOf(
                left.toFloat() to top.toFloat(),
                (left + right) / 2f to top.toFloat(),
                right.toFloat() to top.toFloat(),
                left.toFloat() to bottom.toFloat(),
                (left + right) / 2f to bottom.toFloat(),
                right.toFloat() to bottom.toFloat()
            )

            val objectCandidates = mutableListOf<Pair<Ball, Float>>()
            val cueCandidates = mutableListOf<Pair<Ball, Float>>()

            for (i in 0 until circles.cols()) {
                val c = circles.get(0, i) ?: continue
                if (c.size < 3) continue

                val cx = c[0]
                val cy = c[1]
                val rRoi = c[2]

                val px = (left + cx / targetWidth * tableW).toFloat()
                val py = (top + cy / targetHeight * tableH).toFloat()
                val radPx = (rRoi / targetWidth * tableW).toFloat().coerceAtLeast(8f)

                val nx = (px / w).coerceIn(0f, 1f)
                val ny = (py / h).coerceIn(0f, 1f)

                // Ignore circles detected right over the six pockets.
                val nearPocket = pockets.any { (kx, ky) ->
                    hypot((px - kx).toDouble(), (py - ky).toDouble()) < radPx * 1.35
                }
                if (nearPocket) continue

                // Estimate the local felt color just outside the circle.
                val (bgR, bgG, bgB) = sampleRingMean(bitmap, w, h, px, py, radPx * 1.30f)

                // Sample the center and inner disk to distinguish solid balls from hollow target rings.
                val innerSamples = sampleDisk(bitmap, w, h, px, py, radPx * 0.42f)
                if (innerSamples.isEmpty()) continue

                var neutralBrightCount = 0
                var brightnessSum = 0f
                var feltDiffSum = 0f

                for (color in innerSamples) {
                    val r = Color.red(color)
                    val g = Color.green(color)
                    val b = Color.blue(color)
                    val brightness = (r + g + b) / 3f
                    val spread = (maxOf(r, g, b) - minOf(r, g, b)).toFloat()

                    brightnessSum += brightness
                    feltDiffSum += colorDist(r, g, b, bgR, bgG, bgB)

                    if (brightness > 175f && spread < 65f) {
                        neutralBrightCount++
                    }
                }

                val n = innerSamples.size.toFloat()
                val neutralBrightRatio = neutralBrightCount / n
                val avgBrightness = brightnessSum / n
                val avgFeltDiff = feltDiffSum / n

                // Reject empty felt circles and hollow aiming target rings whose center shows table felt.
                if (avgFeltDiff < 22f) continue

                // Solid cue ball: bright and neutral across nearly its entire inner disk.
                if (neutralBrightRatio >= 0.72f && avgBrightness > 180f) {
                    val score = neutralBrightRatio * 100f + avgBrightness * 0.25f + avgFeltDiff * 0.2f
                    cueCandidates.add(Ball(nx, ny, "cue") to score)
                } else {
                    objectCandidates.add(Ball(nx, ny, "object") to avgFeltDiff)
                }
            }

            // Pick the single strongest solid cue ball candidate.
            val cue = cueCandidates.maxByOrNull { it.second }?.first
            if (cue != null) found.add(cue)

            // Add object balls strongest-first while deduplicating nearby hits.
            for ((ball, _) in objectCandidates.sortedByDescending { it.second }) {
                val duplicate = found.any {
                    hypot(
                        (it.x - ball.x).toDouble(),
                        (it.y - ball.y).toDouble()
                    ) < 0.025
                }

                if (!duplicate) found.add(ball)
            }

            return found.take(16)

        } catch (e: Exception) {
            android.util.Log.e(
                "BoardDetector",
                "Detection error",
                e
            )
            return emptyList()
        } finally {
            rgba.release()
            gray.release()
            roi.release()
            blurred.release()
            circles.release()
        }
    }

    private fun sampleDisk(
        bitmap: Bitmap,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        innerRadius: Float
    ): List<Int> {
        val result = ArrayList<Int>(SAMPLE_ANGLES + 1)
        val ix = cx.toInt().coerceIn(0, w - 1)
        val iy = cy.toInt().coerceIn(0, h - 1)
        result.add(bitmap.getPixel(ix, iy))

        for (i in 0 until SAMPLE_ANGLES) {
            val angle = i * (2.0 * Math.PI / SAMPLE_ANGLES)
            val sx = (cx + cos(angle) * innerRadius).toInt().coerceIn(0, w - 1)
            val sy = (cy + sin(angle) * innerRadius).toInt().coerceIn(0, h - 1)
            result.add(bitmap.getPixel(sx, sy))
        }
        return result
    }

    private fun sampleRingMean(
        bitmap: Bitmap,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        radius: Float
    ): Triple<Float, Float, Float> {
        var rSum = 0f
        var gSum = 0f
        var bSum = 0f
        var count = 0

        for (i in 0 until SAMPLE_ANGLES) {
            val angle = i * (2.0 * Math.PI / SAMPLE_ANGLES)
            val sx = (cx + cos(angle) * radius).toInt()
            val sy = (cy + sin(angle) * radius).toInt()
            if (sx in 0 until w && sy in 0 until h) {
                val color = bitmap.getPixel(sx, sy)
                rSum += Color.red(color)
                gSum += Color.green(color)
                bSum += Color.blue(color)
                count++
            }
        }

        if (count == 0) return Triple(0f, 0f, 0f)
        return Triple(rSum / count, gSum / count, bSum / count)
    }

    private fun colorDist(
        r1: Int,
        g1: Int,
        b1: Int,
        r2: Float,
        g2: Float,
        b2: Float
    ): Float {
        return (abs(r1 - r2) + abs(g1 - g2) + abs(b1 - b2)) / 3f
    }

    fun demoBalls() = listOf(
        Ball(.30f, .50f, "cue"),
        Ball(.52f, .46f, "object"),
        Ball(.68f, .40f, "object")
    )
}
