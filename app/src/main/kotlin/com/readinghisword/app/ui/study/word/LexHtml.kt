package com.readinghisword.app.ui.study.word

import androidx.compose.ui.graphics.Color
import com.readinghisword.app.content.study.WordStudy
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration

/**
 * Lexicon HTML (from the words pack) as styled text. Links the site handles itself become app links: `a.ref[data-r]`
 * (a Bible reference like `Exo.4.14`) → `rhw:r:Exo.4.14`, `a.sref[data-s]` (another Strong's number) → `rhw:s:H0001`.
 * Pictures (Gesenius page scans) are left out; https links stay as they are.
 */
object LexHtml {
    const val REF = "rhw:r:"
    const val WORD = "rhw:s:"

    private val img = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val aTag = Regex("<a\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val dataR = Regex("\\bdata-r\\s*=\\s*\"([^\"]+)\"")
    private val dataS = Regex("\\bdata-s\\s*=\\s*\"([^\"]+)\"")
    private val href = Regex("\\bhref\\s*=\\s*\"(https://[^\"]+)\"")
    private val unsafe = Regex("<(script|style|iframe|object|embed|form)\\b[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)

    /** The HTML with app links in place of the site's data attributes (exposed for tests). */
    fun prepare(html: String): String = html.replace(unsafe, "").replace(img, "").replace(aTag) { m ->
        val attrs = m.groupValues[1]
        val target = dataR.find(attrs)?.let { REF + it.groupValues[1] }
            ?: dataS.find(attrs)?.let { WORD + WordStudy.normS(it.groupValues[1]) }
            ?: href.find(attrs)?.groupValues?.get(1)
        if (target != null) "<a href=\"$target\">" else "<a>"
    }

    fun toAnnotated(html: String, linkColor: Color, onLink: (String) -> Unit): AnnotatedString = AnnotatedString.fromHtml(
        prepare(html),
        linkStyles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
        linkInteractionListener = LinkInteractionListener { link -> (link as? LinkAnnotation.Url)?.url?.let(onLink) },
    )
}
