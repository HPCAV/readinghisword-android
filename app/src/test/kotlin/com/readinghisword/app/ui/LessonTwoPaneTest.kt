package com.readinghisword.app.ui

import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import com.readinghisword.core.ref.RefParser
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Expanded width: a lesson shows its outline and the Bible passage side by side. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w1280dp-h800dp-land-xhdpi")
class LessonTwoPaneTest : UiTestBase() {
    @Test
    fun outlineBesidePassage() {
        launch()
        val lesson = app.content.newestLesson()!!
        waitFor(button(lesson.passage, substring = true)).performClick()
        waitFor(hasContentDescription(str(R.string.site_mark_read)))
        // The passage pane starts at the lesson's passage, next to the outline.
        val parser = RefParser(app.refData).apply { setLang("en") }
        val books = app.refData.booksFor("en")
        val ref = (listOf(lesson.passage) + lesson.passage.split(Regex("[;,&]| and ")))
            .map { parser.parse(it, books) }.first { it.ok }
        val chapter = ref.c1!!.toInt()
        waitForText(str(R.string.chapter_n, chapter))
        shot("28_tablet_lesson_two_pane")
        val outline = webView()
        val pane = waitFor(descStartsWith("${ref.v1!!.toInt()}. ")).fetchSemanticsNode()
        val outlineLeft = IntArray(2).also { outline.getLocationInWindow(it) }[0]
        assertTrue("passage pane is right of the outline", pane.boundsInWindow.left > outlineLeft + outline.width / 2)

        // A verse link in the outline changes the pane; the lesson stays.
        val url = Uri.parse("https://appassets.androidplatform.net/study/?ref=Psalms%20118%3A22")
        val request = object : WebResourceRequest {
            override fun getUrl() = url
            override fun isForMainFrame() = true
            override fun isRedirect() = false
            override fun hasGesture() = true
            override fun getMethod() = "GET"
            override fun getRequestHeaders() = emptyMap<String, String>()
        }
        scenario!!.onActivity { assertTrue(outline.webViewClient.shouldOverrideUrlLoading(outline, request)) }
        waitFor(descStartsWith("22. ")).assertIsDisplayed()
        waitForText("Psalms 118")
        compose.onNode(hasContentDescription(str(R.string.site_mark_read))).assertIsDisplayed()

        // "Study the passage" brings the pane back to the lesson's passage.
        node(str(R.string.site_study_passage)).performClick()
        waitForText(str(R.string.chapter_n, chapter))
        compose.onNode(hasContentDescription(str(R.string.site_mark_read))).assertIsDisplayed()
    }

    private fun webView(): WebView {
        var found: WebView? = null
        scenario!!.onActivity { a ->
            fun walk(v: View) {
                if (v is WebView) found = v
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(a.window.decorView)
        }
        return checkNotNull(found) { "no WebView on screen" }
    }
}
