package com.readinghisword.app.ui.study.passage

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.readinghisword.app.content.OutlineHtml
import com.readinghisword.app.content.study.StudyLinks

/**
 * Study HTML (commentaries, dictionary entries, Dick's outline sections) as native text: paragraphs, lists with
 * the outline's own markers (list-style-type and value, as the site shows them), bold/italic/underline, and links
 * the app routes itself ([StudyLinks] tags passed to [onLink]). Scripts, styles, pictures and anything remote are
 * left out, so nothing is ever fetched.
 */
object PassageHtml {
    private val SKIP = setOf("script", "style", "svg", "img", "iframe", "object", "embed", "form", "head", "title", "button", "input", "select", "textarea")
    private val BLOCK = setOf("p", "div", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "article", "section", "figure", "figcaption", "table", "tr", "hr", "dl", "dt", "dd", "pre")
    private val STYLE_TYPE = Regex("""list-style-type\s*:\s*([a-z-]+)""")
    private val TYPE_ATTR = Regex("""\btype\s*=\s*["']?([a-zA-Z0-9])""")
    private val VALUE_ATTR = Regex("""\bvalue\s*=\s*["']?(\d+)""")
    private val WS = Regex("[\\s\\u00a0]+")

    fun annotate(html: String, linkColor: Color, onLink: (String) -> Unit): AnnotatedString =
        Builder(html, linkColor, onLink).build()

    /** A list item's marker: "1. ", "a. ", "iv. ", "• ". */
    fun marker(type: String, n: Int): String = when (type) {
        "disc", "" -> "•"
        "circle" -> "◦"
        "square" -> "▪"
        "none" -> ""
        "lower-alpha", "lower-latin", "a" -> alpha(n) + "."
        "upper-alpha", "upper-latin", "A" -> alpha(n).uppercase() + "."
        "lower-roman", "i" -> roman(n) + "."
        "upper-roman", "I" -> roman(n).uppercase() + "."
        else -> "$n."
    }

    private fun alpha(n: Int): String {
        var x = n
        val sb = StringBuilder()
        while (x > 0) {
            val r = (x - 1) % 26
            sb.insert(0, 'a' + r)
            x = (x - 1) / 26
        }
        return sb.toString().ifEmpty { "$n" }
    }

    private fun roman(n: Int): String {
        if (n <= 0 || n > 3999) return "$n"
        val v = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val s = arrayOf("m", "cm", "d", "cd", "c", "xc", "l", "xl", "x", "ix", "v", "iv", "i")
        var x = n
        return buildString { for (i in v.indices) while (x >= v[i]) { append(s[i]); x -= v[i] } }
    }

    private class Builder(val src: String, val linkColor: Color, val onLink: (String) -> Unit) {
        val out = AnnotatedString.Builder()
        var paraStart = 0
        var paraDepth = 0
        var pendingSpace = false
        var blankBefore = false

        fun build(): AnnotatedString {
            val root = OutlineHtml.parse(src)
            walk(root, depth = 0, inList = false)
            endPara()
            // Drop the final newlines.
            val s = out.toAnnotatedString()
            return s.subSequence(0, s.text.trimEnd('\n').length)
        }

        var last = '\n'

        fun app(s: String) {
            if (s.isEmpty()) return
            out.append(s)
            last = s.last()
        }

        fun openTag(n: OutlineHtml.Node) = src.substring(n.start, n.contentStart)

        fun text(t: String) {
            val s = WS.replace(OutlineHtml.decode(t), " ")
            if (s.isEmpty()) return
            val atStart = out.length == paraStart
            val trimmed = if (atStart || last == ' ' || last == '\n') s.trimStart() else s
            if (trimmed.isEmpty()) return
            if (pendingSpace && !atStart) app(" ")
            pendingSpace = trimmed.endsWith(' ')
            app(if (pendingSpace) trimmed.trimEnd() else trimmed)
        }

        /** Ends the current paragraph (if it has text) and starts a new one at list depth [depth]. */
        fun endPara(depth: Int = paraDepth, blank: Boolean = false) {
            pendingSpace = false
            if (out.length > paraStart) {
                app("\n")
                if (paraDepth > 0) {
                    val indent = (paraDepth - 1) * 16 + 4
                    out.addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = indent.sp, restLine = (indent + 16).sp)), paraStart, out.length)
                }
                if (blank || blankBefore) {
                    app("\n")
                }
                paraStart = out.length
            }
            blankBefore = false
            paraDepth = depth
        }

        fun walk(n: OutlineHtml.Node, depth: Int, inList: Boolean) {
            var counter = 0
            val listType = when (n.name) {
                "ol" -> TYPE_ATTR.find(openTag(n))?.groupValues?.get(1) ?: "decimal"
                "ul" -> "disc"
                else -> ""
            }
            for (item in n.items) {
                when (item) {
                    is IntRange -> text(src.substring(item.first, item.last + 1))
                    is OutlineHtml.Node -> {
                        val c = item
                        if (c.name in SKIP) continue
                        when (c.name) {
                            "br" -> { app("\n"); pendingSpace = false }
                            "ol", "ul" -> {
                                endPara(depth + 1)
                                walk(c, depth + 1, inList = true)
                                endPara(depth, blank = !inList)
                            }
                            "li" -> {
                                val tag = openTag(c)
                                counter = VALUE_ATTR.find(tag)?.groupValues?.get(1)?.toInt() ?: (counter + 1)
                                val type = STYLE_TYPE.find(tag)?.groupValues?.get(1) ?: listType
                                endPara(depth.coerceAtLeast(1))
                                val m = marker(type, counter)
                                if (m.isNotEmpty()) {
                                    val s = out.length
                                    app("$m ")
                                    out.addStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = linkColor), s, s + m.length)
                                }
                                walk(c, depth.coerceAtLeast(1), inList = true)
                                endPara(depth.coerceAtLeast(1))
                            }
                            in BLOCK -> {
                                endPara(depth)
                                val s = out.length
                                if (c.name == "hr") continue
                                walk(c, depth, inList)
                                when (c.name) {
                                    "h1", "h2", "h3", "h4", "h5", "h6" -> out.addStyle(SpanStyle(fontWeight = FontWeight.Bold), s, out.length)
                                    "figcaption", "blockquote" -> out.addStyle(SpanStyle(fontStyle = FontStyle.Italic), s, out.length)
                                    "td", "th" -> {}
                                }
                                endPara(depth, blank = !inList && c.name in setOf("p", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6"))
                            }
                            "td", "th" -> {
                                walk(c, depth, inList)
                                app("  ")
                            }
                            else -> inline(c, depth, inList)
                        }
                    }
                }
            }
        }

        fun inline(c: OutlineHtml.Node, depth: Int, inList: Boolean) {
            val s = out.length
            if (pendingSpace && out.length > paraStart) { app(" "); pendingSpace = false }
            val start = out.length
            walk(c, depth, inList)
            val end = out.length
            if (end <= start) return
            when (c.name) {
                "b", "strong" -> out.addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                "i", "em", "cite", "var" -> out.addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
                "u", "ins" -> out.addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, end)
                "sup" -> out.addStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.7.em), start, end)
                "sub" -> out.addStyle(SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.7.em), start, end)
                "small" -> out.addStyle(SpanStyle(fontSize = 0.85.em), start, end)
                "a" -> StudyLinks.linkFor(openTag(c))?.let { tag ->
                    out.addLink(
                        LinkAnnotation.Clickable(
                            tag,
                            TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                        ) { onLink(tag) },
                        start,
                        end,
                    )
                }
            }
        }
    }
}
