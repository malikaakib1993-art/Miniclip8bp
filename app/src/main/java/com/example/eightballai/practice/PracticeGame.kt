package com.example.eightballai.practice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything on the practice table. A ViewModel, so turning the phone does not reset the game. */
class PracticeGame : ViewModel() {

    var balls by mutableStateOf(PoolTable.rack())
        private set
    var angle by mutableStateOf(0.0)
        private set
    var power by mutableStateOf(0.65)
        private set
    var moving by mutableStateOf(false)
        private set
    var message by mutableStateOf("Set your aim and power, then press Shoot.")
        private set
    var prediction by mutableStateOf(predict(balls, angle, power))
        private set

    var spin by mutableStateOf(Spin.NONE)
        private set
    var mode by mutableStateOf(Mode.AIM)
        private set

    /** The two-player game in progress, or null in the other modes. */
    var match by mutableStateOf<MatchState?>(null)
        private set

    val canMoveCue: Boolean
        get() = !moving && match.let { it == null || (it.ballInHand && it.winner == null) }

    val canShoot: Boolean
        get() = !moving && match?.winner == null

    var difficulty by mutableStateOf(Difficulty.MEDIUM)
    var searching by mutableStateOf(false)
        private set
    var showPaths by mutableStateOf(true)

    private var shot: Simulation? = null
    private var ballsBefore: List<PoolBall> = emptyList()

    enum class Mode(val label: String) { AIM("Aim Guide"), BOT("Practice Bot"), PRESETS("Shot Types"), MATCH("2 Players") }

    fun aim(degrees: Double) = whenStill {
        angle = normalise(degrees)
        refresh()
    }

    fun changeMode(value: Mode) = whenStill {
        if (value == mode) return@whenStill
        val wasMatch = mode == Mode.MATCH
        mode = value
        if (value == Mode.MATCH || wasMatch) reset()
    }

    fun changeSpin(side: Double, top: Double) = whenStill {
        spin = Spin(side, top).limited()
        refresh()
    }

    fun aimAt(x: Double, y: Double) {
        val cue = balls.firstOrNull { it.id == CUE_ID } ?: return
        if (x != cue.x || y != cue.y) aim(degrees(x - cue.x, y - cue.y))
    }

    fun changePower(value: Double) = whenStill {
        power = value.coerceIn(MIN_POWER, 1.0)
        refresh()
    }

    fun moveCue(x: Double, y: Double) = whenStill {
        if (!canMoveCue) return@whenStill
        val r = PoolTable.BALL_RADIUS
        val cx = x.coerceIn(r, PoolTable.WIDTH - r)
        val cy = y.coerceIn(r, PoolTable.HEIGHT - r)
        val others = balls.filter { it.id != CUE_ID }
        if (PoolTable.isFree(cx, cy, others)) {
            balls = listOf(PoolBall(CUE_ID, cx, cy)) + others
            refresh()
        }
    }

    fun reset() {
        applyLayout(PoolTable.rack(), 0.0, power)
        match = if (mode == Mode.MATCH) MatchState() else null
        message = if (match != null) "New game. Player 1 breaks." else "New rack. Good luck!"
    }

    /** Sets up the saved position, aimed at the 5 near the top middle pocket. Use it again to retry a shot. */
    fun loadSavedPosition() {
        if (moving || searching || mode == Mode.MATCH) return
        val cue = SavedPosition.balls.first { it.id == CUE_ID }
        val five = SavedPosition.balls.first { it.id == 5 }
        applyLayout(SavedPosition.balls, degrees(five.x - cue.x, five.y - cue.y), 0.4)
        message = "Saved position is set up."
    }

    /** Sets up a table made for [type], already aimed. */
    suspend fun showExample(type: ShotType) = search(type, type.example)

    /** Looks for a [type] shot with the balls where they are now. */
    suspend fun findShot(type: ShotType) = search(type, null)

    private suspend fun search(type: ShotType, example: List<PoolBall>?) {
        if (moving || searching || mode == Mode.MATCH) return
        val table = example ?: balls
        searching = true
        message = "Looking for a ${type.label.lowercase()}..."
        try {
            val found = withContext(Dispatchers.Default) { ShotFinder.find(table, type) }
            // The table may have been reset or changed while the search ran.
            if (moving || mode == Mode.MATCH || (example == null && balls != table)) {
                message = ""
                return
            }
            if (found == null) {
                message = "No ${type.label.lowercase()} from here. Move the cue ball, or load an example."
            } else {
                applyLayout(table, found.angle, found.power)
                message = "${type.label} is ready. Press Shoot."
            }
        } finally {
            searching = false
        }
    }

    fun letBotAim() = whenStill {
        val planned = PracticeBot.chooseShot(balls, difficulty)
        if (planned == null) {
            message = "No balls left. Reset the table."
        } else {
            angle = planned.angle
            power = planned.power
            spin = Spin.NONE
            refresh()
            message = if (planned.target == null) "Bot: no clear pot, so hit the nearest ball hard."
            else "Bot: go for ball ${planned.target}. Press Shoot."
        }
    }

    fun applyLayout(layout: List<PoolBall>, newAngle: Double, newPower: Double) {
        shot = null
        moving = false
        balls = layout
        angle = normalise(newAngle)
        power = newPower.coerceIn(MIN_POWER, 1.0)
        spin = Spin.NONE
        refresh()
    }

    fun shoot() = whenStill {
        if (!canShoot) return@whenStill
        ballsBefore = balls
        shot = Simulation(balls, angle, power, spin)
        message = ""
        moving = true
    }

    /** Called once per screen frame while [moving]. */
    fun advance(seconds: Double) {
        val current = shot ?: return
        current.advance(seconds)
        balls = current.balls()
        if (!current.isMoving) finish(current)
    }

    private fun finish(done: Simulation) {
        shot = null
        moving = false
        val scratched = CUE_ID in done.potted
        if (scratched) balls = listOf(freeSpot(CUE_ID, PoolTable.cueSpot, balls)) + balls
        spin = Spin.NONE

        val current = match
        if (current != null) {
            val result = EightBallRules.judge(
                current,
                ShotFacts(ballsBefore.map { it.id }, done.firstHit, done.potted.toList(), done.railAfterHit),
            )
            if (result.respotEight) balls = balls + freeSpot(EIGHT_ID, PoolTable.rackSpot, balls)
            match = result.state
            message = result.message
            refresh()
            return
        }

        val pottedBalls = done.potted.filter { it != CUE_ID }
        val left = balls.count { it.id != CUE_ID }
        message = when {
            scratched && EIGHT_ID in pottedBalls -> "Scratch on the 8-ball. In a real game that is a loss."
            scratched -> "Scratch! The cue ball is back on the table."
            left == 0 -> "Table cleared! Reset for a new rack."
            EIGHT_ID in pottedBalls -> "8-ball potted with $left still on the table. In a real game that is a loss."
            pottedBalls.isNotEmpty() -> "Potted: ${pottedBalls.joinToString()}"
            done.firstHit == null -> "Missed. The cue ball touched nothing."
            else -> "Nothing potted. Try again."
        }
        refresh()
    }

    private fun freeSpot(id: Int, spot: Pt, others: List<PoolBall>): PoolBall {
        val offsets = generateSequence(0) { it + 1 }.take(20).flatMap { sequenceOf(it * 0.02, -it * 0.02) }
        for (dx in offsets) for (dy in offsets) {
            if (PoolTable.isFree(spot.x + dx, spot.y + dy, others)) {
                return PoolBall(id, spot.x + dx, spot.y + dy)
            }
        }
        return PoolBall(id, spot.x, spot.y)
    }

    private fun refresh() {
        prediction = predict(balls, angle, power, spin)
    }

    private inline fun whenStill(block: () -> Unit) {
        if (!moving) block()
    }

    companion object {
        const val MIN_POWER = 0.05
    }
}
