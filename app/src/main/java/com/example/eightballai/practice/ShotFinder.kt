package com.example.eightballai.practice

import kotlin.math.acos
import kotlin.math.hypot

private fun table(vararg balls: Triple<Int, Double, Double>) = balls.map { (id, x, y) -> PoolBall(id, x, y) }

enum class ShotType(val label: String, val help: String, val example: List<PoolBall>) {
    STRAIGHT(
        "Straight shot", "Direct into the pocket.",
        table(Triple(CUE_ID, 1.1, 0.15), Triple(1, 1.5, 0.5)),
    ),
    BANK(
        "Bank shot", "The ball hits 1 cushion, then drops.",
        table(Triple(CUE_ID, 1.4, 0.8), Triple(1, 1.3, 0.35)),
    ),
    DOUBLE_BANK(
        "Double bank", "The ball hits 2 cushions, then drops.",
        table(Triple(CUE_ID, 0.7, 0.6), Triple(1, 1.2, 0.5)),
    ),
    KICK(
        "Kick shot", "The cue ball hits 1 cushion first.",
        table(Triple(CUE_ID, 0.5, 0.6), Triple(1, 1.7, 0.75), Triple(2, 1.1, 0.67)),
    ),
    CUSHION(
        "Cushion shot", "The cue ball hits 2 cushions first.",
        table(Triple(CUE_ID, 0.6, 0.5), Triple(1, 0.3, 0.75), Triple(2, 0.45, 0.62)),
    ),
    TRICK(
        "Trick shot", "One ball knocks another in, or 2 balls drop.",
        table(Triple(CUE_ID, 1.1, 0.15), Triple(1, 1.45, 0.5), Triple(2, 1.7, 0.73)),
    );

    /** True if a finished shot really was this type, without potting the cue ball or a wrong ball. */
    fun matches(sim: Simulation, legal: Set<Int>): Boolean {
        val hit = sim.firstHit ?: return false
        if (hit !in legal || sim.potted.isEmpty() || sim.potted.any { it !in legal }) return false
        if (this == TRICK) return sim.cueRailsBeforeHit == 0 && sim.potted.any { it != hit }
        if (hit !in sim.potted) return false
        val cueRails = sim.cueRailsBeforeHit
        val ballRails = sim.railHits(hit)
        return when (this) {
            STRAIGHT -> cueRails == 0 && ballRails == 0
            BANK -> cueRails == 0 && ballRails == 1
            DOUBLE_BANK -> cueRails == 0 && ballRails == 2
            KICK -> cueRails == 1 && ballRails == 0
            CUSHION -> cueRails == 2 && ballRails == 0
            TRICK -> false
        }
    }
}

/**
 * Finds a shot of one type. Mirror images of the pockets and balls give the rough aim, and running
 * the real simulation around that aim proves the shot works.
 */
object ShotFinder {

    private enum class Wall { LEFT, RIGHT, TOP, BOTTOM }

    private data class Aim(val angle: Double, val cost: Double)

    private const val R = PoolTable.BALL_RADIUS
    private const val MAX_CUT = 72.0
    private const val MAX_AIMS = 60
    private val powers = listOf(0.45, 0.65, 0.85, 1.0)
    private val offsets = listOf(0.0) + (1..12).flatMap { listOf(it * 0.1, -it * 0.1) }

    private val singles = Wall.entries.map { listOf(it) }
    private val doubles = Wall.entries.flatMap { a -> Wall.entries.filter { it != a }.map { b -> listOf(a, b) } }

    fun find(balls: List<PoolBall>, type: ShotType): PlannedShot? {
        val cue = balls.firstOrNull { it.id == CUE_ID } ?: return null
        val legal = balls.filter { it.id != CUE_ID && it.id != EIGHT_ID }
            .ifEmpty { balls.filter { it.id == EIGHT_ID } }
        if (legal.isEmpty()) return null
        val ids = legal.map { it.id }.toSet()
        val from = Pt(cue.x, cue.y)

        val aims = when (type) {
            ShotType.STRAIGHT -> legal.flatMap { t -> PoolTable.pockets.mapNotNull { direct(from, t, it) } }
            ShotType.BANK -> banks(from, legal, singles)
            ShotType.DOUBLE_BANK -> banks(from, legal, doubles)
            ShotType.KICK -> kicks(from, legal, singles)
            ShotType.CUSHION -> kicks(from, legal, doubles)
            ShotType.TRICK -> combinations(from, legal)
        }.sortedBy { it.cost }.take(MAX_AIMS)

        fun works(angle: Double, power: Double) =
            type.matches(Simulation(balls, angle, power).apply { runToEnd() }, ids)

        for (offset in offsets) for (aim in aims) for (power in powers) {
            if (works(aim.angle + offset, power)) {
                return PlannedShot(normalise(centre(aim.angle + offset) { works(it, power) }), power, null)
            }
        }
        return null
    }

    /** Moves to the middle of the working range, so a tiny aiming error does not spoil the shot. */
    private fun centre(angle: Double, works: (Double) -> Boolean): Double {
        val step = 0.05
        var low = 0
        var high = 0
        while (low > -30 && works(angle + (low - 1) * step)) low--
        while (high < 30 && works(angle + (high + 1) * step)) high++
        return angle + (low + high) / 2 * step
    }

    private fun banks(cue: Pt, legal: List<PoolBall>, routes: List<List<Wall>>) =
        legal.flatMap { t -> PoolTable.pockets.flatMap { p -> routes.mapNotNull { direct(cue, t, image(p, it)) } } }

    /** Aim that sends [ball] straight at [goal], which may be a mirror image outside the table. */
    private fun direct(cue: Pt, ball: PoolBall, goal: Pt): Aim? {
        val ghost = ghost(Pt(ball.x, ball.y), goal) ?: return null
        val cut = cut(cue, ghost, Pt(ball.x, ball.y))
        if (cut > MAX_CUT) return null
        return Aim(degrees(ghost.x - cue.x, ghost.y - cue.y), cut + 30 * (gap(cue, ghost) + gap(ghost, goal)))
    }

    private fun kicks(cue: Pt, legal: List<PoolBall>, routes: List<List<Wall>>) = legal.flatMap { t ->
        PoolTable.pockets.flatMap { p ->
            val ball = Pt(t.x, t.y)
            val ghost = ghost(ball, p)
            routes.mapNotNull { route ->
                if (ghost == null) return@mapNotNull null
                // Mirroring the ball together with the ghost keeps the cut angle the same.
                val target = image(ghost, route)
                val cut = cut(cue, target, image(ball, route))
                if (cut > MAX_CUT) null
                else Aim(degrees(target.x - cue.x, target.y - cue.y), cut + 30 * (gap(cue, target) + gap(ball, p)))
            }
        }
    }

    private fun combinations(cue: Pt, legal: List<PoolBall>) = legal.flatMap { last ->
        PoolTable.pockets.flatMap { p ->
            val lastAt = Pt(last.x, last.y)
            val between = ghost(lastAt, p)
            legal.filter { it.id != last.id }.mapNotNull { first ->
                val firstAt = Pt(first.x, first.y)
                if (between == null || cut(firstAt, between, lastAt) > MAX_CUT) null
                else direct(cue, first, between)?.let { it.copy(cost = it.cost + 30 * gap(lastAt, p)) }
            }
        }
    }

    /** Where a ball must be, touching [ball], to push it towards [goal]. */
    private fun ghost(ball: Pt, goal: Pt): Pt? {
        val d = gap(ball, goal)
        if (d < 1e-6) return null
        return Pt(ball.x - (goal.x - ball.x) / d * R * 2, ball.y - (goal.y - ball.y) / d * R * 2)
    }

    /** Angle between the way a ball arrives at [ghost] and the way it pushes [ball]. */
    private fun cut(from: Pt, ghost: Pt, ball: Pt): Double {
        val a = gap(from, ghost)
        val b = gap(ghost, ball)
        if (a < 1e-6 || b < 1e-6) return 0.0
        val dot = (ghost.x - from.x) * (ball.x - ghost.x) + (ghost.y - from.y) * (ball.y - ghost.y)
        return Math.toDegrees(acos((dot / (a * b)).coerceIn(-1.0, 1.0)))
    }

    /** Unfolds [p] over the cushions in the order they are hit. */
    private fun image(p: Pt, route: List<Wall>): Pt = route.reversed().fold(p) { q, wall ->
        when (wall) {
            Wall.LEFT -> Pt(2 * R - q.x, q.y)
            Wall.RIGHT -> Pt(2 * (PoolTable.WIDTH - R) - q.x, q.y)
            Wall.TOP -> Pt(q.x, 2 * R - q.y)
            Wall.BOTTOM -> Pt(q.x, 2 * (PoolTable.HEIGHT - R) - q.y)
        }
    }

    private fun gap(a: Pt, b: Pt) = hypot(b.x - a.x, b.y - a.y)
}
