package com.example.eightballai

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.eightballai.practice.PracticeGame
import com.example.eightballai.practice.PracticeScreen

class PracticeActivity : ComponentActivity() {

    private val game: PracticeGame by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openShotTypesIfAsked(intent)
        setContent { PracticeScreen(game) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openShotTypesIfAsked(intent)
    }

    private fun openShotTypesIfAsked(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_SHOT_TYPES, false) && game.mode != PracticeGame.Mode.MATCH) {
            game.changeMode(PracticeGame.Mode.PRESETS)
        }
    }

    companion object {
        const val EXTRA_SHOT_TYPES = "shot_types"
    }
}
