package com.readinghisword.app.content.study

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PassageStudyTest {
    private val jude = PassageStudy.parseChapter(Fixtures.text("jude-1.json"))

    @Test fun parsesARealChapterFile() {
        assertEquals(1, jude.chapter)
        assertEquals((1..12).toList(), jude.verses.map { it.v })
        assertTrue(jude.intro.containsKey("henry"))
        assertTrue(jude.prologue.getValue("henry").startsWith("<p>An Exposition"))
        assertEquals("1:3-7", jude.verse(3)!!.commRange["henry"])
        val x = jude.verse(1)!!.xref.first()
        assertEquals(CrossRef("1Pe.1.5", "1 Peter 1:5", "TSK|OpenBible", "preserved", 19), x)
    }

    @Test fun crossReferencesMostVotesFirst() {
        val votes = PassageStudy.crossRefs(jude.verse(3)).map { it.votes }
        assertTrue(votes.isNotEmpty())
        assertEquals(votes.sortedDescending(), votes)
        assertEquals(emptyList<CrossRef>(), PassageStudy.crossRefs(null))
    }

    @Test fun commentaryNamesFromMeta() {
        val all = PassageStudy.parseCommentaries(Fixtures.text("meta.json"))
        val henry = all.first { it.id == "henry" }
        assertEquals("Matthew Henry", henry.name)
        assertEquals("Public domain", henry.license)
        assertEquals("nt", all.first { it.id == "barnes" }.scope)
        assertEquals("nl", all.first { it.id == "kant" }.lang)
        // On Jude 1 in English: the site's order among those with notes here.
        val here = PassageStudy.commentariesHere(all, jude, "nt", "en").map { it.id }
        assertEquals(listOf("henry", "calvin", "burkitt"), here)
    }

    @Test fun readersLanguageFirst() {
        val all = PassageStudy.parseCommentaries(Fixtures.text("meta.json"))
        val ch = PassageChapter(1, emptyMap(), emptyMap(), listOf(PassageVerse(1, emptyList(), mapOf("henry" to "a", "kant" to "b", "kd" to "c"), emptyMap())))
        assertEquals(listOf("kant", "henry"), PassageStudy.commentariesHere(all, ch, "nt", "nl").map { it.id })   // kd is OT only
        assertEquals(listOf("henry", "kd", "kant"), PassageStudy.commentariesHere(all, ch, "ot", "en").map { it.id })
    }

    @Test fun theNoteOnAVerseAndItsRange() {
        val n = PassageStudy.commFor(jude, "henry", 1)!!
        assertEquals(1, n.verse)
        assertEquals("1:1-2", n.range)
        assertTrue(n.covers)
        // Verse 2 has no note of its own: Henry's note on 1–2 covers it.
        val n2 = PassageStudy.commFor(jude, "henry", 2)!!
        assertEquals(1, n2.verse)
        assertTrue(n2.covers)
        // Calvin on verse 4: his note on 3–4.
        assertEquals("1:3-4", PassageStudy.commFor(jude, "calvin", 4)!!.range)
    }

    @Test fun nearestPrecedingCommentWhenNoNoteCoversTheVerse() {
        // Calvin's note on 3–4 doesn't reach verse... his next note starts at 5, so use a chapter where a gap is left.
        val ch = PassageChapter(
            2, mapOf("x" to "<p>intro</p>"), emptyMap(),
            listOf(
                PassageVerse(3, emptyList(), mapOf("x" to "on 3"), mapOf("x" to "2:3-4")),
                PassageVerse(9, emptyList(), mapOf("x" to "on 9"), emptyMap()),
            ),
        )
        val n = PassageStudy.commFor(ch, "x", 6)!!
        assertEquals("on 3", n.html)
        assertEquals("2:3-4", n.range)
        assertFalse(n.covers)
        // A range that runs into the next chapter covers the rest of this one.
        val ch2 = ch.copy(verses = listOf(PassageVerse(20, emptyList(), mapOf("x" to "on 20"), mapOf("x" to "2:20-3:4"))))
        assertTrue(PassageStudy.commFor(ch2, "x", 25)!!.covers)
        // A note without a range covers only its verse.
        assertFalse(PassageStudy.commFor(ch, "x", 10)!!.covers)
        assertEquals("2:9", PassageStudy.commFor(ch, "x", 10)!!.range)
        // Before the first note: the chapter introduction.
        val intro = PassageStudy.commFor(ch, "x", 1)!!
        assertTrue(intro.intro)
        assertEquals("<p>intro</p>", intro.html)
        // No introduction either: nothing.
        assertNull(PassageStudy.commFor(ch.copy(intro = emptyMap()), "x", 1))
        assertNull(PassageStudy.commFor(jude, "calvin", 2))
    }

    @Test fun theWholeChapterWithTheCurrentNoteMarked() {
        val items = PassageStudy.commList(jude, "henry")
        assertEquals(listOf(CommItem.Kind.PROLOGUE, CommItem.Kind.INTRO, CommItem.Kind.VERSE, CommItem.Kind.VERSE, CommItem.Kind.VERSE), items.map { it.kind })
        assertEquals(listOf("", "", "1:1-2", "1:3-7", "1:8-15"), items.map { it.range })
        assertEquals(1015, items.last().end)
        assertEquals(listOf("1:3-7"), PassageStudy.currentItems(items, 1, 5).map { it.range })
        assertEquals(listOf("1:8-15"), PassageStudy.currentItems(items, 1, 15).map { it.range })
        assertEquals(emptyList<CommItem>(), PassageStudy.currentItems(items, 1, 0))
        // Past every range: the nearest note before it.
        assertEquals(listOf("1:8-15"), PassageStudy.currentItems(items, 1, 20).map { it.range })
        assertNotNull(items.first().html)
    }
}
