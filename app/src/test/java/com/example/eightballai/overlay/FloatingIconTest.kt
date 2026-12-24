package com.example.eightballai.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.eightballai.PracticeActivity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w890dp-h400dp-land-xhdpi")
class FloatingIconTest {

    private lateinit var controller: ServiceController<AimOverlayService>
    private val service get() = controller.get()
    private val icon get() = service.icon!!

    @Before
    fun start() {
        controller = Robolectric.buildService(AimOverlayService::class.java).create()
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        icon.view.measure(any, any)
        icon.view.layout(0, 0, icon.view.measuredWidth, icon.view.measuredHeight)
    }

    private fun touch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(now, now, action, x, y, 0)
        icon.icon.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun tap() {
        touch(MotionEvent.ACTION_DOWN, 10f, 10f)
        touch(MotionEvent.ACTION_UP, 10f, 10f)
    }

    private fun press(index: Int) = icon.menu.getChildAt(index).performClick()

    @Test
    fun tapOpensAndClosesTheMenu() {
        assertEquals(View.GONE, icon.menu.visibility)
        tap()
        assertEquals(View.VISIBLE, icon.menu.visibility)
        picture()
        tap()
        assertEquals(View.GONE, icon.menu.visibility)
    }

    @Test
    fun dragMovesTheIconWithoutOpeningTheMenu() {
        val before = icon.params.x
        touch(MotionEvent.ACTION_DOWN, 10f, 10f)
        touch(MotionEvent.ACTION_MOVE, 210f, 60f)
        touch(MotionEvent.ACTION_UP, 210f, 60f)
        assertEquals(before + 200, icon.params.x)
        assertEquals(View.GONE, icon.menu.visibility)
    }

    @Test
    fun menuHidesTheGuideOpensPracticeAndStops() {
        press(0)
        assertEquals(View.GONE, service.guide!!.visibility)
        assertEquals("Show guide", icon.guideButton.text)
        press(0)
        assertEquals(View.VISIBLE, service.guide!!.visibility)

        press(1)
        val started = shadowOf(service).nextStartedActivity
        assertEquals(PracticeActivity::class.java.name, started.component!!.className)
        assertTrue(started.getBooleanExtra(PracticeActivity.EXTRA_SHOT_TYPES, false))

        press(2)
        assertTrue(shadowOf(service).isStoppedBySelf)
        controller.destroy()
        assertNull(service.icon)
    }

    private fun picture() {
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val v = icon.view
        v.measure(any, any)
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bitmap))
        val file = File("build/screens/floating_menu.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
