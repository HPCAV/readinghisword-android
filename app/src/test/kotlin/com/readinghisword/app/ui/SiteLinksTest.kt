package com.readinghisword.app.ui

import com.readinghisword.app.ui.nav.SiteLinks
import com.readinghisword.core.ref.RefData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteLinksTest {
    private val refData = RefData.fromResource()
    private val lessons = mapOf("/lessons/2025-10-12-gen-1/" to "doc1")
    private val books = mapOf("john" to "Jhn", "genesis" to "Gen")

    private fun route(path: String?, ref: String? = null, fragment: String? = null, host: String = "readinghisword.com", scheme: String = "https") =
        SiteLinks.route(scheme, host, path, ref, fragment, { lessons[it] }, { it == "in-the-beginning" }, { books[it] }, refData)

    @Test fun lessonsAndSeries() {
        assertEquals("lesson/doc1", route("/lessons/2025-10-12-gen-1/"))
        assertEquals("lesson/doc1", route("/hi/lessons/2025-10-12-gen-1/"))
        assertEquals("lesson/doc1", route("/zh-tw/lessons/2025-10-12-gen-1"))
        assertEquals("series/in-the-beginning", route("/series/in-the-beginning/"))
        assertEquals("series/in-the-beginning", route("/es/series/in-the-beginning/"))
        assertEquals("lessons", route("/lessons/"))
        assertEquals("today", route("/"))
    }

    @Test fun unknownPagesStayOut() {
        assertNull(route("/lessons/not-a-lesson/"))
        assertNull(route("/series/nope/"))
        assertNull(route("/about/"))
        assertNull(route("/lessons/2025-10-12-gen-1/", host = "example.com"))
        assertNull(route("/lessons/2025-10-12-gen-1/", scheme = "ftp"))
    }

    @Test fun studyLinks() {
        assertEquals("read/Jhn/3?v=16", route("/study/", fragment = "/john/3/16"))
        assertEquals("read/Gen/1?v=0", route("/study/", fragment = "/genesis/1"))
        assertEquals("read/${refData.booksFor("en").first { it.slug == "john" }.id}/3?v=16", route("/study/", ref = "John 3:16"))
        assertEquals("bible", route("/study/"))
        assertEquals("bible", route("/study/", ref = "not a reference"))
    }
}
