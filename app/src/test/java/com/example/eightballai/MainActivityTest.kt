package com.example.eightballai

import android.view.View
import android.widget.Button
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.eightballai.overlay.AimOverlayService
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MainActivityTest {

    @Test
    fun stopButtonStopsTheOverlay() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val found = ArrayList<View>()
        activity.window.decorView.findViewsWithText(found, "Stop Floating Aim Guide", View.FIND_VIEWS_WITH_TEXT)
        (found.single() as Button).performClick()
        assertEquals(AimOverlayService::class.java.name, shadowOf(activity).nextStoppedService.component!!.className)
    }
}
