package com.readinghisword.app.content.study

import com.readinghisword.core.ref.RefData
import com.readinghisword.core.ref.RefParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Links in study HTML route natively to the Bible screen. */
class PassageLinksTest {
    private val data = RefData.fromResource()
    private val parser = RefParser(data).apply { setLang("en") }
    private val en = data.booksFor("en")
    private val parseText: (String) -> RefTarget? = { t -> parser.parse(t, en).takeIf { it.ok }?.let { RefTarget(it.id!!, it.c1!!.toInt(), it.v1!!.toInt()) } }

    @Test fun siteRefLinks() {
        assertEquals("r:Zec.3.2", StudyLinks.linkFor("""<a class="ref" data-r="Zec.3.2">"""))
        assertEquals("r:Mat.13.55", StudyLinks.linkFor("""<a class="xref" href="https://readinghisword.com/study/?ref=Matthew%2013%3A55" data-r="Mat.13.55">"""))
        assertEquals(RefTarget("Zec", 3, 2), StudyLinks.target("r:Zec.3.2", parseText))
        assertEquals(RefTarget("Hos", 12, 2), StudyLinks.target("r:Hos.12.2-4", parseText))
        assertEquals(RefTarget("Mat", 7, 13), StudyLinks.target("r:Mat.7.13-8.1", parseText))
        assertEquals(RefTarget("Mat", 5, 0), StudyLinks.target("r:Mat.5-7", parseText))
        assertEquals(RefTarget("Luk", 6, 27), StudyLinks.target("r:Luk.6.27-30,Luk.6.32-36", parseText))
    }

    @Test fun outlineLinksByReference() {
        val tag = StudyLinks.linkFor("""<a href="https://readinghisword.com/study/?ref=Revelation%2012%3A10">""")
        assertEquals("q:Revelation 12:10", tag)
        assertEquals(RefTarget("Rev", 12, 10), StudyLinks.target(tag!!, parseText))
        assertEquals(RefTarget("Psa", 118, 22), StudyLinks.target("q:Psalms 118:22", parseText))
        assertEquals(RefTarget("2Ch", 20, 26), StudyLinks.target(StudyLinks.linkFor("""<a href='https://readinghisword.com/study/?ref=2%20Chronicles%2020%3A26'>""")!!, parseText))
    }

    @Test fun dictionaryAndOtherLinks() {
        assertEquals("d:jacob|", StudyLinks.linkFor("""<a class="dict" data-d="jacob">"""))
        assertEquals("d:jude|smith", StudyLinks.linkFor("""<a href="#" class="dict" data-d="jude" data-src="smith">"""))
        assertNull(StudyLinks.target("d:jacob|", parseText))
        // Anything else stays text: no network, no browser.
        assertNull(StudyLinks.linkFor("""<a href="https://example.org/?ref=John%203">"""))
        assertNull(StudyLinks.linkFor("""<a href="https://www.stepbible.org">"""))
        assertNull(StudyLinks.target("q:not a reference", parseText))
        assertNull(StudyRefs.parseDataR("Gen"))
    }

    @Test fun rangeLabels() {
        val n = mapOf("Hos" to "Hosea", "Mat" to "Matthew")
        assertEquals("Hosea 12:2–4", StudyRefs.label("Hos.12.2-4") { n.getValue(it) })
        assertEquals("Matthew 7:13–8:1", StudyRefs.label("Mat.7.13-8.1") { n.getValue(it) })
        assertEquals("Matthew 5–7", StudyRefs.label("Mat.5-7") { n.getValue(it) })
        assertEquals("Matthew 7:13–8:1", StudyRefs.label("Mat.7.13-Mat.8.1") { n.getValue(it) })
    }
}
