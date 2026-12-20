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

/** Arabic (right to left). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "ar-$PHONE")
class ArabicTest : UiTestBase() {
    @Test
    fun todayAndBibleRtl() {
        launch()
        waitForText(str(R.string.newest_lesson))
        shot("20_ar_today")
        tab(R.string.site_t_study)
        waitForText(str(R.string.old_testament))
        shot("21_ar_bible")
    }
}
