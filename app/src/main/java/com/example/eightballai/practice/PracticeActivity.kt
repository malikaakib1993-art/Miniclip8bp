package com.example.eightballai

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
        setContent { PracticeScreen(game) }
    }
}
