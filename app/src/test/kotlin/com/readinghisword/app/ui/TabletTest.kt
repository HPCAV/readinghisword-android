package com.readinghisword.app.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A large landscape window: the navigation rail instead of the bottom bar. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = TABLET)
class TabletTest : UiTestBase() {
    @Test
    fun railAndScreens() {
        launch()
        waitForText(str(R.string.newest_lesson))
        shot("23_tablet_today")
        tab(R.string.site_t_study)
        waitForText(str(R.string.old_testament))
        shot("24_tablet_bible")
        openPassage("Psalm 23", "Psalm 23")
        waitForText(str(R.string.chapter_n, 23))
        shot("25_tablet_chapter")
        // Verses keep a readable line length instead of spanning the whole 1280dp window.
        val verse = waitFor(descStartsWith("1. ")).fetchSemanticsNode()
        val widthDp = verse.size.width / context.resources.displayMetrics.density
        assertTrue("verse is ${'$'}widthDp dp wide", widthDp <= 760f)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun arrowKeysChangeChapter() {
        launch()
        openPassage("Psalm 23", "Psalm 23")
        waitForText(str(R.string.chapter_n, 23))
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        waitForText(str(R.string.chapter_n, 24))
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        waitForText(str(R.string.chapter_n, 23))
    }
}
