package com.readinghisword.app.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sermons-by-passage lists, read from real files of the site (study/data/sermons, Dec 20, 2026). */
class SermonIndexTest {
    private fun fixture(name: String) = javaClass.getResource("/sermons/$name")!!.readText()
    private val ruth by lazy { SermonIndex.parseBook(fixture("ruth.json")) }
    private val john by lazy { SermonIndex.parseBook(fixture("john-1-3.json")) }
    private val hi by lazy { SermonIndex.parseTranslated(fixture("hi.json")) }

    @Test
    fun parsesTheSiteFormat() {
        assertEquals(listOf(1, 2, 3), ruth.keys.sorted())
        val s = ruth.getValue(1).first()
        assertEquals("spurgeon-2680", s.id)
        assertEquals("Ruth Deciding for God", s.title)
        assertEquals("Ruth 1:16", s.ref)
        assertEquals(16, s.v1)
        assertEquals(16, s.v2)
        assertEquals("46", s.vol)   // a number in the file
        assertEquals("2680", s.no)
        assertEquals("C. H. Spurgeon", s.by)
        assertEquals("spurgeon", s.collection)
        assertNull(s.url)
        assertNull(s.lang)
        assertFalse(s.letter)
        assertEquals("No. 2680", s.number { "No. $it" })
        // A Spurgeon sermon the site still reads at CCEL, an Italian sermon, and the church fathers' letters.
        val all = ruth.values.flatten()
        assertTrue(all.first { it.id == "spurgeon-0522" }.url!!.startsWith("https://ccel.org/"))
        val it = all.first { it.id == "savonarola-0025" }
        assertEquals("it", it.lang)
        assertEquals("Rut 3:8", it.ref)
        assertEquals("Ruth 3:8", it.refEn)
        val letter = all.first { it.id == "gregory-1006" }
        assertTrue(letter.letter)
        assertEquals("Book I, Epistle VI", letter.number { "No. $it" })
        assertTrue(fixture("2-john.json").let { SermonIndex.parseBook(it) }.getValue(1).all { it.letter })
        assertTrue("spurgeon-0001" in hi)
    }

    @Test
    fun sermonsOnTheChosenVerseComeFirst() {
        val en = SermonIndex.forReader(john.getValue(3), "en", null)
        val g = SermonIndex.group(en, 16)
        assertEquals(listOf("chrysostom-1027", "maclaren-0928", "spurgeon-1850", "ryle-0515", "ryle-0705"), g.onVerse.map { it.id })
        assertTrue(g.anyOnVerse)
        assertTrue(g.onVerse.all { it.covers(16) })
        assertTrue(g.other.none { it.covers(16) })
        // Every English sermon is listed once, in the file's order within each group.
        assertEquals(en.size, g.onVerse.size + g.other.size + g.letters.size)
        assertEquals(en.filter { !it.covers(16) && !it.letter }.map { it.id }, g.other.map { it.id })
        // No verse chosen: the chapter in the file's order.
        val whole = SermonIndex.group(en, 0)
        assertTrue(whole.onVerse.isEmpty())
        assertFalse(whole.anyOnVerse)
        assertEquals(en.filter { !it.letter }.map { it.id }, whole.other.map { it.id })
    }

    @Test
    fun lettersApartAndWholeChapterOnEveryVerse() {
        val g = SermonIndex.group(SermonIndex.forReader(ruth.getValue(1), "en", null), 16)
        assertEquals(listOf("spurgeon-2680", "mcheyne-0138", "maclaren-0151"), g.onVerse.map { it.id })
        // Letters: those on 1:16 first (jerome-1026 is on the whole of Ruth 1, so on every verse), then the rest.
        assertEquals(listOf("jerome-1026", "jerome-1075", "gregory-1006", "gregory-1140", "gregory-1329", "jerome-1053"), g.letters.map { it.id })
        // Only letters on 2 John: the site lists them in their own box.
        val two = SermonIndex.group(SermonIndex.parseBook(fixture("2-john.json")).getValue(1), 10)
        assertTrue(two.onVerse.isEmpty() && two.other.isEmpty())
        assertEquals("athanasius-1037", two.letters.first().id)
    }

    @Test
    fun translationLanguagesComeFromTheIndexFiles() {
        // The sermons-index pack's paths (live feed, Dec 21, 2026): book lists, plus a list per translated language.
        val paths = listOf("acts.json", "amos.json", "ar.json", "es.json", "hi.json", "job.json", "ko.json", "ruth.json",
            "song-of-songs.json", "ta.json", "te.json", "1-john.json", "pack.json")
        assertEquals(listOf("ar", "es", "hi", "ko", "ta", "te"), SermonIndex.translationLangs(paths))
        // A language the site adds later needs no app change; English and odd names never count.
        assertEquals(listOf("pt", "zh-tw"), SermonIndex.translationLangs(listOf("pt.json", "zh-tw.json", "en.json", "index.html", "x/fr.json")))
    }

    @Test
    fun onlyTheReadersLanguage() {
        val ch3 = ruth.getValue(3)
        assertFalse(SermonIndex.forReader(ch3, "en", null).any { it.lang != null })
        assertEquals(listOf("savonarola-0025"), SermonIndex.forReader(ch3, "it", null).map { it.id })
        // Hindi readers: the English sermons translated into Hindi; Portugal reads as pt.
        val john3hi = SermonIndex.forReader(john.getValue(3), "hi", hi).map { it.id }
        assertEquals(listOf("spurgeon-0130", "wesley-0045", "chrysostom-1027", "ryle-0705", "spurgeon-0964"), john3hi)
        assertEquals("pt", SermonIndex.readerLang("pt-PT"))
        assertEquals("zh", SermonIndex.readerLang("zh-TW"))
        assertEquals(listOf("liangfa-0003", "liangfa-0006", "liangfa-0015"), SermonIndex.forReader(john.getValue(3), "zh-TW", null).map { it.id })
        // The app's option: everything.
        assertEquals(john.getValue(3).size, SermonIndex.forReader(john.getValue(3), "fr", null, allLanguages = true).size)
    }

    @Test
    fun whereEachSermonIs() {
        val all = ruth.values.flatten() + john.values.flatten()
        fun s(id: String) = all.first { it.id == id }
        assertEquals(SermonSource.Pack("sermons-by-spurgeon", "spurgeon-2680.html", "en", false), SermonIndex.source(s("spurgeon-2680"), "en", null))
        assertEquals(SermonSource.Web(s("spurgeon-0522").url!!), SermonIndex.source(s("spurgeon-0522"), "en", null))
        assertEquals(SermonSource.Pack("sermons-by-savonarola", "savonarola-0025.html", "it", false), SermonIndex.source(s("savonarola-0025"), "it", null))
        // A CCEL sermon translated into Hindi is in the Hindi pack; "Read in English" goes back to CCEL.
        assertEquals(SermonSource.Pack("sermons-hi", "spurgeon-0130.html", "hi", true), SermonIndex.source(s("spurgeon-0130"), "hi", hi))
        assertTrue(SermonIndex.source(s("spurgeon-0130"), "hi", hi, english = true) is SermonSource.Web)
        assertEquals(SermonSource.Pack("sermons-by-ryle", "ryle-0705.html", "en", false), SermonIndex.source(s("ryle-0705"), "hi", hi, english = true))
        assertEquals("sermons-by-ignatius-antioch", SermonPacks.collectionPack(Sermon("ignatius-antioch-0003", "", "", "", 0, 0, "", "", "", null, null, false).collection))
    }
}
