package com.example.eightballai.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.eightballai.aiming.Ball
import kotlin.math.cos
import kotlin.math.sin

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
        val whiteCount: Int,
        val longestRun: Int,
        val score: Float,
        val targetDistance: Float
    )

    fun detect(bitmap: Bitmap, balls: List<Ball>, table: TableGeometry? = null): AimLine? {
        if (bitmap.isRecycled) return null

        val cue = balls.firstOrNull { it.kind == "cue" } ?: return null

        val w = bitmap.width
        val h = bitmap.height
        if (w < h) return null

        val cx = cue.x * w
        val cy = cue.y * h

        val ballRadius = (w * 0.0085f).coerceIn(10f, 28f)
        val cueRadius = (cue.radius * w).coerceIn(ballRadius * 0.65f, ballRadius * 1.5f)
        val startDistance = cueRadius * 1.15f
        val maxDistance = w * 0.48f
        val sampleStep = 1.5f

        val objectBalls = balls.filter { it.kind != "cue" }

        var best: RayResult? = null

        // Sweep all directions at 1-degree resolution, then refine the best ray.
        var angle = 0.0
        while (angle < 360.0) {
            val res = traceRay(
                bitmap, w, h, cx, cy, angle,
                startDistance, maxDistance, sampleStep,
                objectBalls, ballRadius, table
            )
            if (res != null && (best == null || res.score > best.score)) {
                best = res
            }
            angle += 1.0
        }

        val coarseBest = best ?: return null

        // Fine sweep around the best coarse angle in 0.5-degree steps.
        var fineAngle = coarseBest.angleDeg - 1.0
        while (fineAngle <= coarseBest.angleDeg + 1.0) {
            val res = traceRay(
                bitmap, w, h, cx, cy, fineAngle,
                startDistance, maxDistance, sampleStep,
                objectBalls, ballRadius, table
            )
            if (res != null && res.score > best!!.score) {
                best = res
            }
            fineAngle += 0.25
        }

        val winner = best ?: return null
        val rad = Math.toRadians(winner.angleDeg)
        val visibleEndDistance = maxOf(winner.endDistance, winner.targetDistance)
        val endX = (cx + cos(rad) * visibleEndDistance).toFloat().coerceIn(0f, (w - 1).toFloat())
        val endY = (cy + sin(rad) * visibleEndDistance).toFloat().coerceIn(0f, (h - 1).toFloat())

        return AimLine(
            cx / w,
            cy / h,
            endX / w,
            endY / h
        )
    }

    private fun traceRay(
        bitmap: Bitmap,
        w: Int,
        h: Int,
        cx: Float,
        cy: Float,
        angleDeg: Double,
        startDistance: Float,
        maxDistance: Float,
        sampleStep: Float,
        objectBalls: List<Ball>,
        ballRadius: Float,
        table: TableGeometry?
    ): RayResult? {
        val rad = Math.toRadians(angleDeg)
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()
        // Perpendicular unit vector for thin anti-aliased lines.
        val pxNorm = -uy
        val pyNorm = ux

        val ballSkipSq = ballRadius * ballRadius * 1.6f
        // The aiming guide must begin immediately outside the cue ball.
        // Large lead-in gaps let unrelated white UI/reticle marks win the 360° sweep.
        val maxLeadInMisses = 8
        val maxGapMisses = 12

        var started = false
        var whiteCount = 0
        var currentRun = 0
        var longestRun = 0
        var gapCount = 0
        var leadInMisses = 0
        var lastWhiteDistance = 0f

        var distance = startDistance
        while (distance <= maxDistance) {
            val sx = cx + ux * distance
            val sy = cy + uy * distance
            val ix = sx.toInt()
            val iy = sy.toInt()

            if (ix !in 1 until (w - 1) || iy !in 1 until (h - 1)) break
            if (table != null && (sx / w < table.left || sx / w > table.right || sy / h < table.top || sy / h > table.bottom)) break

            // Skip pixels inside detected object balls without breaking the segment.
            val insideBall = objectBalls.any { ball ->
                val dx = sx - ball.x * w
                val dy = sy - ball.y * h
                dx * dx + dy * dy < ballSkipSq
            }

            if (!insideBall) {
                val isWhite = isWhiteAt(bitmap, ix, iy) ||
                    isWhiteAt(bitmap, (sx + pxNorm * 2.0f).toInt().coerceIn(0, w - 1), (sy + pyNorm * 2.0f).toInt().coerceIn(0, h - 1)) ||
                    isWhiteAt(bitmap, (sx - pxNorm * 2.0f).toInt().coerceIn(0, w - 1), (sy - pyNorm * 2.0f).toInt().coerceIn(0, h - 1)) ||
                    isWhiteAt(bitmap, (sx + pxNorm * 3.5f).toInt().coerceIn(0, w - 1), (sy + pyNorm * 3.5f).toInt().coerceIn(0, h - 1)) ||
                    isWhiteAt(bitmap, (sx - pxNorm * 3.5f).toInt().coerceIn(0, w - 1), (sy - pyNorm * 3.5f).toInt().coerceIn(0, h - 1))

                if (isWhite) {
                    started = true
                    gapCount = 0
                    whiteCount++
                    currentRun++
                    if (currentRun > longestRun) longestRun = currentRun
                    lastWhiteDistance = distance
                } else {
                    currentRun = 0
                    if (started) {
                        gapCount++
                        if (gapCount > maxGapMisses) break
                    } else {
                        leadInMisses++
                        if (leadInMisses > maxLeadInMisses) break
                    }
                }
            }

            distance += sampleStep
        }

        if (!started || whiteCount < 4 || longestRun < 2) return null
        if (lastWhiteDistance < startDistance + ballRadius * 0.8f) return null

        // Only accept a white ray that geometrically reaches a detected object ball.
        // This prevents unrelated UI marks and the aiming reticle from becoming a target.
        val target = objectBalls.mapNotNull { ball ->
            val bx = ball.x * w - cx
            val by = ball.y * h - cy
            val along = bx * ux + by * uy
            if (along < startDistance || along > lastWhiteDistance + ballRadius * 5.0f) return@mapNotNull null
            val perpendicular = kotlin.math.abs(bx * uy - by * ux)
            val targetRadius = (ball.radius * w).coerceIn(ballRadius * 0.65f, ballRadius * 1.8f)
            if (perpendicular > targetRadius * 1.8f) return@mapNotNull null
            Triple(ball, along, perpendicular)
        }.minByOrNull { it.second } ?: return null

        val targetDistance = target.second
        val targetOffset = target.third
        val score = whiteCount + longestRun * 2.0f + lastWhiteDistance * 0.025f -
            targetOffset * 0.8f - targetDistance * 0.006f
        return RayResult(
            angleDeg = angleDeg,
            endDistance = lastWhiteDistance,
            whiteCount = whiteCount,
            longestRun = longestRun,
            score = score,
            targetDistance = targetDistance
        )
    }

    private fun isWhiteAt(bitmap: Bitmap, x: Int, y: Int): Boolean {
        val color = bitmap.getPixel(x, y)
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val brightness = (r + g + b) / 3
        val spread = maxOf(r, g, b) - minOf(r, g, b)
        return brightness > 142 && spread < 92
    }
}
