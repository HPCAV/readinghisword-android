package com.readinghisword.app.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import com.readinghisword.app.ui.notes.ShareNotes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class ShareNotesTest : UiTestBase() {
    private fun verse(label: String, text: String) = mapOf("t" to "verse", "label" to label, "text" to text, "textId" to "KJV")

    @Test
    fun picksAcrossSearchesThenCopiesAndShares() {
        runBlocking {
            app.userData.setMark("v:romans/5/8", verse("Romans 5:8", "But God commendeth his love toward us"), note = "Love shown before we asked")
            app.userData.setMark("v:ruth/1/16", verse("Ruth 1:16", "Intreat me not to leave thee"), note = "Loyal love")
            app.userData.setMark("v:john/3/16", verse("John 3:16", "For God so loved the world"), note = "Memory verse")
        }
        launch()
        tab(R.string.site_t_notes)
        waitFor(hasContentDescription(str(R.string.share_notes_title))).performClick()
        waitForText(str(R.string.share_notes_count, 0))
        waitFor(button(str(R.string.site_share))).assertIsNotEnabled()

        // "Select all" takes what the search shows; the tick stays when the search changes.
        waitFor(hasSetTextAction()).performTextInput("Romans")
        compose.waitForIdle()
        waitFor(button(str(R.string.share_notes_all))).performClick()
        waitForText(str(R.string.share_notes_count, 1))
        waitFor(hasSetTextAction()).performTextClearance()
        waitFor(button("Ruth 1:16")).performClick()
        waitForText(str(R.string.share_notes_count, 2))
        shot("45_share_notes")

        waitFor(button(str(R.string.copy))).performClick()
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = cm.primaryClip!!.getItemAt(0).text.toString()
        assertTrue(copied, copied.indexOf("#### Ruth 1:16") in 0 until copied.indexOf("#### Romans 5:8"))   // Bible order
        assertTrue(copied, copied.contains("**My note:** Loyal love"))
        assertFalse(copied, copied.contains("John 3:16"))

        waitFor(button(str(R.string.site_share))).performClick()
        val chooser = shadowOf(app).nextStartedActivity
        @Suppress("DEPRECATION") val sent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, sent.action)
        assertEquals(copied, sent.getStringExtra(Intent.EXTRA_TEXT))

        back()
        waitForText(str(R.string.site_my_notes))
    }

    @Test
    fun longNotesGoAsAFile() {
        val text = "x".repeat(ShareNotes.MAX_TEXT + 1)
        val i = ShareNotes.intent(app, text)
        assertNull(i.getStringExtra(Intent.EXTRA_TEXT))
        @Suppress("DEPRECATION") val uri = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals(text, app.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
        assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
