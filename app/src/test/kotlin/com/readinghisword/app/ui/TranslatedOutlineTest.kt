package com.readinghisword.app.ui

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import com.readinghisword.app.content.ContentRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A Spanish reader: the lesson's Spanish passage, and the Spanish outline once outlines-es is on the device. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "es-$PHONE")
class TranslatedOutlineTest : UiTestBase() {
    @Test
    fun translatedOutlineWithNoteAndEnglishOriginal() {
        val lesson = app.content.newestLesson()!!
        installTestPack(
            app, "outlines-es", "/study/data/outlines/es/",
            mapOf(
                ContentRepository.translatedOutlineFile(lesson.path) to """<article class="card outline" id="outline"><p>Bosquejo traducido</p></article>""",
                "index.json" to """["${lesson.path}"]""",
            ),
        )
        launch()
        val passage = lesson.passageIn("es")
        assertTrue("the index has the Spanish passage", lesson.translated.containsKey("es"))
        waitFor(button(passage, substring = true)).performClick()
        waitFor(hasContentDescription(str(R.string.site_mark_read)))
        waitForText(str(R.string.site_dick_tr_note))
        shot("22_es_lesson_translated")
        assertTrue(loaded().contains("Bosquejo traducido"))
        node(str(R.string.outline_show_original)).performClick()
        waitFor(button(str(R.string.outline_show_translation)))
        assertFalse(loaded().contains("Bosquejo traducido"))
        assertTrue(loaded().contains("data-id=\"${lesson.id}\""))
    }

    @Test
    fun englishOutlineUntilTheTranslationIsThere() {
        launch()
        val lesson = app.content.newestLesson()!!
        waitFor(button(lesson.passageIn("es"), substring = true)).performClick()
        waitFor(hasContentDescription(str(R.string.site_mark_read)))
        assertTrue(loaded().contains("data-id=\"${lesson.id}\""))
        compose.onNode(button(str(R.string.outline_show_original))).assertDoesNotExist()
    }

    private fun loaded(): String {
        compose.waitForIdle()
        var found: WebView? = null
        scenario!!.onActivity { a ->
            fun walk(v: View) {
                if (v is WebView) found = v
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(a.window.decorView)
        }
        return shadowOf(checkNotNull(found) { "no WebView on screen" }).lastLoadDataWithBaseURL.data
    }
}
