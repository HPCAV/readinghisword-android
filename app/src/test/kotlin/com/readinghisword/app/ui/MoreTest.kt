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
@Config(sdk = [36], qualifiers = PHONE)
class MoreTest : UiTestBase() {
    @Test
    fun languageAboutLicenses() {
        launch()
        tab(R.string.site_t_more)
        waitFor(button(str(R.string.licenses)))
        shot("16_more")
        node(str(R.string.settings_language)).performClick()
        waitForText("Español")
        shot("17_language")
        back()
        node(str(R.string.site_about_app)).performClick()
        waitForText(str(R.string.privacy_title))
        shot("18_about")
        back()
        node(str(R.string.licenses)).performClick()
        waitFor(hasText(str(R.string.licenses)))
        shot("19_licenses")
        back()
        waitFor(button(str(R.string.site_about_app)))
    }
}
