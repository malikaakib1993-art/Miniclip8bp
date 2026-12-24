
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

    fun detect(bitmap: Bitmap): List<Ball> {
        if (bitmap.isRecycled) return emptyList()

        val w = bitmap.width
        val h = bitmap.height

        val rgba = Mat()
        val gray = Mat()
        val small = Mat()
        val blurred = Mat()
        val circles = Mat()

        val found = mutableListOf<Ball>()

        try {
            Utils.bitmapToMat(bitmap, rgba)

            Imgproc.cvtColor(
                rgba, gray, Imgproc.COLOR_RGBA2GRAY
            )

            val scale = 720.0 / w
            val sw = 720
            val sh = (h * scale).toInt()

            Imgproc.resize(
                gray, small,
                Size(sw.toDouble(), sh.toDouble())
            )

            Imgproc.GaussianBlur(
                small, blurred,
                Size(9.0, 9.0), 2.0
            )

            Imgproc.HoughCircles(
                blurred,
                circles,
                Imgproc.HOUGH_GRADIENT,
                1.2,
                16.0,
                100.0,
                22.0,
                5,
                18
            )

            for (i in 0 until circles.cols()) {
                val circle = circles.get(0, i) ?: continue
                if (circle.size < 3) continue

                val nx = circle[0] / sw
                val ny = circle[1] / sh

                if (nx !in 0.06..0.94 ||
                    ny !in 0.12..0.88) continue

                val px = (nx * w).toInt().coerceIn(0, w - 1)
                val py = (ny * h).toInt().coerceIn(0, h - 1)

                val color = bitmap.getPixel(px, py)
                val r = Color.red(color)
                val g = Color.green(color)
                val b = Color.blue(color)

                val brightness = (r + g + b) / 3
                val saturation = maxOf(r, g, b) - minOf(r, g, b)

                val kind =
                    if (brightness > 190 && saturation < 55)
                        "cue"
                    else
                        "object"

                val ball = Ball(nx.toFloat(), ny.toFloat(), kind)

                if (found.none {
                    hypot(
                        (it.x - ball.x).toDouble(),
                        (it.y - ball.y).toDouble()
                    ) < 0.025
                }) {
                    found.add(ball)
                }
            }

            return found.take(16)

        } catch (e: Exception) {
            android.util.Log.e("BoardDetector", "Detection error", e)
            return emptyList()
        } finally {
            rgba.release()
            gray.release()
            small.release()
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
