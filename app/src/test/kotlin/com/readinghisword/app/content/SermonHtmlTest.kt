package com.readinghisword.app.content

import com.readinghisword.core.ref.RefData
import com.readinghisword.core.ref.RefParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

/** Sermon and bio pages as the app shows them, and where their links go (real pages of the site, Dec 20, 2026). */
class SermonHtmlTest {
    private fun fixture(name: String) = javaClass.getResource("/sermons/$name")!!.readText()
    private val parser = RefParser(RefData.fromResource()).apply { setLang("en") }
    private val books = RefData.fromResource().booksFor("en")
    private val slugs = books.associate { it.slug to it.id }

    private fun hrefs(html: String) = Regex("href=\"([^\"]*)\"").findAll(html).map { it.groupValues[1] }.toList()

    @Test
    fun articleWithoutTheSiteAround() {
        val page = fixture("sermon-spurgeon-2680.html")
        val a = SermonHtml.article(page)
        assertTrue(a.contains("class=\"sermon-body\""))
        assertTrue(a.contains("THIS was a very brave, outspoken confession of faith."))
        assertFalse(a.contains("masthead"))
        assertFalse(a.contains("class=\"crumbs\""))
        assertFalse(a.contains("<script"))
        assertFalse(a.contains("site-footer"))
        assertEquals("Ruth Deciding for God", SermonHtml.title(page))
        assertEquals("en", SermonHtml.pageLang(page))
        assertEquals("it", SermonHtml.pageLang(fixture("sermon-savonarola-0025.html")))
    }

    @Test
    fun scriptureLinksOpenTheBible() {
        // Every link in the sermon, resolved against the page's place as the WebView does.
        val base = URI(SermonHtml.sermonUrl("spurgeon-2680", "en", translated = false))
        val links = hrefs(SermonHtml.article(fixture("sermon-spurgeon-2680.html"))).map { SermonHtml.classify(base.resolve(it.replace(" ", "%20")).toString()) }
        val scripture = links.filterIsInstance<SermonLink.Scripture>()
        assertEquals(listOf(SermonLink.Scripture("ruth", 1, 16, null)), scripture)
        assertEquals(Triple("Rut", 1, 16), SermonHtml.resolve(scripture.single(), parser, books) { slugs[it] })
        // The pager: previous and next sermons open in the app; "All sermons" and the sources in the browser.
        assertTrue(SermonLink.Sermon("spurgeon-2679", null) in links)
        assertTrue(SermonLink.Sermon("spurgeon-2681", null) in links)
        assertTrue(SermonLink.External("https://archive.org/details/metropolitantabe0046chsp") in links)
        assertTrue(SermonLink.External("https://readinghisword.com/study/sermons/") in links)

        // The translated pages' "?ref=" links, read by the passage parser; the Italian sermon's hash link.
        val ref = SermonHtml.classify("https://${SermonHtml.APP_HOST}/study/?ref=Malachi%203:6") as SermonLink.Scripture
        assertEquals(SermonLink.Scripture(null, 0, 0, "Malachi 3:6"), ref)
        assertEquals(Triple("Mal", 3, 6), SermonHtml.resolve(ref, parser, books) { slugs[it] })
        val itBase = URI(SermonHtml.sermonUrl("savonarola-0025", "it", false))
        val itScripture = hrefs(SermonHtml.article(fixture("sermon-savonarola-0025.html"))).map { h -> SermonHtml.classify(itBase.resolve(h).toString()) }.filterIsInstance<SermonLink.Scripture>()
        assertEquals(Triple("Rut", 3, 8), SermonHtml.resolve(itScripture.single(), parser, books) { slugs[it] })
        // Ranges and chapters in the hash.
        assertEquals(SermonLink.Scripture("1-john", 3, 16, null), SermonHtml.scripture("#/1-john/3/16-18"))
        assertEquals(SermonLink.Scripture("psalms", 23, 0, null), SermonHtml.scripture("#/psalms/23"))
    }

    @Test
    fun translatedSermonsAndBios() {
        assertEquals(SermonLink.Sermon("spurgeon-0003", "hi"), SermonHtml.classify(URI(SermonHtml.sermonUrl("spurgeon-0001", "hi", true)).resolve("spurgeon-0003.html").toString()))
        val bio = URI(SermonHtml.bioUrl("preachers", "spurgeon", null))
        val links = hrefs(SermonHtml.article(fixture("preacher-spurgeon.html"))).map { SermonHtml.classify(bio.resolve(it).toString()) }
        assertTrue(SermonLink.Bio("preachers", "spurgeon", "de") in links)
        assertTrue(SermonLink.Bio("preachers", "spurgeon", "zh-tw") in links)
        assertEquals(SermonLink.Bio("preachers", "index", null), SermonHtml.classify("https://${SermonHtml.APP_HOST}/study/preachers/"))
        assertEquals(SermonLink.Bio("commentators", "index", "de"), SermonHtml.classify("https://readinghisword.com/study/commentators/de/"))
        assertTrue(links.any { it is SermonLink.External && it.url.startsWith("https://commons.wikimedia.org/") })
        // The portrait is a local file of the bios pack.
        assertTrue(SermonHtml.article(fixture("preacher-spurgeon.html")).contains("src=\"/study/preachers/spurgeon-portrait.jpg\""))
        assertEquals("Charles Haddon Spurgeon", SermonHtml.title(fixture("preacher-spurgeon.html")))
        assertEquals(SermonLink.None, SermonHtml.classify("javascript:alert(1)"))
        assertEquals(SermonLink.None, SermonHtml.classify("file:///etc/passwd"))
    }
}
