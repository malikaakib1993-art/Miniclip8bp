package com.example.eightballai.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpinTest {

    private val straight = listOf(PoolBall(CUE_ID, 0.6, 0.4), PoolBall(1, 0.9, 0.4))

    private fun run(balls: List<PoolBall>, angle: Double, power: Double, spin: Spin) =
        Simulation(balls, angle, power, spin).apply { runToEnd() }

    @Test
    fun followGoesForwardAndDrawComesBack() {
        val contactX = 0.9 - PoolTable.BALL_RADIUS * 2
        val stun = run(straight, 0.0, 0.3, Spin.NONE).position(CUE_ID)!!.x
        val follow = run(straight, 0.0, 0.3, Spin(top = 1.0)).position(CUE_ID)!!.x
        val draw = run(straight, 0.0, 0.3, Spin(top = -1.0)).position(CUE_ID)!!.x
        assertTrue("follow $follow, stun $stun", follow > stun + 0.05)
        assertTrue("draw $draw", draw < contactX - 0.05)
    }

    @Test
    fun rightSpinReboundsToTheShootersRight() {
        val cue = listOf(PoolBall(CUE_ID, 1.5, 0.5))
        // Facing right with y pointing down, the shooter's right is +y. Facing up it is +x.
        assertTrue(run(cue, 0.0, 0.2, Spin(side = 1.0)).position(CUE_ID)!!.y > 0.55)
        assertTrue(run(cue, 0.0, 0.2, Spin(side = -1.0)).position(CUE_ID)!!.y < 0.45)
        assertTrue(run(cue, 270.0, 0.25, Spin(side = 1.0)).position(CUE_ID)!!.x > 1.55)
    }

    @Test
    fun previewMatchesASpinShotAndEverythingStops() {
        val spin = Spin(0.6, -0.7)
        val sim = run(PoolTable.rack(), 2.0, 1.0, spin)
        assertFalse(sim.isMoving)
        assertEquals(predict(PoolTable.rack(), 2.0, 1.0, spin).potted, sim.potted)
        for (b in sim.balls()) assertTrue(b.x in 0.0..PoolTable.WIDTH && b.y in 0.0..PoolTable.HEIGHT)
    }

    @Test
    fun spinStaysInsideTheBall() {
        val s = Spin(3.0, 4.0).limited()
        assertEquals(0.6, s.side, 1e-9)
        assertEquals(0.8, s.top, 1e-9)
    }
}
