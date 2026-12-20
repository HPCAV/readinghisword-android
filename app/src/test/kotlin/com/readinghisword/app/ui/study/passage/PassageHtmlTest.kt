package com.readinghisword.app.ui.study.passage

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Study HTML as native text: the outline's own list markers, and links that route in the app. */
class PassageHtmlTest {
    private fun links(s: androidx.compose.ui.text.AnnotatedString) =
        s.getLinkAnnotations(0, s.length).map { (it.item as LinkAnnotation.Clickable).tag to s.text.substring(it.start, it.end) }

    @Test fun paragraphsAndLinks() {
        val clicked = mutableListOf<String>()
        val s = PassageHtml.annotate(
            """<p>One who follows (<a class="ref" data-r="Gen.25.26">Gen. 25:26</a>; <a class="dict" data-d="esau">Esau</a>).</p><p>Second &amp; last.</p>""",
            Color.Blue,
        ) { clicked += it }
        assertEquals("One who follows (Gen. 25:26; Esau).\n\nSecond & last.", s.text)
        assertEquals(listOf("r:Gen.25.26" to "Gen. 25:26", "d:esau|" to "Esau"), links(s))
        (s.getLinkAnnotations(0, s.length).first().item as LinkAnnotation.Clickable).linkInteractionListener!!.onClick(
            s.getLinkAnnotations(0, s.length).first().item,
        )
        assertEquals(listOf("r:Gen.25.26"), clicked)
    }

    @Test fun outlineListsKeepTheirMarkers() {
        val html = """<ol><li value="1" style="list-style-type:decimal"><strong>Greetings </strong>(<em>Read</em> Jude 1:1–2)""" +
            """<ol><li value="1" style="list-style-type:lower-alpha"><u>From…</u> (v. 1a)<ol><li value="1" style="list-style-type:lower-roman">Jude</li>""" +
            """<li value="2" style="list-style-type:lower-roman">Servant of <a class="xref" href="https://readinghisword.com/study/?ref=Mark%206%3A3">Mark 6:3</a></li></ol></li></ol></li></ol>"""
        val s = PassageHtml.annotate(html, Color.Blue) {}
        assertEquals("1. Greetings (Read Jude 1:1–2)\na. From… (v. 1a)\ni. Jude\nii. Servant of Mark 6:3", s.text)
        assertEquals(listOf("q:Mark 6:3" to "Mark 6:3"), links(s))
        assertTrue(s.paragraphStyles.isNotEmpty())
    }

    @Test fun nothingRemoteOrScripted() {
        val s = PassageHtml.annotate("""<p>A<script>alert(1)</script><img src="https://x/y.png">B<style>p{}</style></p><a href="https://example.org">C</a>""", Color.Blue) {}
        assertEquals("AB\n\nC", s.text.trimEnd())
        assertEquals(emptyList<Pair<String, String>>(), links(s))
    }

    @Test fun markers() {
        assertEquals("•", PassageHtml.marker("disc", 1))
        assertEquals("c.", PassageHtml.marker("lower-alpha", 3))
        assertEquals("AA.", PassageHtml.marker("upper-alpha", 27))
        assertEquals("xiv.", PassageHtml.marker("lower-roman", 14))
        assertEquals("4.", PassageHtml.marker("decimal", 4))
    }
}
