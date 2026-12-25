package com.example.eightballai.practice

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PracticeLayoutTest {

    @get:Rule
    val rule = createComposeRule()

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun checkTableStaysPut(): Pair<Rect, Rect> {
        val game = PracticeGame()
        rule.setContent { PracticeScreen(game) }
        val table = bounds("table")
        val status = bounds("status")
        val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
        println("LAYOUT screen=$screen table=$table status=$status")
        assertTrue(table.left >= 0 && table.top >= 0 && table.right <= screen.right && table.bottom <= screen.bottom)
        assertEquals(2.18f / 1.18f, table.width / table.height, 0.02f)

        val before = game.angle
        rule.onNodeWithTag("table").performTouchInput { swipe(center, bottomCenter) }
        rule.waitForIdle()
        assertNotEquals(before, game.angle, 0.01)
        assertEquals("aiming moved the table", table, bounds("table"))

        rule.onNodeWithText("Drag on the table", substring = true).performScrollTo()
        rule.waitForIdle()
        assertEquals("scrolling moved the table", table, bounds("table"))
        return table to status
    }

    @Test
    @Config(qualifiers = "w393dp-h873dp-port-xhdpi")
    fun portrait() {
        val (table, status) = checkTableStaysPut()
        assertTrue(status.top >= table.bottom)
    }

    @Test
    @Config(qualifiers = "w873dp-h393dp-land-xhdpi")
    fun landscape() {
        val (table, status) = checkTableStaysPut()
        assertTrue(status.left >= table.right)
    }
}
