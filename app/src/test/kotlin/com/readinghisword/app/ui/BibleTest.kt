package com.readinghisword.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.performScrollToKey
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
class BibleTest : UiTestBase() {
    @Test
    fun verseMarksShowInNotes() {
        launch()
        tab(R.string.site_t_study)
        waitFor(hasSetTextAction()).performTextInput("John 3:16")
        waitFor(button("John 3:16"))
        shot("07_bible_home_passage")
        node("John 3:16").performClick()
        // Opened at verse 16: it is the first verse on screen (the one before it is scrolled away).
        waitFor(descStartsWith("16. ")).assertIsDisplayed()
        compose.onNode(descStartsWith("15. ")).assertDoesNotExist()
        shot("08_chapter_john3")
        compose.onNode(descStartsWith("16. ")).performClick()
        waitForText(str(R.string.site_highlight))
        shot("09_verse_sheet")
        node(str(R.string.site_bookmark)).performClick()
        waitForText(str(R.string.site_bookmarked))
        waitFor(hasContentDescription(str(R.string.site_col_yellow), substring = true)).performClick()
        waitFor(hasContentDescription(str(R.string.site_col_yellow) + ", ✓"))
        waitFor(hasSetTextAction()).performTextInput("For God so loved")
        shot("10_verse_sheet_filled")
        node(str(R.string.site_save)).performClick()
        waitFor(descStartsWith("16. ") and hasContentDescription(str(R.string.site_bookmarked), substring = true))
        val mark = app.userData.state.value.marks["v:john/3/16"]
        assertTrue("mark saved: $mark", mark != null && mark.bookmarked && mark.highlight == "yellow" && mark.note == "For God so loved")
        shot("11_chapter_marked")
        tab(R.string.site_t_notes)
        waitForText("For God so loved")
        waitForText("John 3:16")
        shot("12_notes")
        // Opening the note goes back to the verse.
        node("John 3:16").performClick()
        waitFor(descStartsWith("16. ")).assertIsDisplayed()
    }

    @Test
    fun bookAndChapterPicker() {
        launch()
        tab(R.string.site_t_study)
        waitFor(button("Genesis")).performClick()
        waitFor(button("50"))
        shot("13_chapter_grid")
        node("50").performClick()
        waitForText(str(R.string.chapter_n, 50))
        compose.onNode(hasContentDescription(str(R.string.site_prev_ch)) and hasClickAction()).performClick()
        waitForText(str(R.string.chapter_n, 49))
        // Previous/next replace the chapter: Back returns to the chapter grid, not to Genesis 50.
        back()
        waitFor(button("50"))
        compose.onNode(hasText(str(R.string.chapter_n, 50))).assertDoesNotExist()
    }

    @Test
    fun kjvAndBsbTogether() {
        launch(versions = listOf("kjv", "bsb"))
        openPassage("John 3", "John 3")
        waitForText("KJV · BSB")
        compose.onNode(hasScrollToKeyAction()).performScrollToKey(16)
        waitFor(descStartsWith("16. ") and hasContentDescription("BSB: ", substring = true))
        shot("14_chapter_kjv_bsb")
        compose.onNode(descStartsWith("16. ")).performClick()
        waitForText(str(R.string.site_highlight))
        shot("15_verse_sheet_kjv_bsb")
    }

    @Test
    fun downloadedVersionWithItsLicenseNotice() {
        // A Bible downloaded from the feed (here Neno, Swahili, CC BY-SA): it can be shown with the bundled ones, with its notice.
        installTestPack(app, "bible-onen", "/study/onen/", mapOf("Jhn.json" to """{"3":{"16":"Kwa maana jinsi hii Mungu aliupenda ulimwengu."}}"""))
        launch(versions = listOf("kjv", "onen"))
        openPassage("John 3", "John 3")
        waitForText("KJV · Neno")
        compose.onNode(hasScrollToKeyAction()).performScrollToKey(16)
        waitFor(descStartsWith("16. ") and hasContentDescription("Neno: Kwa maana", substring = true))
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("notices")
        waitForText("Licensed under CC BY-SA 4.0", substring = true)
        shot("23_chapter_kjv_neno")
        // The bundled BSB is offered too; adding it makes three.
        waitFor(hasContentDescription("Berean Standard Bible") and hasClickAction()).performClick()
        waitForText("KJV · Neno · BSB")
    }
}
