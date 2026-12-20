package com.readinghisword.app.content.study

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dictionaries, Nave's topics, the harmony and teaching pictures, from real (trimmed) files. */
class PassageExtrasTest {
    @Test fun dictionaryEntriesAndLinks() {
        val e = PassageExtras.dictEntry(Fixtures.text("easton-j.json"), "jacob", "easton")!!
        assertEquals("Jacob", e.title)
        assertTrue(e.html.contains("""<a class="ref" data-r="Gen.25.26">"""))
        assertNull(PassageExtras.dictEntry(Fixtures.text("easton-j.json"), "nope", "easton"))
        assertEquals(mapOf("smith" to "jude-or-judas", "isbe" to "jude"), PassageExtras.aliases(Fixtures.text("alias.json"), "jude"))
        assertEquals(listOf(DictLink("Jude", "jude"), DictLink("James", "james")), PassageExtras.dictLinks(Fixtures.text("links-jude.json"), 1, 1))
        assertEquals(emptyList<DictLink>(), PassageExtras.dictLinks(Fixtures.text("links-jude.json"), 1, 2))
        assertEquals("easton/j.json", PassageExtras.dictFile("easton", "jacob", null))
        assertEquals("isbe/a2.json", PassageExtras.dictFile("isbe", "ark", """{"ar":"a2"}"""))
        assertEquals("isbe/z.json", PassageExtras.dictFile("isbe", "zion", """{"ar":"a2"}"""))
        assertEquals("a", PassageExtras.bucketOf("1-kings"))
    }

    @Test fun topics() {
        val on = PassageExtras.topicsOn(Fixtures.text("topics-byverse-jude.json"), 1, 1)
        assertTrue(on.toString(), "balaam" in on && on.first() == "adultery")
        val t = PassageExtras.topic(Fixtures.text("nave-b.json"), "balaam")!!
        assertEquals("Balaam", t.title)
        assertEquals(TopicItem("A prophet", listOf("Num.24.2-9", "2Pe.2.15", "2Pe.2.16"), false), t.items[3])
        assertEquals(listOf("aaron" to "Aaron"), PassageExtras.topicNames("""[["aaron","Aaron"]]""").toList())
    }

    @Test fun harmonyOfTheGospels() {
        val h = Fixtures.text("harmony.json")
        val beat = PassageExtras.harmony(h, "Mat", 5, 5)!!
        assertEquals("54", beat.n)
        assertEquals(listOf("Luk.6.20-26"), beat.parallels)
        // Matthew 5–7 as a whole: a verse no subsection lists still finds the section.
        assertEquals("54", PassageExtras.harmony(h, "Luk", 6, 18)!!.n)
        assertEquals(listOf("Mat.5.1-2"), PassageExtras.harmony(h, "Luk", 6, 18)!!.parallels)
        val word = PassageExtras.harmony(h, "Jhn", 1, 3)!!
        assertEquals("2", word.n)
        assertEquals(emptyList<String>(), word.parallels)
        assertNull(PassageExtras.harmony(h, "Gen", 1, 1))
        assertNull(PassageExtras.harmony(h, "Jhn", 21, 1))
    }

    @Test fun teachingPictures() {
        val t = Fixtures.text("images-genesis.json")
        val all = PassageExtras.images(t, 5, 0)
        assertTrue(all.isNotEmpty())
        assertEquals("images/thumbs/hurlbut-i-021b.jpg", all.first().thumb)
        assertEquals(all, PassageExtras.images(t, 5, 3))
        assertEquals(emptyList<StudyImage>(), PassageExtras.images(t, 2, 1))   // chapter 2's pictures are on verse 14
        assertEquals(2, PassageExtras.images(t, 2, 14).size)
        assertEquals(emptyList<StudyImage>(), PassageExtras.images(t, 40, 1))
    }
}
