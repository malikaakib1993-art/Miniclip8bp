package com.example.eightballai.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EightBallRulesTest {

    private val all = (0..15).toList()
    private val open = MatchState(isBreak = false)
    private val solids = open.copy(firstGroup = Group.SOLIDS)

    private fun judge(s: MatchState, hit: Int?, potted: List<Int> = emptyList(), before: List<Int> = all, rail: Boolean = true) =
        EightBallRules.judge(s, ShotFacts(before, hit, potted, rail))

    @Test
    fun breakPotKeepsTheTableOpenAndTheTurn() {
        val v = judge(MatchState(), 1, listOf(3, 9))
        assertEquals(1, v.state.player)
        assertNull(v.state.firstGroup)
    }

    @Test
    fun eightOnTheBreakIsRespotted() {
        val v = judge(MatchState(), 1, listOf(8))
        assertTrue(v.respotEight)
        assertNull(v.state.winner)
    }

    @Test
    fun firstLegalPotChoosesGroups() {
        val v = judge(open.copy(player = 2), 10, listOf(10))
        assertEquals(Group.STRIPES, v.state.groupOf(2))
        assertEquals(Group.SOLIDS, v.state.groupOf(1))
        assertEquals(2, v.state.player)
    }

    @Test
    fun missPassesTheTurnWithoutBallInHand() {
        val v = judge(solids, 1)
        assertEquals(2, v.state.player)
        assertEquals(false, v.state.ballInHand)
    }

    @Test
    fun foulsGiveBallInHand() {
        val fouls = listOf(
            judge(solids, null), judge(solids, 9), judge(solids, 8), judge(open, 8),
            judge(solids, 1, listOf(1, CUE_ID)), judge(solids, 1, rail = false),
        )
        for (v in fouls) {
            assertEquals(v.message, 2, v.state.player)
            assertTrue(v.message, v.state.ballInHand)
        }
    }

    @Test
    fun pottingOnlyTheOtherGroupEndsTheTurn() {
        assertEquals(2, judge(solids, 1, listOf(9)).state.player)
    }

    @Test
    fun eightBallDecidesTheGame() {
        val cleared = listOf(0, 8, 9)
        assertEquals(1, judge(solids, 8, listOf(8), cleared).state.winner)
        assertEquals(2, judge(solids, 8, listOf(8, CUE_ID), cleared).state.winner)
        assertEquals(2, judge(solids, 1, listOf(8)).state.winner)
        assertEquals(2, judge(solids, 1, listOf(1, 8), listOf(0, 1, 8, 9)).state.winner)
    }

    @Test
    fun matchLocksTheCueBallUntilAFoul() {
        val game = PracticeGame()
        game.changeMode(PracticeGame.Mode.MATCH)
        assertNotNull(game.match)
        val start = game.balls.first { it.id == CUE_ID }
        game.moveCue(0.3, 0.3)
        assertEquals(start, game.balls.first { it.id == CUE_ID })

        game.aim(180.0)
        game.changePower(0.05)
        game.shoot()
        var frames = 0
        while (game.moving && frames++ < 5000) game.advance(0.016)
        assertEquals(game.message, 2, game.match!!.player)
        game.moveCue(0.3, 0.3)
        assertEquals(PoolBall(CUE_ID, 0.3, 0.3), game.balls.first { it.id == CUE_ID })

        game.changeMode(PracticeGame.Mode.AIM)
        assertNull(game.match)
    }
}
