package com.readinghisword.app.content

import org.junit.Assert.assertEquals
import org.junit.Test

/** Figures placed as the site places them (study/app.js segmentOutline); checked against all 51 lessons with figures on the live site. */
class OutlineHtmlTest {
    private val fig1 = OutlineHtml.Figure("Assyrian King  Tiglath-Pileser", "<figure><img src=\"figures/map.svg\"></figure>")
    private val fig2 = OutlineHtml.Figure("Key verse", "<figure><img src=\"https://example.org/a.jpg\"></figure>")

    private val en = """<article class="card outline" id="outline" data-id="x"><p class="center"><strong>Title</strong></p>""" +
        """<ol><li value="1">During Pekah&rsquo;s reign, Assyrian King&nbsp;Tiglath-Pileser came<ol><li>sub</li></ol></li>""" +
        """<li value="2">Other <a class="xref" href="https://readinghisword.com/study/?ref=Gen%201%3A1">Gen 1:1</a></li></ol>""" +
        """<p>Key verse: “In the beginning”</p></article>""" + "\n"

    @Test fun placesInsideTheItemBeforeItsSubListAndAfterAParagraph() {
        val out = OutlineHtml.placeFigures(en, listOf(fig1, fig2))
        assertEquals(
            en.replace("came<ol>", "came<figure><img src=\"/study/figures/map.svg\"></figure><ol>")
                .replace("”</p>", "”</p><figure><img src=\"https://example.org/a.jpg\"></figure>"),
            out,
        )
    }

    @Test fun anItemsOwnTextLeavesOutItsSubLists() {
        // "sub" is only in the nested item, so the figure goes there (at the end of the inner <li>).
        val out = OutlineHtml.placeFigures(en, listOf(OutlineHtml.Figure("sub", "<figure>F</figure>")))
        assertEquals(en.replace("<li>sub</li>", "<li>sub<figure>F</figure></li>"), out)
    }

    @Test fun noMatchLeavesTheOutlineAlone() {
        assertEquals(en, OutlineHtml.placeFigures(en, listOf(OutlineHtml.Figure("not there", "<figure>F</figure>"))))
        assertEquals(en, OutlineHtml.placeFigures(en, emptyList()))
    }

    @Test fun translationGetsTheFigureAtTheSameBlock() {
        val tr = """<article class="card outline" id="outline"><p class="center"><strong>Título</strong></p>""" +
            """<ol><li value="1">Durante el reinado de Peka, vino el rey asirio<br/><ol><li>sub</li></ol></li>""" +
            """<li value="2">Otro</li></ol><p>Versículo clave</p></article>"""
        val (e, t) = OutlineHtml.placeFigures(en, tr, listOf(fig1))
        assertEquals(OutlineHtml.placeFigures(en, listOf(fig1)), e)
        assertEquals(tr.replace("asirio<br/><ol>", "asirio<br/><figure><img src=\"/study/figures/map.svg\"></figure><ol>"), t)
        // Blocks that don't line up: the translation is shown without figures.
        val (_, t2) = OutlineHtml.placeFigures(en, "<article><p>Solo</p></article>", listOf(fig1))
        assertEquals("<article><p>Solo</p></article>", t2)
    }

    @Test fun decodesEntities() {
        assertEquals("a & b ’ \u00a0 é", OutlineHtml.decode("a &amp; b &rsquo; &nbsp; &#233;"))
        assertEquals("&bogus; &#99999999;", OutlineHtml.decode("&bogus; &#99999999;"))
    }
}
