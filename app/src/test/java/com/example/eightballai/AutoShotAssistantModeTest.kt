package com.example.eightballai

import com.example.eightballai.aiming.AutoShotAssistant
import com.example.eightballai.aiming.Ball
import org.junit.Assert.*
import org.junit.Test

class AutoShotAssistantModeTest {

    private val sampleBalls = listOf(
        Ball(0.50f, 0.50f, "cue"),
        Ball(0.65f, 0.50f, "solid"),
        Ball(0.72f, 0.38f, "solid")
    )

    @Test
    fun manualAimRaySelectsFirstIntersectedObjectBall() {
        val cue = Ball(0.20f, 0.50f, "cue")
        val first = Ball(0.42f, 0.50f, "solid", 0.009f, 0.95f)
        val second = Ball(0.66f, 0.50f, "stripe", 0.009f, 0.95f)

        val selected = AutoShotAssistant.findTargetAlongAimLine(
            listOf(cue, first, second),
            startX = 0.20f,
            startY = 0.50f,
            endX = 0.82f,
            endY = 0.50f,
            frameWidth = 1000,
            frameHeight = 500
        )

        assertEquals(first, selected)
    }

    @Test
    fun manualAimRayDoesNotSelectBallOutsideCollisionCorridor() {
        val cue = Ball(0.20f, 0.50f, "cue")
        val offRay = Ball(0.48f, 0.58f, "solid", 0.009f, 0.95f)

        val selected = AutoShotAssistant.findTargetAlongAimLine(
            listOf(cue, offRay),
            startX = 0.20f,
            startY = 0.50f,
            endX = 0.82f,
            endY = 0.50f,
            frameWidth = 1000,
            frameHeight = 500
        )

        assertNull(selected)
    }

    @Test
    fun bankModeSearchesForOneCushionObjectBallRoute() {
        val recommendation = AutoShotAssistant.recommend(
            sampleBalls,
            shotMode = "Bank shot"
        )
        assertNotNull("Expected at least one unobstructed bank candidate", recommendation)
    }

    @Test
    fun kickModeSearchesForOneCushionCueBallRoute() {
        val recommendation = AutoShotAssistant.recommend(
            sampleBalls,
            shotMode = "Kick shot"
        )
        assertNotNull("Expected at least one unobstructed kick candidate", recommendation)
    }

    @Test
    fun directModeStillReturnsDirectRecommendation() {
        val recommendation = AutoShotAssistant.recommend(
            sampleBalls,
            shotMode = "Direct shot"
        )
        assertNotNull("Direct mode should retain direct-pot search", recommendation)
    }
    @Test
    fun combinationModeSearchesTwoBallCollision() {
        val recommendation = AutoShotAssistant.recommend(
            sampleBalls,
            shotMode = "Combination shot"
        )
        assertNotNull("Expected a two-object combination candidate", recommendation)
        assertNotNull(recommendation!!.secondaryTarget)
    }

    @Test
    fun kissModeSearchesTwoBallCollision() {
        val recommendation = AutoShotAssistant.recommend(
            sampleBalls,
            shotMode = "Kiss shot"
        )
        assertNotNull("Expected a two-object kiss candidate", recommendation)
        assertNotNull(recommendation!!.secondaryTarget)
    }

    @Test
    fun manualAimTargetIsNotReplacedByAnotherBall() {
        val cue = Ball(0.20f, 0.50f, "cue")
        val nearBall = Ball(0.43f, 0.50f, "solid", 0.009f, 0.95f)
        val aimedBall = Ball(0.70f, 0.72f, "solid", 0.009f, 0.95f)
        val recommendation = AutoShotAssistant.recommend(
            listOf(cue, nearBall, aimedBall),
            shotMode = "Direct shot",
            preferredTarget = aimedBall
        )
        assertNotNull(recommendation)
        assertEquals(aimedBall, recommendation!!.target)
    }

    @Test
    fun invalidManuallyAimedBallDoesNotFallBackToAnotherTarget() {
        val cue = Ball(0.20f, 0.50f, "cue")
        val legal = Ball(0.45f, 0.50f, "solid", 0.009f, 0.95f)
        val eight = Ball(0.70f, 0.72f, "eight", 0.009f, 0.95f)
        val recommendation = AutoShotAssistant.recommend(
            listOf(cue, legal, eight),
            playerGroup = com.example.eightballai.aiming.GroupSelection.SOLIDS,
            shotMode = "Direct shot",
            preferredTarget = eight
        )
        assertNull(recommendation)
    }

    @Test
    fun trickModeSearchesMultiRailRoute() {
        val recommendation = AutoShotAssistant.recommend(
            sampleBalls,
            shotMode = "Trick shot"
        )
        // A trick route is only returned when both cue and object routes are clear.
        assertNotNull("Expected a valid multi-rail route in the open test layout", recommendation)
    }

}
