package com.example.eightballai.practice

import kotlin.math.hypot
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhysicsTest {

    private fun run(balls: List<PoolBall>, angle: Double, power: Double) =
        Simulation(balls, angle, power).apply { runToEnd() }

    @Test
    fun rackHasSixteenSeparateBalls() {
        val rack = PoolTable.rack()
        assertEquals((0..15).toList(), rack.map { it.id }.sorted())
        for (b in rack) assertTrue(PoolTable.isFree(b.x, b.y, rack - b))
    }

    @Test
    fun ballIsPottedAndLeavesTheTable() {
        val sim = run(listOf(PoolBall(CUE_ID, 1.1, 0.1), PoolBall(1, 1.5, 0.5)), 45.0, 0.4)
        assertEquals(listOf(1), sim.potted)
        assertEquals(listOf(CUE_ID), sim.balls().map { it.id })
    }

    @Test
    fun objectBallsCollideWithEachOther() {
        val balls = listOf(PoolBall(CUE_ID, 0.3, 0.4), PoolBall(1, 0.6, 0.4), PoolBall(2, 0.9, 0.4))
        val sim = run(balls, 0.0, 0.3)
        assertEquals(1, sim.firstHit)
        assertTrue(sim.position(2)!!.x > 0.95)
    }

    @Test
    fun breakSpreadsTheWholeRack() {
        val rack = PoolTable.rack()
        val sim = run(rack, 0.0, 1.0)
        val moved = rack.filter { it.id != CUE_ID }.count { b ->
            val p = sim.position(b.id)!!
            hypot(p.x - b.x, p.y - b.y) > 0.02
        }
        assertTrue("only $moved balls moved", moved >= 13)
        assertFalse(sim.isMoving)
    }

    @Test
    fun lowPowerStillReachesTheRack() {
        assertNotNull(run(PoolTable.rack(), 0.0, 0.25).firstHit)
        assertNull(run(PoolTable.rack(), 0.0, 0.05).firstHit)
    }

    @Test
    fun ballsNeverLeaveTheTable() {
        val random = Random(7)
        repeat(100) {
            val sim = run(PoolTable.rack(), random.nextDouble(0.0, 360.0), random.nextDouble(0.05, 1.0))
            assertFalse(sim.isMoving)
            for (b in sim.balls()) {
                assertTrue(b.x in 0.0..PoolTable.WIDTH && b.y in 0.0..PoolTable.HEIGHT)
            }
        }
    }

    @Test
    fun hitPathFollowsOneBallWithoutJumps() {
        val rack = PoolTable.rack()
        val p = predict(rack, 1.0, 1.0)
        val start = rack.first { it.id == p.hitBall }
        assertEquals(Pt(start.x, start.y), p.hitPath.first())
        for ((a, b) in p.hitPath.zipWithNext()) {
            assertTrue("jump from $a to $b", hypot(a.x - b.x, a.y - b.y) < 0.1)
        }
    }

    @Test
    fun previewMatchesTheRealShot() {
        val rack = PoolTable.rack()
        val sim = Simulation(rack, 3.0, 0.9)
        // Uneven frame times, like a real screen.
        var frame = 0
        while (sim.isMoving && frame < 5000) sim.advance(if (frame++ % 2 == 0) 0.016 else 0.021)
        assertEquals(predict(rack, 3.0, 0.9).potted, sim.potted)
    }

    @Test
    fun hardBotPotsAnOpenBall() {
        val balls = listOf(
            PoolBall(CUE_ID, 0.5, 0.5), PoolBall(3, 1.5, 0.3), PoolBall(5, 1.2, 0.8), PoolBall(EIGHT_ID, 0.9, 0.2),
        )
        val shot = PracticeBot.chooseShot(balls, Difficulty.HARD)!!
        val sim = run(balls, shot.angle, shot.power)
        assertTrue(shot.target in sim.potted)
        assertFalse(CUE_ID in sim.potted)
        assertFalse(EIGHT_ID in sim.potted)
    }

    @Test
    fun botBreaksARackAndStopsOnAnEmptyTable() {
        val shot = PracticeBot.chooseShot(PoolTable.rack(), Difficulty.HARD)!!
        assertNotNull(run(PoolTable.rack(), shot.angle, shot.power).firstHit)
        assertNull(PracticeBot.chooseShot(listOf(PoolBall(CUE_ID, 0.5, 0.5)), Difficulty.HARD))
    }

    @Test
    fun cueBallAlwaysComesBackAfterAScratch() {
        val game = PracticeGame()
        game.applyLayout(listOf(PoolBall(CUE_ID, 0.3, 0.3), PoolBall(1, 0.5, 0.5)), 225.0, 0.4)
        game.shoot()
        var frames = 0
        while (game.moving && frames++ < 5000) game.advance(0.016)
        assertTrue(game.message, game.message.startsWith("Scratch"))
        val cue = game.balls.first { it.id == CUE_ID }
        assertTrue(PoolTable.isFree(cue.x, cue.y, game.balls - cue))
    }

    @Test
    fun scratchingOnTheEightBallIsALossNotAClearedTable() {
        val game = PracticeGame()
        val balls = listOf(PoolBall(CUE_ID, 1.6, 0.6), PoolBall(EIGHT_ID, 1.8, 0.8))
        val angle = (0 until 3600).map { it / 10.0 }.first { run(balls, it, 1.0).potted.containsAll(listOf(CUE_ID, EIGHT_ID)) }
        game.applyLayout(balls, angle, 1.0)
        game.shoot()
        var frames = 0
        while (game.moving && frames++ < 5000) game.advance(0.016)
        assertEquals("Scratch on the 8-ball. In a real game that is a loss.", game.message)
    }

    @Test
    fun savedPositionsAreLegalAndCanBeRetried() {
        val r = PoolTable.BALL_RADIUS
        for (position in SavedPosition.entries) {
            for (b in position.balls) {
                val name = "${position.label} ball ${b.id}"
                assertTrue(name, PoolTable.isFree(b.x, b.y, position.balls - b))
                assertTrue(name, b.x in r..PoolTable.WIDTH - r && b.y in r..PoolTable.HEIGHT - r)
            }
            val game = PracticeGame()
            game.loadSavedPosition(position)
            assertEquals(position.target, game.prediction.hitBall)
            game.shoot()
            var frames = 0
            while (game.moving && frames++ < 5000) game.advance(0.016)
            game.loadSavedPosition(position)
            assertEquals(position.balls, game.balls)
        }
    }
}
