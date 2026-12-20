package com.readinghisword.app.content.study

import com.readinghisword.app.ui.study.word.LexHtml
import com.readinghisword.core.content.PackFile
import com.readinghisword.core.content.PackStore
import com.readinghisword.core.content.packVersion
import com.readinghisword.core.content.sha256Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Word-level study data parsed from real files of the live site (trimmed copies in src/test/resources/study:
 * Jonah 1:1–2 and 3 John 1:1 from /study/data/<book>/1.json; H1961 (its concordance cut to Gen 1 and Jonah), H0001,
 * H0002 and G0002 from /study/data/words/; H1961 from /study/data/extra/kjvcounts/H19.json).
 */
class WordStudyDataTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun res(path: String) = javaClass.getResource("/study/$path")!!.readText()

    @Test fun parsesHebrewChapter() {
        val ch = WordStudy.parseChapter(res("jonah/1.json"))
        assertEquals(1, ch.chapter)
        assertTrue(ch.hebrew)
        val w = ch.words(1)
        assertEquals(listOf("H1961", "H1697", "H3068", "H0413", "H3124", "H1121", "H0573", "H0559"), w.map { it.s })
        assertEquals("וַֽיְהִי֙", w[0].g)
        assertEquals("vayHi", w[0].tr)
        assertEquals("and it came", w[0].gl)
        assertEquals("Hc/Vqw3ms", w[0].m)
        assertTrue(w[0].md.startsWith("Conjunction, Consecutive + Verb, Qal"))
        assertEquals("הָיָה", w[0].lemma)
        val x = ch.verse(1)!!.xref.first()
        assertEquals(VerseXref("Luk.11.32", "Luke 11:32", "TSK|OpenBible", 39), x)
    }

    @Test fun greekEditions() {
        val ch = WordStudy.parseChapter(res("3-john/1.json"))
        assertFalse(ch.hebrew)
        assertEquals("grc", ch.lang)
        val sbl = ch.words(1, "SBL")
        assertEquals(listOf("G3588", "G4245", "G1050"), sbl.take(3).map { it.s })
        assertEquals(listOf("SBL", "TR", "Byz"), sbl[0].ed)
        // Words without "ed" are in every edition; every word is in at least one.
        val all = ch.verse(1)!!.words
        assertTrue(all.all { w -> w.ed.isEmpty() || listOf("SBL", "TR", "Byz").any { it in w.ed } })
        assertEquals(all.filter { it.ed.isEmpty() || "TR" in it.ed }, ch.words(1, "TR"))
    }

    @Test fun parsesWordEntry() {
        val b = WordStudy.parseBucket(res("words/H19.json"))
        val e = WordStudy.parseEntry("H1961", b["H1961"] as kotlinx.serialization.json.JsonObject)
        assertEquals("H1961", e.s)
        assertEquals("הָיָה", e.lemma)
        assertTrue(e.hebrew)
        assertEquals(setOf("tbesh", "strongs", "bdb", "gesenius"), e.lex.keys)
        assertTrue(e.stats.ot > 3000)
        assertTrue(e.stats.renderings.isNotEmpty())
        assertTrue(e.stats.inBook("Gen") > 0)
        assertTrue(e.occ.any { it.ref == "Jon.1.1" })
        assertEquals("Jon", e.occ.first { it.ref == "Jon.1.1" }.book)
        assertTrue(e.lxxr.isNotEmpty())
        assertTrue(e.forms.isNotEmpty())
    }

    @Test fun parsesGreekEntryWithSeptuagintHebrew() {
        val b = WordStudy.parseBucket(res("words/G00.json"))
        val e = WordStudy.parseEntry("G0002", b["G0002"] as kotlinx.serialization.json.JsonObject)
        assertTrue(e.lemma, e.lemma.startsWith("Ἀαρ"))
        assertEquals(5, e.stats.nt)
        assertEquals(listOf("Luk" to 1, "Act" to 1, "Heb" to 3), e.stats.byBook)
        assertEquals(LxxRendering("אַהֲרֹן", "H0175", "Aaron", 325, listOf("Exo.4.14", "Exo.4.27", "Exo.4.28")), e.lxxh.first())
        assertEquals(setOf("lsj", "strongs", "abbott", "tbesg", "thayer"), e.lex.keys)
    }

    @Test fun lexiconsInTheSitesOrder() {
        // meta.json lists them in its own order; the site shows Strong's first, then BDB, Gesenius, … (Dick, Dec 4, 2026).
        assertEquals(listOf("strongs", "bdb", "gesenius", "tbesh"), WordStudy.lexiconOrder(listOf("tbesh", "strongs", "bdb", "gesenius"), setOf("tbesh", "strongs", "bdb", "gesenius")))
        assertEquals(
            listOf("strongs", "thayer", "abbott", "lsj", "tbesg"),
            WordStudy.lexiconOrder(listOf("tbesg", "strongs", "abbott", "thayer", "lsj"), setOf("lsj", "strongs", "abbott", "tbesg", "thayer")),
        )
        // Only the ones the word has; one meta doesn't list goes last.
        assertEquals(listOf("strongs", "tbesh", "extra"), WordStudy.lexiconOrder(listOf("tbesh", "strongs", "bdb"), setOf("extra", "tbesh", "strongs")))
        assertEquals("Gesenius' Hebrew and Chaldee Lexicon (Tregelles, 1857)", WordStudy.lexiconName("gesenius", listOf(Lexicon("gesenius", "Gesenius", "Public domain"))).name)
    }

    @Test fun kjvCounts() {
        val k = WordStudy.parseKjvCount(res("kjvcounts/H19.json"), "H1961")!!
        assertEquals(76, k.total)
        assertTrue("partial: 1 in the file", k.partial)
        assertTrue(k.more)
        assertTrue(k.shown().size <= 12)
        assertTrue(k.shown().none { it.first in setOf("the", "of", "to", "and", "unto") })
        assertNull(WordStudy.parseKjvCount(res("kjvcounts/H19.json"), "H1999"))
    }

    @Test fun strongsAndRefs() {
        assertEquals("H0001", WordStudy.normS("H1"))
        assertEquals("H1697", WordStudy.normS("H1697G"))
        assertEquals("G0026", WordStudy.normS("g026"))
        assertEquals("", WordStudy.normS("x12"))
        assertEquals("H19.json", WordStudy.bucketFile("H1961"))
        assertEquals(StudyRef("Jhn", 3, 16), StudyRef.parse("John.3.16"))
        assertEquals(StudyRef("Luk", 11, 32), StudyRef.parse("Luk.11.32"))
        assertEquals("Luke 11:32", StudyRef.parse("Luk.11.32")!!.label(mapOf("Luk" to "Luke")))
        assertNull(StudyRef.parse("Gen"))
    }

    @Test fun lexiconLinksBecomeAppLinks() {
        val html = """<p><a class="ref" data-r="Exo.4.14">Exo.4:14</a> <a class="sref" data-s="H1">H1</a> <img src="x.png"> <a href="https://www.stepbible.org">S</a> <a href="javascript:x()">j</a></p>"""
        val out = LexHtml.prepare(html)
        assertTrue(out, out.contains("""<a href="rhw:r:Exo.4.14">"""))
        assertTrue(out, out.contains("""<a href="rhw:s:H0001">"""))
        assertTrue(out, out.contains("""<a href="https://www.stepbible.org">"""))
        assertFalse(out, out.contains("<img"))
        assertFalse(out, out.contains("javascript"))
    }

    private fun install(root: File, id: String, base: String, files: Map<String, String>) {
        val dir = File(root, id).apply { mkdirs() }
        val list = files.map { (p, t) -> val f = File(dir, p).apply { parentFile?.mkdirs(); writeText(t) }; PackFile(p, f.length(), sha256Hex(f)) }
        val json = list.joinToString(",", "[", "]") { """{"p":"${it.p}","b":${it.b},"h":"${it.h}"}""" }
        File(dir, "pack.json").writeText("""{"id":"$id","version":"${packVersion(list, base)}","base":"$base","files":$json}""")
        com.readinghisword.core.content.ContentEvents.packChanged(id)
    }

    @Test fun repositoryReadsInstalledPacksOnly() {
        val root = tmp.newFolder("content")
        val repo = WordStudyRepository(PackStore(root))
        assertFalse(repo.hasStudy("jonah"))
        assertNull(repo.chapter("jonah", 1))
        assertNull(repo.word("H1961"))
        install(root, "study-jonah", "/study/data/jonah/", mapOf("1.json" to res("jonah/1.json")))
        install(root, "words", "/study/data/words/", mapOf("H19.json" to res("words/H19.json")))
        assertTrue(repo.hasStudy("jonah"))
        assertEquals("H1961", repo.chapter("jonah", 1)!!.words(1).first().s)
        assertNull(repo.chapter("jonah", 2))
        assertEquals("הָיָה", repo.word("H1961")!!.lemma)
        assertNull(repo.word("H1962"))
        // KJV counts come from whichever pack carries /study/data/extra/kjvcounts/ (none in the feed yet).
        assertNull(repo.kjvCount("H1961"))
        install(root, "topics", "/study/data/", mapOf("extra/kjvcounts/H19.json" to res("kjvcounts/H19.json")))
        assertNotNull(repo.kjvCount("H1961"))
        assertNull(repo.audioFile("H1961"))
        install(root, "audio", "/study/", mapOf("audio/H1961.mp3" to "ID3"))
        assertEquals("H1961.mp3", repo.audioFile("H1961")!!.name)
    }
}
