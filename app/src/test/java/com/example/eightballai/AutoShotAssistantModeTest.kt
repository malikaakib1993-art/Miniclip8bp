package com.example.eightballai

import com.example.eightballai.aiming.AutoShotAssistant
import com.example.eightballai.aiming.Ball
import org.junit.Assert.*
import org.junit.Test

class AutoShotAssistantModeTest {

    private val sampleBalls = listOf(
        Ball(0.50f, 0.50f, "cue"),
        Ball(0.70f, 0.50f, "solid")
    )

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
}
