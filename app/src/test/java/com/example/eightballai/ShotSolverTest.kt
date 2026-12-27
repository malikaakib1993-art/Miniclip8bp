package com.example.eightballai

import com.example.eightballai.aiming.ShotSolver
import com.example.eightballai.aiming.TableBounds
import org.junit.Assert.*
import org.junit.Test

class ShotSolverTest {

    @Test
    fun oneRailPathHitsRequestedRailAndEndsAtTarget() {
        val route = ShotSolver.oneRailPath(
            0.5, 0.5, 0.75, 0.5, "right",
            TableBounds(0.0, 1.0, 0.0, 1.0)
        )
        assertNotNull(route)
        assertEquals("right", route!!.rail)
        assertEquals(3, route.points.size)
        assertEquals(1.0, route.points[1].first, 1e-6)
        assertEquals(0.75, route.points.last().first, 1e-6)
        assertEquals(0.5, route.points.last().second, 1e-6)
    }

    @Test
    fun invalidRailNameReturnsNull() {
        assertNull(
            ShotSolver.oneRailPath(
                0.5, 0.5, 0.7, 0.7, "diagonal",
                TableBounds(0.0, 1.0, 0.0, 1.0)
            )
        )
    }

    @Test
    fun powerEstimateStaysWithinGuidanceRange() {
        assertTrue(ShotSolver.estimatePower(0.1, 5.0) in 15..90)
        assertEquals(90, ShotSolver.estimatePower(20.0, 90.0, 3))
    }

    @Test
    fun bestRailPathReturnsValidSingleCushionRoute() {
        val route = ShotSolver.bestOneRailPath(
            0.25, 0.3, 0.75, 0.7,
            TableBounds(0.0, 1.0, 0.0, 1.0)
        )
        assertNotNull(route)
        assertEquals(3, route!!.points.size)
        assertTrue(route.length > 0.0)
    }
    @Test
    fun multiRailSolverFindsRouteAfterCushion() {
        val route = ShotSolver.multiRailPath(
            0.5, 0.5, 0.5, 0.5,
            TableBounds(0.0, 1.0, 0.0, 1.0),
            maxRails = 3,
            tolerance = 0.025,
            angleStepDegrees = 1.0
        )
        assertNotNull(route)
        assertTrue(route!!.points.size >= 3)
        assertTrue(route.confidence in 0f..1f)
    }

    @Test
    fun combinationPathBuildsTwoObjectCollisionGuide() {
        val chain = ShotSolver.combinationPath(
            0.3, 0.5, 0.6, 0.5, 0.8, 0.3, 0.014
        )
        assertNotNull(chain)
        assertEquals(3, chain!!.path.size)
        assertTrue(chain.confidence in 0f..1f)
    }


    @Test
    fun higherPowerProducesLongerCueBallTravelEstimate() {
        val balls = listOf(
            com.example.eightballai.aiming.Ball(0.2f, 0.5f, "cue"),
            com.example.eightballai.aiming.Ball(0.8f, 0.8f, "solid")
        )
        val low = ShotSolver.predictRestingPositions(
            balls, 0, 1.0, 0.5,
            TableBounds(0.0, 1.0, 0.0, 1.0),
            powerPercent = 20
        ).first { it.kind == "cue" }
        val high = ShotSolver.predictRestingPositions(
            balls, 0, 1.0, 0.5,
            TableBounds(0.0, 1.0, 0.0, 1.0),
            powerPercent = 90
        ).first { it.kind == "cue" }
        val lowTravel = kotlin.math.hypot(low.x - 0.2, low.y - 0.5)
        val highTravel = kotlin.math.hypot(high.x - 0.2, high.y - 0.5)
        assertTrue("Higher power should produce a longer estimated travel path", highTravel > lowTravel)
    }

    @Test
    fun spinSuggestionRemainsBounded() {
        val spin = ShotSolver.suggestSpin(45.0, 0.5)
        assertTrue(spin.first in -0.35f..0.35f)
        assertTrue(spin.second in 0f..0.4f)
    }

}
