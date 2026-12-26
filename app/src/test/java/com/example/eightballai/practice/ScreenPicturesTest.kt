package com.example.eightballai.practice

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun drawEveryShotType() {
        val game = PracticeGame()
        compose.setContent { PracticeScreen(game) }
        save("start")
        for (position in SavedPosition.entries) {
            game.loadSavedPosition(position)
            save("position_${position.name.lowercase()}")
        }
        game.changeMode(PracticeGame.Mode.PRESETS)
        for (type in ShotType.entries) {
            game.loadSavedPosition(SavedPosition.SECOND)
            runBlocking { game.findShot(type) }
            save("second_${type.name.lowercase()}")
        }
        for (type in ShotType.entries) {
            runBlocking { game.showExample(type) }
            save(type.name.lowercase())
        }
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val file = File("build/screens/$name.png")
        file.parentFile!!.mkdirs()
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertTrue(file.length() > 0)
    }
}
