package com.example.eightballai.practice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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

    var mode by mutableStateOf(Mode.AIM)
    var difficulty by mutableStateOf(Difficulty.MEDIUM)
    var showPaths by mutableStateOf(true)

    private var shot: Simulation? = null
    private var calculation: Job? = null
    var calculating by mutableStateOf(false)
        private set

    private fun cancelCalculation() {
        calculation?.cancel()
        calculation = null
        calculating = false
    }

    private fun <T> calculate(work: () -> T, apply: (T) -> Unit) {
        cancelCalculation()
        calculating = true
        message = "Calculating shot..."
        calculation = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.Default) { work() }
                if (isActive && !moving) apply(result)
            } finally {
                if (isActive) {
                    calculating = false
                    calculation = null
                }
            }
        }
    }

    enum class Mode(val label: String) { AIM("Aim Guide"), BOT("Practice Bot"), PRESETS("Shot Types") }

    fun aim(degrees: Double) = whenStill {
        angle = normalise(degrees)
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
        message = "New rack. Good luck!"
    }

    fun usePreset(preset: ShotPreset) {
        if (moving) return
        calculate({ preset.solve() }) { solved ->
            if (solved == null) {
                message = "No valid shot found for this preset."
            } else {
                applyLayout(preset.balls, solved, preset.power)
                message = "${preset.label} is set up. Press Shoot."
            }
        }
    }

    fun letBotAim() {
        if (moving) return
        val layout = balls.toList()
        val level = difficulty
        calculate({ PracticeBot.chooseShot(layout, level) }) { planned ->
            if (planned == null) {
                message = "No balls left. Reset the table."
            } else {
                angle = planned.angle
                power = planned.power
                refresh()
                message = if (planned.target == null) "Bot: no clear pot, so hit the nearest ball hard."
                else "Bot: go for ball ${planned.target}. Press Shoot."
            }
        }
    }

    fun applyLayout(layout: List<PoolBall>, newAngle: Double, newPower: Double) {
        cancelCalculation()
        shot = null
        moving = false
        balls = layout
        angle = normalise(newAngle)
        power = newPower.coerceIn(MIN_POWER, 1.0)
        refresh()
    }

    fun shoot() = whenStill {
        shot = Simulation(balls, angle, power)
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
        if (scratched) balls = listOf(freeCueSpot(balls)) + balls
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

    private fun freeCueSpot(others: List<PoolBall>): PoolBall {
        val spot = PoolTable.cueSpot
        val offsets = generateSequence(0) { it + 1 }.take(20).flatMap { sequenceOf(it * 0.02, -it * 0.02) }
        for (dx in offsets) for (dy in offsets) {
            if (PoolTable.isFree(spot.x + dx, spot.y + dy, others)) {
                return PoolBall(CUE_ID, spot.x + dx, spot.y + dy)
            }
        }
        return PoolBall(CUE_ID, spot.x, spot.y)
    }

    private fun refresh() {
        prediction = predict(balls, angle, power)
    }

    private inline fun whenStill(block: () -> Unit) {
        if (!moving) {
            cancelCalculation()
            block()
        }
    }

    companion object {
        const val MIN_POWER = 0.05
    }
}
