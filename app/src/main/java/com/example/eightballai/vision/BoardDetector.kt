
package com.example.eightballai.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.eightballai.aiming.Ball
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot

object BoardDetector {

    // Reference measurements for 2400 x 1080 landscape capture.
    private const val REF_W = 2400.0
    private const val REF_H = 1080.0

    private const val LEFT = 470.0
    private const val RIGHT = 1929.0
    private const val TOP = 256.0
    private const val BOTTOM = 985.0

    fun detect(bitmap: Bitmap): List<Ball> {
        if (bitmap.isRecycled) return emptyList()

        val w = bitmap.width
        val h = bitmap.height

        val sx = w / REF_W
        val sy = h / REF_H

        val left = (LEFT * sx).toInt().coerceIn(0, w - 1)
        val right = (RIGHT * sx).toInt().coerceIn(left + 1, w)
        val top = (TOP * sy).toInt().coerceIn(0, h - 1)
        val bottom = (BOTTOM * sy).toInt().coerceIn(top + 1, h)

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

            val rect = org.opencv.core.Rect(
                left, top, right - left, bottom - top
            )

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

            // Approximate ball radius at reference resolution.
            val radiusScale = sx
            val minRadius = (9.0 * radiusScale).toInt().coerceAtLeast(5)
            val maxRadius = (14.0 * radiusScale).toInt().coerceAtLeast(minRadius + 1)

            Imgproc.HoughCircles(
                blurred,
                circles,
                Imgproc.HOUGH_GRADIENT,
                1.2,
                28.0 * radiusScale,
                100.0,
                27.0,
                minRadius,
                maxRadius
            )

            val candidates = mutableListOf<Ball>()
            val cueCandidates = mutableListOf<Ball>()

            for (i in 0 until circles.cols()) {
                val c = circles.get(0, i) ?: continue
                if (c.size < 3) continue

                val cx = c[0]
                val cy = c[1]

                val nx = (left + cx / targetWidth * (right - left)) / w
                val ny = (top + cy / targetHeight * (bottom - top)) / h

                // Keep ball centers away from cushions and pockets.
                val px = (nx * w).toInt().coerceIn(0, w - 1)
                val py = (ny * h).toInt().coerceIn(0, h - 1)

                val color = bitmap.getPixel(px, py)
                val r = Color.red(color)
                val g = Color.green(color)
                val b = Color.blue(color)

                val brightness = (r + g + b) / 3
                val spread = maxOf(r, g, b) - minOf(r, g, b)

                val ball = Ball(
                    nx.toFloat(),
                    ny.toFloat(),
                    "object"
                )

                // Cue ball candidate: bright and nearly neutral.
                if (brightness > 185 && spread < 65) {
                    cueCandidates.add(
                        Ball(nx.toFloat(), ny.toFloat(), "cue")
                    )
                } else {
                    // Reject dark table background and weak color candidates.
                    if (brightness in 35..220 && spread > 18) {
                        candidates.add(ball)
                    }
                }
            }

            // Only one cue ball is allowed.
            val cue = cueCandidates.maxByOrNull { candidate ->
                val x = (candidate.x * w).toInt().coerceIn(0, w - 1)
                val y = (candidate.y * h).toInt().coerceIn(0, h - 1)
                val color = bitmap.getPixel(x, y)
                Color.red(color) + Color.green(color) + Color.blue(color)
            }

            if (cue != null) found.add(cue)

            // Remove duplicate detections near the same ball.
            for (ball in candidates) {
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

    fun demoBalls() = listOf(
        Ball(.30f, .50f, "cue"),
        Ball(.52f, .46f, "object"),
        Ball(.68f, .40f, "object")
    )
}
