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

    data class RestingPosition(
        val kind: String,
        val x: Double,
        val y: Double
    )

    /**
     * Approximate equal-mass ball collision simulation in unit table coordinates.
     * Starts the cue ball along the selected aim ray, resolves ball/ball and rail
     * impacts, and applies rolling friction until the balls settle.
     * This is a visual estimate, not a game-physics guarantee.
     */
    fun predictRestingPositions(
        balls: List<Ball>,
        cueIndex: Int,
        aimX: Double,
        aimY: Double,
        bounds: TableBounds = TableBounds(0.025, 0.975, 0.025, 0.975),
        ballRadius: Double = 1.0 / 69.0,
        initialSpeed: Double = 1.25,
        powerPercent: Int? = null,
        spinX: Double = 0.0,
        spinY: Double = 0.0,
        cueForceStat: Int = 5,
        cueSpinStat: Int = 5
    ): List<RestingPosition> {
        if (cueIndex !in balls.indices || balls.size < 2) return emptyList()
        // MiniClip power is nonlinear and depends on the equipped cue's Force stat.
        // Until calibrated against captured matches, this is a tunable visual model.
        val power = (powerPercent ?: 60).coerceIn(1, 100) / 100.0
        val forceFactor = 0.82 + cueForceStat.coerceIn(1, 10) * 0.036
        val launchSpeed = if (powerPercent == null) initialSpeed.coerceIn(0.25, 2.2)
            else (0.28 + 1.72 * power.pow(1.28)) * forceFactor
        val verticalSpin = spinY.coerceIn(-1.0, 1.0) * (cueSpinStat.coerceIn(1, 10) / 10.0)
        val sideSpin = spinX.coerceIn(-1.0, 1.0) * (cueSpinStat.coerceIn(1, 10) / 10.0)
        val count = balls.size
        val x = DoubleArray(count) { balls[it].x.toDouble() }
        val y = DoubleArray(count) { balls[it].y.toDouble() }
        val vx = DoubleArray(count)
        val vy = DoubleArray(count)
        val dx = aimX - x[cueIndex]
        val dy = aimY - y[cueIndex]
        val length = hypot(dx, dy)
        if (length < 1e-6) return emptyList()
        vx[cueIndex] = dx / length * launchSpeed
        vy[cueIndex] = dy / length * launchSpeed

        val radius = ballRadius.coerceIn(0.006, 0.025)
        val diameter = radius * 2.0
        val dt = 0.02
        val friction = 0.82
        val railLoss = 0.82
        val sideRailEffect = 0.10 * sideSpin
        val followDrawEffect = 0.08 * verticalSpin
        repeat(700) {
            var moving = false
            for (i in 0 until count) {
                val speed = hypot(vx[i], vy[i])
                if (speed > 0.008) {
                    moving = true
                    x[i] += vx[i] * dt
                    y[i] += vy[i] * dt
                    val nextSpeed = (speed - friction * dt).coerceAtLeast(0.0)
                    val scale = if (speed > 1e-9) nextSpeed / speed else 0.0
                    vx[i] *= scale
                    vy[i] *= scale

                    if (x[i] < bounds.left + radius) {
                        x[i] = bounds.left + radius
                        vx[i] = abs(vx[i]) * railLoss
                        if (i == cueIndex) vy[i] += sideRailEffect * speed * 0.18
                    } else if (x[i] > bounds.right - radius) {
                        x[i] = bounds.right - radius
                        vx[i] = -abs(vx[i]) * railLoss
                        if (i == cueIndex) vy[i] -= sideRailEffect * speed * 0.18
                    }
                    if (y[i] < bounds.top + radius) {
                        y[i] = bounds.top + radius
                        vy[i] = abs(vy[i]) * railLoss
                        if (i == cueIndex) vx[i] -= sideRailEffect * speed * 0.18
                    } else if (y[i] > bounds.bottom - radius) {
                        y[i] = bounds.bottom - radius
                        vy[i] = -abs(vy[i]) * railLoss
                        if (i == cueIndex) vx[i] += sideRailEffect * speed * 0.18
                    }
                } else {
                    vx[i] = 0.0
                    vy[i] = 0.0
                }
            }

            // Equal-mass, near-elastic sphere collisions in the table plane.
            for (i in 0 until count) {
                for (j in i + 1 until count) {
                    var cx = x[j] - x[i]
                    var cy = y[j] - y[i]
                    val distance = hypot(cx, cy)
                    if (distance < diameter && distance > 1e-8) {
                        val nx = cx / distance
                        val ny = cy / distance
                        val relative = (vx[i] - vx[j]) * nx + (vy[i] - vy[j]) * ny
                        if (relative > 0.0) {
                            vx[i] -= relative * nx
                            vy[i] -= relative * ny
                            vx[j] += relative * nx
                            vy[j] += relative * ny
                            // Follow/draw changes cue-ball travel after object contact.
                            val tangentX = -ny
                            val tangentY = nx
                            val cueSpeedAtContact = hypot(vx[cueIndex], vy[cueIndex])
                            if (i == cueIndex) {
                                vx[i] += tangentX * followDrawEffect * cueSpeedAtContact * 0.22
                                vy[i] += tangentY * followDrawEffect * cueSpeedAtContact * 0.22
                            }
                        }
                        val overlap = (diameter - distance) * 0.505
                        x[i] -= nx * overlap
                        y[i] -= ny * overlap
                        x[j] += nx * overlap
                        y[j] += ny * overlap
                    }
                }
            }
            if (!moving && vx.all { abs(it) < 0.008 } && vy.all { abs(it) < 0.008 }) return@repeat
        }
        return balls.indices.map { i ->
            RestingPosition(balls[i].kind, x[i], y[i])
        }
    }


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

    /**
     * Search a ray direction against the four table rails and reflect it at each cushion.
     * This supports up to three cushions and returns a route only when it reaches the target
     * within the supplied tolerance. It is a geometric estimate; pocket jaws/spin are omitted.
     */
    fun multiRailPath(
        startX: Double,
        startY: Double,
        endX: Double,
        endY: Double,
        bounds: TableBounds = TableBounds(),
        maxRails: Int = 3,
        tolerance: Double = 0.018,
        angleStepDegrees: Double = 0.25,
        minRails: Int = 1
    ): RailPath? {
        if (startX !in bounds.left..bounds.right || endX !in bounds.left..bounds.right ||
            startY !in bounds.top..bounds.bottom || endY !in bounds.top..bounds.bottom) return null
        val maxBounces = maxRails.coerceIn(1, 3)
        val step = angleStepDegrees.coerceIn(0.1, 2.0)
        var best: RailPath? = null
        var angle = 0.0
        while (angle < 360.0) {
            val radians = Math.toRadians(angle)
            var x = startX
            var y = startY
            var dx = cos(radians)
            var dy = sin(radians)
            var travelled = 0.0
            val points = mutableListOf(startX to startY)
            var bounces = 0
            var finished = false
            repeat(maxBounces + 1) {
                if (finished) return@repeat
                val tx = when {
                    dx > 1e-9 -> (bounds.right - x) / dx
                    dx < -1e-9 -> (bounds.left - x) / dx
                    else -> Double.POSITIVE_INFINITY
                }
                val ty = when {
                    dy > 1e-9 -> (bounds.bottom - y) / dy
                    dy < -1e-9 -> (bounds.top - y) / dy
                    else -> Double.POSITIVE_INFINITY
                }
                val tRail = minOf(tx, ty)
                if (!tRail.isFinite() || tRail <= 1e-8) return@repeat
                val vx = x + dx * tRail
                val vy = y + dy * tRail
                val ex = endX - x
                val ey = endY - y
                val projection = (ex * dx + ey * dy).coerceAtLeast(0.0)
                val closestX = x + dx * projection
                val closestY = y + dy * projection
                if (bounces >= minRails.coerceIn(1, maxBounces) && projection <= tRail &&
                    hypot(closestX - endX, closestY - endY) <= tolerance) {
                    points.add(endX to endY)
                    travelled += hypot(endX - x, endY - y)
                    val candidate = RailPath("multi", points.toList(), travelled, 0.48f)
                    if (best == null || candidate.length < best!!.length) best = candidate
                    finished = true
                    return@repeat
                }
                points.add(vx to vy)
                travelled += tRail
                x = vx
                y = vy
                bounces++
                if (bounces > maxBounces) return@repeat
                if (abs(tx - ty) < 1e-7) {
                    dx = -dx
                    dy = -dy
                } else if (tx < ty) {
                    dx = -dx
                } else {
                    dy = -dy
                }
            }
            angle += step
        }
        return best
    }

    data class CollisionChain(
        val firstContactX: Double,
        val firstContactY: Double,
        val secondBallX: Double,
        val secondBallY: Double,
        val path: List<Pair<Double, Double>>,
        val confidence: Float
    )

    /**
     * Geometric two-object collision guide: the first ball is driven toward a second ball,
     * which is aligned toward the pocket. It does not simulate ball spin or energy transfer.
     */
    fun combinationPath(
        firstX: Double,
        firstY: Double,
        secondX: Double,
        secondY: Double,
        pocketX: Double,
        pocketY: Double,
        ballRadius: Double
    ): CollisionChain? {
        val secondToPocketX = pocketX - secondX
        val secondToPocketY = pocketY - secondY
        val pocketDistance = hypot(secondToPocketX, secondToPocketY)
        if (pocketDistance < 1e-6) return null
        val ux = secondToPocketX / pocketDistance
        val uy = secondToPocketY / pocketDistance
        val firstContactX = secondX - ux * ballRadius * 2.0
        val firstContactY = secondY - uy * ballRadius * 2.0
        val firstToContact = hypot(firstContactX - firstX, firstContactY - firstY)
        if (firstToContact < 1e-6) return null
        val alignment = abs(
            ((secondX - firstX) * uy - (secondY - firstY) * ux) /
                hypot(secondX - firstX, secondY - firstY)
        )
        val confidence = (1.0 - alignment * 1.8).coerceIn(0.15, 0.78).toFloat()
        return CollisionChain(
            firstContactX, firstContactY, secondX, secondY,
            listOf(firstX to firstY, secondX to secondY, pocketX to pocketY),
            confidence
        )
    }

    /** Suggests relative tip offsets only; values are not game-calibrated. */
    fun suggestSpin(cutAngleDegrees: Double, distance: Double): Pair<Float, Float> {
        val cut = (cutAngleDegrees / 90.0).coerceIn(0.0, 1.0)
        val length = (distance / 0.8).coerceIn(0.0, 1.0)
        val side = ((cut - 0.35) * 0.45).coerceIn(-0.35, 0.35)
        val vertical = (0.12 + length * 0.28).coerceIn(0.0, 0.4)
        return side.toFloat() to vertical.toFloat()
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
