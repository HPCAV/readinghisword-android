package com.readinghisword.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE_NIGHT)
class DarkTest : UiTestBase() {
    @Test
    fun darkTodayAndChapter() {
        launch()
        waitForText(str(R.string.newest_lesson))
        shot("26_dark_today")
        openPassage("John 1", "John 1")
        waitForText(str(R.string.chapter_n, 1))
        shot("27_dark_chapter")
    }
}
