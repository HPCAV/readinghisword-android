package com.readinghisword.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Bengali: its own strings, and a passage typed with Bengali digits (৩:১৬) opens like 3:16 (ref.js). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "bn-$PHONE")
class BengaliTest : UiTestBase() {
    @Test
    fun todayAndBengaliDigits() {
        launch()
        waitForText(str(R.string.newest_lesson))
        shot("22_bn_today")
        openPassage("রূত ১:১৬", "রূত 1:16")
        shot("23_bn_ruth")
    }
}

/** Burmese: its own strings, the Bible tab, and a passage typed with Myanmar digits (၁:၁၆). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "my-$PHONE")
class BurmeseTest : UiTestBase() {
    @Test
    fun todayBibleAndMyanmarDigits() {
        launch()
        waitForText(str(R.string.newest_lesson))
        shot("24_my_today")
        tab(R.string.site_t_study)
        waitForText(str(R.string.old_testament))
        openPassage("ရုသဝတ္တု ၁:၁၆", "ရုသဝတ္တု 1:16")
        shot("25_my_ruth")
    }
}
