package com.example.eightballai.practice

import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Table units: 1.0 is the table's short side, so the playing area is 2.0 x 1.0. y points down. */
data class Pt(val x: Double, val y: Double)

data class PoolBall(val id: Int, val x: Double, val y: Double)

const val CUE_ID = 0
const val EIGHT_ID = 8

object PoolTable {
    const val WIDTH = 2.0
    const val HEIGHT = 1.0
    const val BALL_RADIUS = 0.028
    const val CORNER_POCKET_RADIUS = 0.08
    const val SIDE_POCKET_RADIUS = 0.065

    val pockets = listOf(
        Pt(0.0, 0.0), Pt(1.0, 0.0), Pt(2.0, 0.0),
        Pt(0.0, 1.0), Pt(1.0, 1.0), Pt(2.0, 1.0),
    )

    val cueSpot = Pt(0.5, 0.5)
    val rackSpot = Pt(1.5, 0.5)

    fun pocketRadius(p: Pt) = if (p.x == 1.0) SIDE_POCKET_RADIUS else CORNER_POCKET_RADIUS

    fun nearestPocket(p: Pt): Pt = pockets.minByOrNull { hypot(p.x - it.x, p.y - it.y) }!!

    fun inPocket(x: Double, y: Double) = pockets.any { hypot(x - it.x, y - it.y) < pocketRadius(it) }

    fun rack(): List<PoolBall> {
        val order = listOf(1, 9, 2, 10, 8, 3, 4, 11, 5, 12, 13, 6, 14, 7, 15)
        val gap = BALL_RADIUS * 2 + 0.0005
        val balls = mutableListOf(PoolBall(CUE_ID, cueSpot.x, cueSpot.y))
        var next = 0
        for (row in 0..4) {
            for (i in 0..row) {
                balls += PoolBall(order[next++], 1.5 + row * gap * 0.8661, 0.5 + (i - row / 2.0) * gap)
            }
        }
        return balls
    }

    /** True if a ball centred here would be on the cloth and not touching any ball in [others]. */
    fun isFree(x: Double, y: Double, others: List<PoolBall>): Boolean =
        !inPocket(x, y) && others.none { hypot(x - it.x, y - it.y) < BALL_RADIUS * 2 }
}

/**
 * Where the cue tip strikes the cue ball, each from -1 to 1.
 * [side]: left to right as the shooter sees it. [top]: draw (-1) to follow (+1).
 */
data class Spin(val side: Double = 0.0, val top: Double = 0.0) {
    /** The tip cannot strike outside the ball, so keep the point inside a circle. */
    fun limited(): Spin {
        val d = hypot(side, top)
        return if (d <= 1.0) this else Spin(side / d, top / d)
    }

    companion object {
        val NONE = Spin()
    }
}

/** One shot, advanced in fixed steps so the preview and the real shot give the same result. */
class Simulation(balls: List<PoolBall>, angleDegrees: Double, power: Double, spin: Spin = Spin.NONE) {

    private val n = balls.size
    private val ids = IntArray(n) { balls[it].id }
    private val x = DoubleArray(n) { balls[it].x }
    private val y = DoubleArray(n) { balls[it].y }
    private val vx = DoubleArray(n)
    private val vy = DoubleArray(n)
    private val inPlay = BooleanArray(n) { true }
    private val rails = IntArray(n)
    private var leftover = 0.0

    private val cueIndex = ids.indexOf(CUE_ID)
    private var sideSpin = spin.limited().side
    private val topSpin = spin.limited().top

    /** Speed that follow or draw still has to give the cue ball after it hits a ball. */
    private var pendingX = 0.0
    private var pendingY = 0.0

    val potted = mutableListOf<Int>()
    var firstHit: Int? = null
        private set

    /** True once any ball touches a cushion after the cue ball's first hit. */
    var railAfterHit = false
        private set

    /** Cushions the cue ball touched before it hit a ball: 1 or more makes it a kick shot. */
    var cueRailsBeforeHit = 0
        private set

    init {
        val cue = cueIndex
        if (cue >= 0) {
            val speed = MAX_SPEED * power.coerceIn(0.0, 1.0)
            val a = Math.toRadians(angleDegrees)
            vx[cue] = cos(a) * speed
            vy[cue] = sin(a) * speed
        }
    }

    val isMoving: Boolean
        get() = (0 until n).any { inPlay[it] && isRolling(it) }

    fun balls(): List<PoolBall> = (0 until n).filter { inPlay[it] }.map { PoolBall(ids[it], x[it], y[it]) }

    fun position(id: Int): Pt? {
        val i = ids.indexOf(id)
        return if (i >= 0) Pt(x[i], y[i]) else null
    }

    fun railHits(id: Int): Int = ids.indexOf(id).let { if (it >= 0) rails[it] else 0 }

    fun advance(seconds: Double) {
        leftover += seconds
        while (leftover >= STEP) {
            step()
            leftover -= STEP
        }
    }

    fun runToEnd() {
        var steps = 0
        while (isMoving && steps++ < MAX_STEPS) step()
    }

    fun step() {
        for (i in 0 until n) if (inPlay[i] && isRolling(i)) moveBall(i)
        for (i in 0 until n) for (j in i + 1 until n) {
            if (inPlay[i] && inPlay[j] && (isRolling(i) || isRolling(j))) collide(i, j)
        }
    }

    private fun isRolling(i: Int) =
        vx[i] != 0.0 || vy[i] != 0.0 || (i == cueIndex && (pendingX != 0.0 || pendingY != 0.0))

    private fun applyTopSpin() {
        val left = hypot(pendingX, pendingY)
        if (left == 0.0) return
        val part = (SPIN_ACCELERATION * STEP / left).coerceAtMost(1.0)
        vx[cueIndex] += pendingX * part
        vy[cueIndex] += pendingY * part
        if (part == 1.0) {
            pendingX = 0.0
            pendingY = 0.0
        } else {
            pendingX -= pendingX * part
            pendingY -= pendingY * part
        }
    }

    private fun countRail(i: Int) {
        rails[i]++
        if (firstHit != null) railAfterHit = true else if (i == cueIndex) cueRailsBeforeHit++
        if (i == cueIndex) sideSpin *= SIDE_SPIN_KEPT
    }

    private fun moveBall(i: Int) {
        if (i == cueIndex) applyTopSpin()
        x[i] += vx[i] * STEP
        y[i] += vy[i] * STEP

        if (PoolTable.inPocket(x[i], y[i])) {
            inPlay[i] = false
            vx[i] = 0.0
            vy[i] = 0.0
            if (i == cueIndex) {
                pendingX = 0.0
                pendingY = 0.0
            }
            potted += ids[i]
            return
        }

        val r = PoolTable.BALL_RADIUS
        if ((x[i] < r && vx[i] < 0) || (x[i] > PoolTable.WIDTH - r && vx[i] > 0)) {
            if (i == cueIndex) vy[i] += vx[i] * sideSpin * SIDE_SPIN_KICK
            vx[i] = -vx[i] * CUSHION
            vy[i] *= CUSHION
            countRail(i)
        }
        if ((y[i] < r && vy[i] < 0) || (y[i] > PoolTable.HEIGHT - r && vy[i] > 0)) {
            if (i == cueIndex) vx[i] -= vy[i] * sideSpin * SIDE_SPIN_KICK
            vy[i] = -vy[i] * CUSHION
            vx[i] *= CUSHION
            countRail(i)
        }
        x[i] = x[i].coerceIn(r, PoolTable.WIDTH - r)
        y[i] = y[i].coerceIn(r, PoolTable.HEIGHT - r)

        val speed = hypot(vx[i], vy[i])
        val slowed = speed - FRICTION * STEP
        if (slowed <= 0) {
            vx[i] = 0.0
            vy[i] = 0.0
        } else {
            vx[i] *= slowed / speed
            vy[i] *= slowed / speed
        }
    }

    private fun collide(i: Int, j: Int) {
        val dx = x[j] - x[i]
        val dy = y[j] - y[i]
        val dist = hypot(dx, dy)
        val touching = PoolTable.BALL_RADIUS * 2
        if (dist >= touching || dist < 1e-9) return

        // A fast ball is already inside the other one when the step ends. Go back to the moment
        // they touched, because that decides which way the hit ball leaves.
        val rvx = vx[j] - vx[i]
        val rvy = vy[j] - vy[i]
        val a = rvx * rvx + rvy * rvy
        val b = dx * rvx + dy * rvy
        var back = 0.0
        if (a > 1e-12 && b < 0) {
            val root = b * b - a * (dist * dist - touching * touching)
            back = ((b + sqrt(root)) / a).coerceIn(0.0, STEP)
        }
        x[i] -= vx[i] * back
        y[i] -= vy[i] * back
        x[j] -= vx[j] * back
        y[j] -= vy[j] * back

        val tx = x[j] - x[i]
        val ty = y[j] - y[i]
        val apart = hypot(tx, ty)
        val nx = tx / apart
        val ny = ty / apart
        val push = ((touching - apart) / 2).coerceAtLeast(0.0)
        x[i] -= nx * push
        y[i] -= ny * push
        x[j] += nx * push
        y[j] += ny * push

        val closing = -(rvx * nx + rvy * ny)
        if (closing <= 0) return
        if (firstHit == null && (i == cueIndex || j == cueIndex)) {
            // Follow or draw acts along the line the cue ball was travelling on.
            pendingX = vx[cueIndex] * topSpin * TOP_SPIN_KICK
            pendingY = vy[cueIndex] * topSpin * TOP_SPIN_KICK
        }
        val impulse = closing * (1 + BALL_BOUNCE) / 2
        vx[i] -= impulse * nx
        vy[i] -= impulse * ny
        vx[j] += impulse * nx
        vy[j] += impulse * ny

        // Use up the time taken back above, now with the new speeds.
        x[i] += vx[i] * back
        y[i] += vy[i] * back
        x[j] += vx[j] * back
        y[j] += vy[j] * back

        if (firstHit == null) {
            if (ids[i] == CUE_ID) firstHit = ids[j] else if (ids[j] == CUE_ID) firstHit = ids[i]
        }
    }

    companion object {
        const val STEP = 1.0 / 240
        const val MAX_STEPS = 240 * 20
        private const val MAX_SPEED = 5.0
        private const val FRICTION = 0.5
        private const val CUSHION = 0.8
        private const val BALL_BOUNCE = 0.95
        private const val TOP_SPIN_KICK = 0.45
        private const val SIDE_SPIN_KICK = 0.45
        private const val SIDE_SPIN_KEPT = 0.5
        private const val SPIN_ACCELERATION = 4.0
    }
}

/**
 * The lines to draw for a shot. [hitPath] follows [hitBall], the first ball the cue ball touches,
 * and [otherPaths] follows every other ball that drops. A path that ends in a pocket reaches it.
 * [extension] shows where the hit ball was heading if the shot is too soft to get it to a pocket.
 */
data class Prediction(
    val cuePath: List<Pt>,
    val hitBall: Int?,
    val hitPath: List<Pt>,
    val potted: List<Int>,
    val otherPaths: Map<Int, List<Pt>> = emptyMap(),
    val extension: List<Pt> = emptyList(),
)

fun predict(balls: List<PoolBall>, angle: Double, power: Double, spin: Spin = Spin.NONE): Prediction {
    val sim = Simulation(balls, angle, power, spin)
    val paths = balls.associate { it.id to mutableListOf(Pt(it.x, it.y)) }
    val rails = balls.associate { it.id to 0 }.toMutableMap()
    val done = mutableSetOf<Int>()
    var steps = 0
    while (sim.isMoving && steps < Simulation.MAX_STEPS) {
        val hitBefore = sim.firstHit
        sim.step()
        steps++
        val justHit = hitBefore == null && sim.firstHit != null
        for ((id, path) in paths) {
            if (id in done) continue
            val at = sim.position(id)!!
            val inPocket = id in sim.potted
            val bounced = sim.railHits(id) != rails[id]
            if ((inPocket || bounced || justHit || steps % 4 == 0) && at != path.last()) path += at
            rails[id] = sim.railHits(id)
            if (inPocket) {
                path += PoolTable.nearestPocket(at)
                done += id
            }
        }
    }
    for ((id, path) in paths) if (id !in done) sim.position(id)?.let { if (it != path.last()) path += it }

    val hit = sim.firstHit
    val hitPath = hit?.let { paths.getValue(it).toList() } ?: emptyList()
    return Prediction(
        cuePath = paths[CUE_ID]?.toList() ?: emptyList(),
        hitBall = hit,
        hitPath = hitPath,
        potted = sim.potted.toList(),
        otherPaths = paths.filterKeys { it != CUE_ID && it != hit && it in sim.potted },
        extension = if (hit == null || hit in sim.potted) emptyList() else extendToPocket(hitPath),
    )
}

/** Carries a path on in its last direction, over at most two cushions, if that ends in a pocket. */
fun extendToPocket(path: List<Pt>): List<Pt> {
    if (path.size < 2) return emptyList()
    val from = path.last()
    val before = path.last { hypot(it.x - from.x, it.y - from.y) > 1e-6 || it === path.first() }
    val length = hypot(from.x - before.x, from.y - before.y)
    if (length < 1e-6) return emptyList()
    val step = 0.005
    var dx = (from.x - before.x) / length * step
    var dy = (from.y - before.y) / length * step
    var x = from.x
    var y = from.y
    var bounces = 0
    val r = PoolTable.BALL_RADIUS
    val out = mutableListOf(from)
    repeat(1600) {
        x += dx
        y += dy
        if (PoolTable.inPocket(x, y)) return out + PoolTable.nearestPocket(Pt(x, y))
        val hitX = (x < r && dx < 0) || (x > PoolTable.WIDTH - r && dx > 0)
        val hitY = (y < r && dy < 0) || (y > PoolTable.HEIGHT - r && dy > 0)
        if (hitX) dx = -dx
        if (hitY) dy = -dy
        if (hitX || hitY) {
            if (++bounces > 2) return emptyList()
            out += Pt(x, y)
        }
    }
    return emptyList()
}

data class PlannedShot(val angle: Double, val power: Double, val target: Int?)

enum class Difficulty(val label: String, val aimErrorDegrees: Double) {
    EASY("Easy", 3.0),
    MEDIUM("Medium", 1.0),
    HARD("Hard", 0.0),
}

object PracticeBot {

    /** Finds a shot that really pots a ball, then adds an aiming error that depends on [difficulty]. */
    fun chooseShot(balls: List<PoolBall>, difficulty: Difficulty, random: Random = Random.Default): PlannedShot? {
        val best = bestShot(balls) ?: return null
        val e = difficulty.aimErrorDegrees
        val error = if (e == 0.0) 0.0 else random.nextDouble(-e, e)
        return best.copy(angle = normalise(best.angle + error))
    }

    private fun bestShot(balls: List<PoolBall>): PlannedShot? {
        val cue = balls.firstOrNull { it.id == CUE_ID } ?: return null
        val objects = balls.filter { it.id != CUE_ID }
        val targets = objects.filter { it.id != EIGHT_ID }.ifEmpty { objects }
        if (targets.isEmpty()) return null

        val candidates = mutableListOf<Pair<Double, PlannedShot>>()
        for (t in targets) for (p in PoolTable.pockets) {
            val toPocket = hypot(p.x - t.x, p.y - t.y)
            val ux = (p.x - t.x) / toPocket
            val uy = (p.y - t.y) / toPocket
            val ghost = Pt(t.x - ux * PoolTable.BALL_RADIUS * 2, t.y - uy * PoolTable.BALL_RADIUS * 2)
            val toGhost = hypot(ghost.x - cue.x, ghost.y - cue.y)
            if (toGhost < 1e-6) continue
            val cosCut = ((ghost.x - cue.x) * ux + (ghost.y - cue.y) * uy) / toGhost
            val cut = Math.toDegrees(acos(cosCut.coerceIn(-1.0, 1.0)))
            if (cut > 70) continue
            val others = objects.filter { it.id != t.id }
            if (blocked(Pt(cue.x, cue.y), ghost, others) || blocked(Pt(t.x, t.y), p, others)) continue
            val angle = degrees(ghost.x - cue.x, ghost.y - cue.y)
            candidates += (cut + 30 * (toPocket + toGhost)) to PlannedShot(angle, 0.0, t.id)
        }
        for ((_, shot) in candidates.sortedBy { it.first }.take(12)) {
            for (power in listOf(0.35, 0.5, 0.65)) {
                val sim = Simulation(balls, shot.angle, power).apply { runToEnd() }
                val spoiled = CUE_ID in sim.potted || (shot.target != EIGHT_ID && EIGHT_ID in sim.potted)
                if (shot.target in sim.potted && !spoiled) return shot.copy(power = power)
            }
        }

        // Nothing can be potted, for example at the break: hit the nearest legal ball hard.
        val nearest = targets.minByOrNull { hypot(it.x - cue.x, it.y - cue.y) }!!
        return PlannedShot(degrees(nearest.x - cue.x, nearest.y - cue.y), 1.0, null)
    }

    private fun blocked(from: Pt, to: Pt, others: List<PoolBall>): Boolean {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val len2 = dx * dx + dy * dy
        return others.any {
            val t = (((it.x - from.x) * dx + (it.y - from.y) * dy) / len2).coerceIn(0.0, 1.0)
            hypot(it.x - from.x - t * dx, it.y - from.y - t * dy) < PoolTable.BALL_RADIUS * 2
        }
    }
}

fun degrees(dx: Double, dy: Double): Double = normalise(Math.toDegrees(atan2(dy, dx)))

fun normalise(angle: Double): Double = ((angle % 360) + 360) % 360
