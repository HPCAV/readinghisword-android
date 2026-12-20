package com.readinghisword.app.content.study

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Dick Clark on this passage", as study/app.js finds it. */
class DickClarkTest {
    private val books = Fixtures.books
    private fun book(id: String) = books.first { it.id == id }

    @Test fun lessonPassages() {
        assertEquals(
            listOf(PassageRange("matthew", 5, 27, 5, 32), PassageRange("matthew", 19, 1, 19, 12)),
            DickClark.parsePassage("Matthew 5:27–32, 19:1–12", books),
        )
        assertEquals(
            listOf(PassageRange("1-kings", 8, 0, 8, 0), PassageRange("2-chronicles", 6, 0, 7, 0)),
            DickClark.parsePassage("1 Kings 8 & 2 Chronicles 6–7", books),
        )
        assertEquals(listOf(PassageRange("1-john", 1, 5, 2, 2)), DickClark.parsePassage("1 John 1:5–2:2", books))
        assertEquals(listOf(PassageRange("obadiah", 1, 0, 1, 0)), DickClark.parsePassage("Obadiah", books))
        assertEquals(listOf(PassageRange("malachi", 2, 10, 4, 0)), DickClark.parsePassage("Malachi 2:10–4", books))
        assertEquals(listOf(PassageRange("ruth", 2, 0, 4, 0)), DickClark.parsePassage("Ruth 2–4, review of Judges", books))
        assertEquals(listOf(PassageRange("genesis", 2, 0, 3, 0)), DickClark.parsePassage("Gen 2–3", books))
    }

    @Test fun lessonsOnAChapter() {
        val l = Fixtures.judeLesson
        val other = l.copy(id = "x", passage = "Ruth 1–4", date = "2019-10-06")
        assertEquals(listOf(l), DickClark.lessonsForChapter(listOf(other, l), "jude", 1, books))
        assertEquals(listOf(other), DickClark.lessonsForChapter(listOf(other, l), "ruth", 3, books))
    }

    @Test fun headingReferences() {
        val jude = book("Jud")
        assertEquals(SectionRef(jude, 1, 1, 1, 2), DickClark.headingRef("Greetings (Read Jude 1:1–2)", null, books))
        assertEquals(SectionRef(jude, 1, 10, 2, 1), DickClark.headingRef("Words (1:10–2:1)", jude, books))
        assertEquals(SectionRef(book("2Sa"), 13, 1, 13, 999), DickClark.headingRef("Amnon (Read 2 Samuel 13)", jude, books))
        assertEquals(SectionRef(book("Jhn"), 1, 6, 1, 8), DickClark.headingRef("The witness (Read John 1:6–8)", jude, books))
        // "3:16–4" runs to the end of chapter 4.
        assertEquals(SectionRef(jude, 3, 16, 4, 999), DickClark.headingRef("x (3:16–4)", jude, books))
        assertEquals(null, DickClark.headingRef("No reference here", jude, books))
    }

    private val sections by lazy { DickClark.segment(Fixtures.text("outline-jude-1.html"), Fixtures.judeLesson, books) }

    @Test fun anOutlineInSections() {
        // The title lines and "Last time" / "Key verse" are left out; "This time" is a weak section (as on the site).
        val labels = sections.map { it.ref.label() }
        assertTrue(labels.toString(), labels.first() == "Jude 1" && sections.first().ref.weak)
        val greet = sections.first { "Greetings" in it.html }
        assertEquals("Jude 1:1–2", greet.ref.label())
        assertTrue(greet.html.startsWith("<ol><li value=\"1\" style=\"list-style-type:decimal\"><strong>Greetings"))
        assertTrue(greet.html.endsWith("</li></ol>"))
        assertTrue(sections.none { "Last time" in it.html || "Key verse" in it.html })
        // In verse order through the chapter.
        val strong = sections.filter { !it.ref.weak }
        assertEquals(strong.map { it.ref.start }.sorted(), strong.map { it.ref.start })
    }

    @Test fun sectionsForAVerse() {
        val here = DickClark.sectionsOn(sections, "jude", 1)
        assertEquals(sections.size, here.size)
        val onV1 = DickClark.pick(here, 1, 1)
        assertEquals(DickPick.How.COVERS, onV1.how)
        assertEquals(listOf("Jude 1:1–2"), onV1.list.map { it.ref.label() })
        val greetEnd = onV1.list.single().ref.v2
        val next = DickClark.pick(here, 1, greetEnd + 1)
        assertTrue(next.list.isNotEmpty())
        assertTrue(next.list.all { it.ref.start > 1002 || it.ref.start <= 1003 })
        // Not on this book: nothing.
        assertEquals(emptyList<DickSection>(), DickClark.sectionsOn(sections, "ruth", 1))
    }

    @Test fun nearestPrecedingAndFirstSection() {
        val jude = book("Jud")
        val l = Fixtures.judeLesson
        val a = DickSection(SectionRef(jude, 1, 3, 1, 4), "a", l, 0)
        val b = DickSection(SectionRef(jude, 1, 10, 1, 12), "b", l, 1)
        assertEquals(DickPick(listOf(a), DickPick.How.NEAREST), DickClark.pick(listOf(a, b), 1, 7))
        assertEquals(DickPick(listOf(b), DickPick.How.COVERS), DickClark.pick(listOf(a, b), 1, 11))
        assertEquals(DickPick(listOf(a), DickPick.How.FIRST), DickClark.pick(listOf(a, b), 1, 1))
        assertEquals(DickPick(emptyList(), DickPick.How.NONE), DickClark.pick(emptyList(), 1, 1))
        // A weak section never "covers" a verse, but can be the nearest before it.
        val w = DickSection(SectionRef(jude, 1, 5, 1, 5, weak = true), "w", l, 2)
        assertEquals(DickPick(listOf(w), DickPick.How.NEAREST), DickClark.pick(listOf(a, w), 1, 5))
    }

    @Test fun sectionLabels() {
        val g = book("Gen")
        assertEquals("Genesis 3:1–end", SectionRef(g, 3, 1, 3, 999).label())
        assertEquals("Genesis 3:1–4:2", SectionRef(g, 3, 1, 4, 2).label())
        assertEquals("Genesis 3:5", SectionRef(g, 3, 5, 3, 5).label())
        assertEquals("Genesis 3", SectionRef(g, 3, 5, 3, 5, weak = true).label())
    }

    @Test fun translatedOutlinesShowTheTranslationWithTheEnglishReferences() {
        val en = Fixtures.text("outline-jude-1.html")
        // The translation has the same blocks; its headings needn't carry references the English way.
        val es = en.replace("Greetings", "Saludos").replace("(<em>Read</em> Jude 1:1–2)", "(<em>Lea</em> Judas 1)")
        val secs = DickClark.segment(en, Fixtures.judeLesson, books, es)
        val greet = secs.first { "Saludos" in it.html }
        assertEquals("Jude 1:1–2", greet.ref.label())
        assertTrue(greet.translated)
        // Blocks that don't line up: the English, as on the site.
        val off = DickClark.segment(en, Fixtures.judeLesson, books, es.replaceFirst("<ol>", "<ol><li>extra</li>"))
        assertTrue(off.none { it.translated || "Saludos" in it.html })
    }
}
