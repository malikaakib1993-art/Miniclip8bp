package com.example.eightballai.aiming

import kotlin.math.*

data class Ball(
    val x: Float,
    val y: Float,
    val kind: String = "object",
    val radius: Float = 0.0092f,
    val confidence: Float = 1f
)

data class ShotGuide(
    val angleDegrees: Double,
    val contactX: Double,
    val contactY: Double,
    val path: List<Pair<Double, Double>>
)

data class TableBounds(
    val left: Double = 0.0,
    val right: Double = 1.0,
    val top: Double = 0.0,
    val bottom: Double = 1.0
)

data class RailPath(
    val rail: String,
    val points: List<Pair<Double, Double>>,
    val length: Double,
    val confidence: Float
)

object ShotSolver {

    fun straight(cue: Ball, target: Ball, ballRadius: Double = 0.012): ShotGuide {
        val dx = (target.x - cue.x).toDouble()
        val dy = (target.y - cue.y).toDouble()
        val len = hypot(dx, dy).coerceAtLeast(1e-6)
        val ux = dx / len
        val uy = dy / len
        return ShotGuide(
            Math.toDegrees(atan2(dy, dx)),
            target.x - ux * ballRadius.toFloat(),
            target.y - uy * ballRadius.toFloat(),
            listOf(cue.x.toDouble() to cue.y.toDouble(), target.x.toDouble() to target.y.toDouble())
        )
    }

    /**
     * Find the shortest physically valid single-cushion route between two points.
     * Coordinates must be in the same rectangular/table-local coordinate space.
     */
    fun bestOneRailPath(
        startX: Double,
        startY: Double,
        endX: Double,
        endY: Double,
        bounds: TableBounds = TableBounds(),
        confidence: Float = 0.72f
    ): RailPath? {
        val candidates = listOf(
            oneRailPath(startX, startY, endX, endY, "left", bounds, confidence),
            oneRailPath(startX, startY, endX, endY, "right", bounds, confidence),
            oneRailPath(startX, startY, endX, endY, "top", bounds, confidence),
            oneRailPath(startX, startY, endX, endY, "bottom", bounds, confidence)
        ).filterNotNull()
        return candidates.minByOrNull { it.length }
    }

    fun oneRailPath(
        startX: Double,
        startY: Double,
        endX: Double,
        endY: Double,
        rail: String,
        bounds: TableBounds = TableBounds(),
        confidence: Float = 0.72f
    ): RailPath? {
        if (startX !in bounds.left..bounds.right || endX !in bounds.left..bounds.right ||
            startY !in bounds.top..bounds.bottom || endY !in bounds.top..bounds.bottom) return null

        val image = when (rail.lowercase()) {
            "left" -> (2.0 * bounds.left - endX) to endY
            "right" -> (2.0 * bounds.right - endX) to endY
            "top" -> endX to (2.0 * bounds.top - endY)
            "bottom" -> endX to (2.0 * bounds.bottom - endY)
            else -> return null
        }
        val dx = image.first - startX
        val dy = image.second - startY
        val t = when (rail.lowercase()) {
            "left" -> if (abs(dx) < 1e-9) return null else (bounds.left - startX) / dx
            "right" -> if (abs(dx) < 1e-9) return null else (bounds.right - startX) / dx
            "top" -> if (abs(dy) < 1e-9) return null else (bounds.top - startY) / dy
            else -> if (abs(dy) < 1e-9) return null else (bounds.bottom - startY) / dy
        }
        if (t <= 0.0 || t >= 1.0) return null
        val hitX = startX + dx * t
        val hitY = startY + dy * t
        val onRail = when (rail.lowercase()) {
            "left", "right" -> hitY in bounds.top..bounds.bottom
            else -> hitX in bounds.left..bounds.right
        }
        if (!onRail) return null

        val length = hypot(hitX - startX, hitY - startY) +
            hypot(endX - hitX, endY - hitY)
        return RailPath(
            rail.lowercase(),
            listOf(startX to startY, hitX to hitY, endX to endY),
            length,
            confidence.coerceIn(0f, 1f)
        )
    }

    /** Compatibility guide for older callers; rails are estimated in an unfolded table. */
    fun bank(
        cue: Ball,
        target: Ball,
        rails: Int,
        left: Double = .08,
        right: Double = .92,
        top: Double = .18,
        bottom: Double = .82
    ): ShotGuide {
        val bounds = TableBounds(left, right, top, bottom)
        val route = bestOneRailPath(
            cue.x.toDouble(), cue.y.toDouble(),
            target.x.toDouble(), target.y.toDouble(), bounds
        )
        val points = route?.points ?: listOf(cue.x.toDouble() to cue.y.toDouble(), target.x.toDouble() to target.y.toDouble())
        val first = points.first()
        val second = points.getOrElse(1) { points.last() }
        return ShotGuide(
            Math.toDegrees(atan2(second.second - first.second, second.first - first.first)),
            target.x.toDouble(), target.y.toDouble(), points
        )
    }

    fun kick(cue: Ball, target: Ball, rail: String): ShotGuide {
        val route = oneRailPath(
            cue.x.toDouble(), cue.y.toDouble(),
            target.x.toDouble(), target.y.toDouble(),
            rail,
            TableBounds(.08, .92, .18, .82)
        )
        val points = route?.points ?: listOf(cue.x.toDouble() to cue.y.toDouble(), target.x.toDouble() to target.y.toDouble())
        val first = points.first()
        val second = points.getOrElse(1) { points.last() }
        return ShotGuide(
            Math.toDegrees(atan2(second.second - first.second, second.first - first.first)),
            target.x.toDouble(), target.y.toDouble(), points
        )
    }

    /** Approximate power guidance only; it is not calibrated to MiniClip's hidden physics. */
    fun estimatePower(distance: Double, cutAngleDegrees: Double, railCount: Int = 0): Int {
        val value = 22.0 + distance.coerceAtLeast(0.0) * 52.0 +
            cutAngleDegrees.coerceIn(0.0, 90.0) * 0.28 + railCount.coerceIn(0, 3) * 5.0
        return value.roundToInt().coerceIn(15, 90)
    }

    /** Relative spin suggestion in table units; never an automatic game input. */
    fun spinOffset(spinX: Float, spinY: Float, power: Float): Pair<Float, Float> =
        (spinX.coerceIn(-1f, 1f) * power.coerceIn(0f, 1f) * .08f) to
            (spinY.coerceIn(-1f, 1f) * power.coerceIn(0f, 1f) * .08f)
}
