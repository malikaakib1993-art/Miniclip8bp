package com.example.eightballai.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.eightballai.aiming.Ball
import kotlin.math.*

object WhiteAimLineDetector {

    data class AimLine(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float
    )

    fun detect(bitmap: Bitmap, balls: List<Ball>): AimLine? {
        if (bitmap.isRecycled) return null

        val cue = balls.firstOrNull { it.kind == "cue" } ?: return null

        val w = bitmap.width
        val h = bitmap.height

        val cx = cue.x * w
        val cy = cue.y * h

        val ballRadius = (w * 0.009f).coerceIn(12f, 28f)
        val startDistance = ballRadius * 1.8f
        val maxDistance = w * 0.36f
        val sampleStep = 3f

        var bestLine: AimLine? = null
        var bestScore = 0f

        // Scan all directions in 2-degree increments.
        for (angle in 0 until 360 step 2) {
            val radians = Math.toRadians(angle.toDouble())
            val ux = cos(radians).toFloat()
            val uy = sin(radians).toFloat()

            var whiteCount = 0
            var currentRun = 0
            var longestRun = 0
            var lastWhiteDistance = 0f

            var distance = startDistance

            while (distance <= maxDistance) {
                val px = (cx + ux * distance).toInt()
                val py = (cy + uy * distance).toInt()

                if (px !in 0 until w || py !in 0 until h) break

                // Ignore pixels inside detected balls.
                val insideBall = balls.any { ball ->
                    val bx = ball.x * w
                    val by = ball.y * h
                    val dx = px - bx
                    val dy = py - by
                    dx * dx + dy * dy < ballRadius * ballRadius * 1.7f
                }

                if (!insideBall) {
                    val color = bitmap.getPixel(px, py)

                    val r = Color.red(color)
                    val g = Color.green(color)
                    val b = Color.blue(color)

                    val brightness = (r + g + b) / 3
                    val spread = maxOf(r, g, b) - minOf(r, g, b)

                    if (brightness > 185 && spread < 45) {
                        whiteCount++
                        currentRun++
                        longestRun = maxOf(longestRun, currentRun)
                        lastWhiteDistance = distance
                    } else {
                        currentRun = 0
                    }
                }

                distance += sampleStep
            }

            // Require a sufficiently long, consistent white segment.
            val score = whiteCount + longestRun * 1.5f

            if (
                whiteCount >= 8 &&
                longestRun >= 4 &&
                score > bestScore
            ) {
                bestScore = score

                bestLine = AimLine(
                    cx / w,
                    cy / h,
                    (cx + ux * lastWhiteDistance) / w,
                    (cy + uy * lastWhiteDistance) / h
                )
            }
        }

        return bestLine
    }
}
