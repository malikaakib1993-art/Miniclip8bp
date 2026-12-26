package com.example.eightballai.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.eightballai.aiming.Ball
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Detects the visible in-game white aiming guide from the cue ball toward the
 * object ball the player is actually aiming at. Candidate directions are derived
 * from detected ball centers instead of sweeping the entire screen.
 */
object WhiteAimLineDetector {

    data class AimLine(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float
    )

    private data class RayResult(
        val angleDeg: Double,
        val endDistance: Float,
        val targetDistance: Float,
        val score: Float
    )

    fun detect(bitmap: Bitmap, balls: List<Ball>, table: TableGeometry? = null): AimLine? {
        if (bitmap.isRecycled) return null
        val cue = balls.firstOrNull { it.kind == "cue" } ?: return null

        val w = bitmap.width
        val h = bitmap.height
        if (w < h || w <= 0 || h <= 0) return null

        val cx = cue.x * w
        val cy = cue.y * h
        val cueRadius = (cue.radius * w).coerceIn(8f, 28f)
        val startDistance = cueRadius * 1.05f
        val objectBalls = balls.filter { it.kind != "cue" }
        if (objectBalls.isEmpty()) return null

        var best: RayResult? = null
        // A small fan accommodates ball-center localization error without the
        // expensive 360-degree scan that previously missed the user's thin guide.
        for (target in objectBalls) {
            val dx = target.x * w - cx
            val dy = target.y * h - cy
            val targetDistance = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
            val targetRadius = (target.radius * w).coerceIn(cueRadius * 0.65f, cueRadius * 1.7f)
            if (targetDistance < startDistance + targetRadius * 0.8f) continue

            val baseAngle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
            // Search only the angular width that can physically intersect this ball.
            // Nearby targets get a wider fan; distant targets need less angular work.
            val maxOffset = Math.toDegrees(
                kotlin.math.asin((targetRadius * 1.7f / targetDistance).coerceIn(0.025f, 0.22f).toDouble())
            ).toFloat().coerceIn(1.5f, 12f)
            val offsetSteps = maxOffset.toInt().coerceAtLeast(2)
            for (step in -offsetSteps..offsetSteps) {
                val angle = baseAngle + step.toFloat()
                val candidate = traceToTarget(
                    bitmap = bitmap,
                    w = w,
                    h = h,
                    cx = cx,
                    cy = cy,
                    angleDeg = angle,
                    startDistance = startDistance,
                    targetDx = dx,
                    targetDy = dy,
                    targetRadius = targetRadius,
                    objectBalls = objectBalls,
                    table = table
                ) ?: continue

                if (best == null || candidate.score > best.score) best = candidate
            }
        }

        val winner = best ?: return null
        val rad = Math.toRadians(winner.angleDeg)
        val endX = (cx + cos(rad) * winner.targetDistance).toFloat().coerceIn(0f, (w - 1).toFloat())
        val endY = (cy + sin(rad) * winner.targetDistance).toFloat().coerceIn(0f, (h - 1).toFloat())

        return AimLine(cx / w, cy / h, endX / w, endY / h)
    }

    private fun traceToTarget(
        bitmap: Bitmap,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        angleDeg: Double,
        startDistance: Float,
        targetDx: Float,
        targetDy: Float,
        targetRadius: Float,
        objectBalls: List<Ball>,
        table: TableGeometry?
    ): RayResult? {
        val rad = Math.toRadians(angleDeg)
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()
        val px = -uy
        val py = ux
        val targetAlong = targetDx * ux + targetDy * uy
        val targetOffset = abs(targetDx * uy - targetDy * ux)
        if (targetAlong <= startDistance + 5f || targetOffset > targetRadius * 1.95f) return null
        val targetEnd = targetAlong - targetRadius * 0.35f
        if (targetEnd <= startDistance + 5f) return null

        var distance = startDistance
        var whiteCount = 0
        var currentRun = 0
        var longestRun = 0
        var lastWhiteDistance = 0f
        var misses = 0
        val sampleStep = 2f

        while (distance <= targetEnd) {
            val sx = cx + ux * distance
            val sy = cy + uy * distance
            val ix = sx.toInt()
            val iy = sy.toInt()
            if (ix !in 1 until (w - 1) || iy !in 1 until (h - 1)) break

            if (table != null &&
                (sx / w < table.left || sx / w > table.right ||
                 sy / h < table.top || sy / h > table.bottom)
            ) break

            // Ignore pixels inside any detected object ball; the guide normally
            // ends at the target's contact ring, before the ball itself.
            val insideBall = objectBalls.any { ball ->
                val bx = sx - ball.x * w
                val by = sy - ball.y * h
                val radius = (ball.radius * w).coerceIn(targetRadius * 0.65f, targetRadius * 1.7f)
                bx * bx + by * by < radius * radius * 0.72f
            }

            val isWhite = !insideBall && (
                isWhiteAt(bitmap, ix, iy) ||
                isWhiteAt(bitmap, (sx + px * 2.2f).toInt().coerceIn(0, w - 1), (sy + py * 2.2f).toInt().coerceIn(0, h - 1)) ||
                isWhiteAt(bitmap, (sx - px * 2.2f).toInt().coerceIn(0, w - 1), (sy - py * 2.2f).toInt().coerceIn(0, h - 1))
            )

            if (isWhite) {
                whiteCount++
                currentRun++
                longestRun = maxOf(longestRun, currentRun)
                lastWhiteDistance = distance
                misses = 0
            } else {
                currentRun = 0
                misses++
                // Permit small gaps from anti-aliasing and the aiming reticle,
                // but reject isolated white UI marks.
                if (whiteCount > 0 && misses > 9) break
            }

            distance += sampleStep
        }

        if (whiteCount < 3 || longestRun < 2) return null
        if (lastWhiteDistance < startDistance + 12f) return null

        val score = whiteCount * 2.0f + longestRun * 3.0f +
            lastWhiteDistance * 0.01f - targetOffset * 1.35f
        return RayResult(angleDeg, lastWhiteDistance, targetAlong, score)
    }

    private fun isWhiteAt(bitmap: Bitmap, x: Int, y: Int): Boolean {
        val color = bitmap.getPixel(x, y)
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val brightness = (r + g + b) / 3
        val spread = maxOf(r, g, b) - minOf(r, g, b)
        return brightness > 145 && spread < 105
    }
}
