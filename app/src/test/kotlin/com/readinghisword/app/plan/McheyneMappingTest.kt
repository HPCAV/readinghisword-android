package com.readinghisword.app.plan

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.RhwApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Every reading of M'Cheyne's 365 days (plans pack) is a real passage: its book is one of the app's books (content
 * and RefData), its chapters exist, and its verses are in the bundled KJV.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class McheyneMappingTest {
    private val app: RhwApplication get() = ApplicationProvider.getApplicationContext()

    @Test
    fun everyReadingResolves() {
        val text = app.content.planFile(Mcheyne.FILE)
        assertNotNull("plans/mcheyne.json missing", text)
        val days = Mcheyne.parseDays(text!!)
        assertEquals((1..365).toList(), days.map { it.n })
        val refBooks = app.refData.booksFor("en").associateBy { it.id }
        var checked = 0
        for (d in days) {
            assertEquals("day ${d.n}", 4, d.readings.size)
            d.readings.forEach { raw ->
                val parts = Mcheyne.parseParts(raw)
                assertNotNull("day ${d.n}: can't parse $raw", parts)
                for (r in parts!!) {
                    val book = app.content.book(r.book)
                    assertNotNull("day ${d.n}: no book ${r.book}", book)
                    assertTrue("day ${d.n}: ${r.book} not in RefData", r.book in refBooks)
                    assertTrue("day ${d.n}: $raw chapters", r.chapter in 1..book!!.chapters && r.endChapter in r.chapter..book.chapters)
                    val first = app.content.chapter("kjv", r.book, r.chapter)
                    assertNotNull("day ${d.n}: $raw not in the KJV", first)
                    if (r.verse > 0) {
                        assertTrue("day ${d.n}: $raw first verse", first!!.any { it.first == r.verse })
                        val last = app.content.chapter("kjv", r.book, r.endChapter)!!
                        assertTrue("day ${d.n}: $raw last verse", last.any { it.first == r.endVerse })
                        if (r.endChapter == r.chapter) assertTrue("day ${d.n}: $raw order", r.endVerse >= r.verse)
                    }
                }
                checked++
            }
        }
        assertEquals(365 * 4, checked)
        // The keys the app writes for them.
        assertEquals("mcheyne:365/3", Mcheyne.key(days.last().n, 3))
    }
}
