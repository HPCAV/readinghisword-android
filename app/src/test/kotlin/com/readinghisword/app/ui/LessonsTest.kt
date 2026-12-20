package com.readinghisword.app.ui

import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class LessonsTest : UiTestBase() {
    @Test
    fun seriesThenLesson() {
        launch()
        tab(R.string.site_lessons)
        val series = app.content.series.first()
        waitFor(button(series.title))
        shot("03_lessons")
        node(series.title).performClick()
        val lesson = app.content.lessonsIn(series.slug).first()
        waitFor(button(lesson.passage))
        shot("04_series")
        node(lesson.passage).performClick()
        // The outline is a WebView (not drawn under Robolectric); the bar around it must work.
        waitFor(hasContentDescription(str(R.string.site_mark_read)))
        shot("05_lesson")
        // The outline went into the WebView, and a verse link in it opens the Bible.
        val web = webView()
        // The page is served from the app's own origin (tag holds the HTML being served).
        assertTrue((web.tag as String).contains("outline"))
        assertTrue(shadowOf(web).getLastLoadedUrl().startsWith("https://appassets.androidplatform.net/lesson/"))
        compose.onNode(hasContentDescription(str(R.string.site_mark_read))).performClick()
        waitFor(hasContentDescription(str(R.string.mark_unread)))
        compose.onNode(hasContentDescription(str(R.string.site_bookmark)) and hasClickAction()).performClick()
        waitFor(hasContentDescription(str(R.string.site_bookmarked)))
        assertTrue(lesson.id in app.userData.state.value.read)
        back()
        waitFor(button(lesson.passage))
        tab(R.string.site_t_plan)
        waitForText(str(R.string.continue_reading))
        shot("06_today_continue")
    }

    @Test
    fun verseLinkInOutlineOpensBible() {
        launch()
        val newest = app.content.newestLesson()!!
        waitFor(button(newest.passage, substring = true)).performClick()
        waitFor(hasContentDescription(str(R.string.site_mark_read)))
        val web = webView()
        val url = Uri.parse("https://appassets.androidplatform.net/study/?ref=Psalms%20118%3A22")
        val request = object : WebResourceRequest {
            override fun getUrl() = url
            override fun isForMainFrame() = true
            override fun isRedirect() = false
            override fun hasGesture() = true
            override fun getMethod() = "GET"
            override fun getRequestHeaders() = emptyMap<String, String>()
        }
        scenario!!.onActivity { assertTrue(web.webViewClient.shouldOverrideUrlLoading(web, request)) }
        waitFor(descStartsWith("22. ")).assertIsDisplayed()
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

    @Test
    fun lessonFromTodayThenLessonsTab() {
        launch()
        val newest = app.content.newestLesson()!!
        waitFor(button(newest.passage, substring = true)).performClick()
        waitFor(hasContentDescription(str(R.string.site_mark_read)))
        // The Lessons tab is highlighted for a lesson opened from Today; tapping it must still go to Lessons.
        tab(R.string.site_lessons)
        waitFor(button(app.content.series.first().title))
    }

    @Test
    fun searchByPassage() {
        launch()
        tab(R.string.site_lessons)
        waitFor(hasSetTextAction()).performTextInput("John 3")
        waitFor(button(str(R.string.open_in_bible, "John 3"), substring = true)).performClick()
        waitForText(str(R.string.chapter_n, 3))
    }
}
