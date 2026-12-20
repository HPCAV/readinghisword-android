package com.readinghisword.app.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class FirstRunAndTodayTest : UiTestBase() {
    @Test
    fun firstRunThenToday() {
        launch(firstRun = true)
        waitForText(str(R.string.first_run_continue))
        shot("01_first_run")
        // Choosing a language sets the per-app language (Android itself then recreates the activity,
        // which Robolectric does not do; the Arabic test covers a non-English interface).
        node("Español").performClick()
        assertEquals("es", AppCompatDelegate.getApplicationLocales().toLanguageTags())
        node("English").performClick()
        assertEquals("en", AppCompatDelegate.getApplicationLocales().toLanguageTags())
        node(str(R.string.first_run_continue)).performClick()
        waitForText(str(R.string.newest_lesson))
        shot("02_today")
    }
}
