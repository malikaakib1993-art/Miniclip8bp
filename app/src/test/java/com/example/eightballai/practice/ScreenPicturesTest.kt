package com.example.eightballai.practice

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the practice screen for each kind of shot into app/build/screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w890dp-h400dp-land-xhdpi")
class ScreenPicturesTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun drawEveryShotType() {
        val game = PracticeGame()
        compose.setContent { PracticeScreen(game) }
        save("start")
        game.changeMode(PracticeGame.Mode.PRESETS)
        for (type in ShotType.entries) {
            runBlocking { game.showExample(type) }
            save(type.name.lowercase())
        }
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val file = File("build/screens/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(file.length() > 0)
    }
}
