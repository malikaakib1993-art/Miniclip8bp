package com.example.eightballai.practice

enum class Group(val label: String) {
    SOLIDS("solids"), STRIPES("stripes");

    val other: Group get() = if (this == SOLIDS) STRIPES else SOLIDS
}

fun groupOfBall(id: Int): Group? = when (id) {
    in 1..7 -> Group.SOLIDS
    in 9..15 -> Group.STRIPES
    else -> null
}

data class MatchState(
    val player: Int = 1,
    /** Player 1's group; null while the table is open. */
    val firstGroup: Group? = null,
    val isBreak: Boolean = true,
    val ballInHand: Boolean = false,
    val winner: Int? = null,
) {
    fun groupOf(who: Int): Group? = if (who == 1) firstGroup else firstGroup?.other
}

/** What happened in one shot. [before] holds the ids on the table when it started. */
data class ShotFacts(
    val before: List<Int>,
    val firstHit: Int?,
    val potted: List<Int>,
    val railAfterHit: Boolean,
)

data class Verdict(val state: MatchState, val message: String, val respotEight: Boolean = false)

/** Simplified 8-ball: pockets are not called, and a foul gives the other player ball in hand. */
object EightBallRules {

    fun judge(state: MatchState, shot: ShotFacts): Verdict {
        val me = state.player
        val other = 3 - me
        val mine = state.groupOf(me)
        val onEight = mine != null && shot.before.none { groupOfBall(it) == mine }
        val foul = foulReason(state, shot, mine, onEight)
        val eightPotted = EIGHT_ID in shot.potted

        if (eightPotted && !state.isBreak) {
            val won = onEight && foul == null
            val winner = if (won) me else other
            val why = when {
                won -> "Player $me potted the 8-ball."
                foul != null -> "Player $me potted the 8-ball on a foul: $foul."
                else -> "Player $me potted the 8-ball too early."
            }
            return Verdict(state.copy(winner = winner, ballInHand = false), "$why Player $winner wins!")
        }

        // On the break a potted 8-ball goes back on the table and does not decide the game.
        val note = if (eightPotted) " The 8-ball is back on the table." else ""
        if (foul != null) {
            val next = state.copy(player = other, isBreak = false, ballInHand = true)
            return Verdict(next, "Foul: $foul. Player $other has ball in hand.$note", eightPotted)
        }

        val objects = shot.potted.filter { groupOfBall(it) != null }
        var firstGroup = state.firstGroup
        var claimed = ""
        if (firstGroup == null && !state.isBreak && objects.isNotEmpty()) {
            val group = groupOfBall(objects.first())!!
            firstGroup = if (me == 1) group else group.other
            claimed = " Player $me has ${group.label}."
        }
        val after = state.copy(firstGroup = firstGroup, isBreak = false, ballInHand = false)
        val myGroup = after.groupOf(me)
        val goesAgain = eightPotted || objects.any { myGroup == null || groupOfBall(it) == myGroup }
        val next = after.copy(player = if (goesAgain) me else other)
        val pottedText = if (objects.isEmpty()) "Nothing potted." else "Potted: ${objects.joinToString()}."
        val turn = if (goesAgain) "Player $me shoots again." else "Player $other's turn."
        return Verdict(next, "$pottedText$claimed $turn$note", eightPotted)
    }

    private fun foulReason(state: MatchState, shot: ShotFacts, mine: Group?, onEight: Boolean): String? {
        val hit = shot.firstHit
        return when {
            CUE_ID in shot.potted -> "the cue ball was potted"
            hit == null -> "no ball was hit"
            state.isBreak -> null
            onEight && hit != EIGHT_ID -> "the 8-ball had to be hit first"
            !onEight && hit == EIGHT_ID -> "the 8-ball was hit first"
            !onEight && mine != null && groupOfBall(hit) != mine -> "a ball from the other group was hit first"
            shot.potted.isEmpty() && !shot.railAfterHit -> "no ball reached a cushion"
            else -> null
        }
    }
}
