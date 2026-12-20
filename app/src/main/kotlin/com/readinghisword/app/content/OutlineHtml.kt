package com.readinghisword.app.content

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Dick's maps, charts and pictures, placed in an outline as the site places them (study/app.js, segmentOutline):
 * the feed's outline fragments come without figures, and `figures/data/dick-figures.json` maps each lesson URL
 * to `[{near, html}]`. A figure goes after the first `<li>` (its own text, without nested lists) or `<p>` (all its
 * text) in document order whose whitespace-normalized text contains `near`: inside the `<li>` before its
 * sub-list, or right after the `<p>`.
 *
 * A translated outline has the same block structure as the English one, so a figure goes in the translation
 * at the block with the same index as in the English outline, when both have as many blocks.
 *
 * A small, forgiving HTML reader is enough: the fragments are the site's own, generated HTML.
 */
object OutlineHtml {
    data class Figure(val near: String, val html: String)

    /** The figures of each lesson (key: lesson URL, `/lessons/…/`), from `dick-figures.json`. */
    fun parseFigures(text: String): Map<String, List<Figure>> {
        val root = Json.parseToJsonElement(text) as? JsonObject ?: return emptyMap()
        return root.mapValues { (_, v) ->
            (v as? JsonArray)?.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val near = (o["near"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                val html = (o["html"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                Figure(near, html)
            } ?: emptyList()
        }
    }

    /** [html] with [figures] in place. */
    fun placeFigures(html: String, figures: List<Figure>): String = place(html, null, figures).first

    /** The English outline and its translation, each with [figures] in place (the translation only when its blocks line up). */
    fun placeFigures(html: String, translated: String, figures: List<Figure>): Pair<String, String> {
        val (en, tr) = place(html, translated, figures)
        return en to (tr ?: translated)
    }

    private fun place(html: String, translated: String?, figures: List<Figure>): Pair<String, String?> {
        if (figures.isEmpty()) return html to translated
        val doc = parse(html)
        val blocks = blocks(doc)
        val trDoc = translated?.let { parse(it) }
        val trBlocks = trDoc?.let { blocks(it) }?.takeIf { it.size == blocks.size && blocks.isNotEmpty() }
        val candidates = doc.descendants().filter { it.name == "li" || it.name == "p" }.toList()
        val en = Inserts()
        val tr = Inserts()
        for (f in figures) {
            val near = normalize(f.near)
            if (near.isEmpty()) continue
            val best = candidates.firstOrNull { el ->
                val t = if (el.name == "li") el.ownText(html) else el.text(html)
                normalize(t, trim = false).contains(near)
            } ?: continue
            val fig = localFigure(f.html)
            en.add(best, html, fig)
            val i = blocks.indexOf(best)
            if (trBlocks != null && i >= 0) {
                val t = trBlocks[i]
                if (t.name == "li" || t.name == "p") tr.add(t, translated!!, fig)
            }
        }
        return en.apply(html) to translated?.let { if (trBlocks != null) tr.apply(it) else it }
    }

    /** Figures of the site's own folder are served from the figures pack (OutlineWebView, `/study/figures/`). */
    private fun localFigure(html: String) = html.replace("src=\"figures/", "src=\"/study/figures/")

    private class Inserts {
        private val at = sortedMapOf<Int, MutableList<String>>()

        fun add(el: Node, src: String, fig: String) {
            if (el.name == "li") {
                val sub = el.children.firstOrNull { it.name == "ol" || it.name == "ul" }
                at.getOrPut(sub?.start ?: el.innerEnd(src)) { mutableListOf() }.add(fig)
            } else {
                // insertBefore(nextSibling): a later figure after the same paragraph comes first.
                at.getOrPut(el.end) { mutableListOf() }.add(0, fig)
            }
        }

        fun apply(src: String): String {
            if (at.isEmpty()) return src
            val sb = StringBuilder(src.length + at.values.sumOf { l -> l.sumOf { it.length } })
            var pos = 0
            for ((offset, figs) in at) {
                sb.append(src, pos, offset)
                figs.forEach { sb.append(it) }
                pos = offset
            }
            sb.append(src, pos, src.length)
            return sb.toString()
        }
    }

    /** The site's block elements (`p,li,ol,ul,div,table,figure,blockquote,h1…h6`) in the article, in document order. */
    private val BLOCKS = setOf("p", "li", "ol", "ul", "div", "table", "figure", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6")

    private fun blocks(doc: Node): List<Node> {
        val article = doc.descendants().firstOrNull { it.name == "article" } ?: doc
        return article.descendants().filter { it.name in BLOCKS }.toList()
    }

    // ---- a minimal HTML tree: elements with offsets into the source, and text runs ----

    private val VOID = setOf("br", "img", "hr", "meta", "link", "input", "wbr", "source", "col", "area", "base", "embed", "track")

    /** An element: [start] is where its start tag begins, [contentStart] where its start tag ends, [endTagStart] where its end tag (or implicit end) begins, [end] after its end tag. */
    class Node(val name: String, val start: Int, val parent: Node?) {
        var contentStart = start
        var endTagStart = -1
        var end = -1
        val children = mutableListOf<Node>()
        val items = mutableListOf<Any>()                // child elements and text runs (source ranges), in order

        fun descendants(): Sequence<Node> = sequence {
            for (c in children) {
                yield(c)
                yieldAll(c.descendants())
            }
        }

        fun innerEnd(src: String) = if (endTagStart >= 0) endTagStart else src.length

        /** `textContent`. */
        fun text(src: String): String = buildString { appendText(this, src, skipSubLists = false) }

        /** The site's ownText(li): the text of everything but its direct sub-lists. */
        fun ownText(src: String): String = buildString { appendText(this, src, skipSubLists = true) }

        private fun appendText(sb: StringBuilder, src: String, skipSubLists: Boolean) {
            for (item in items) {
                when (item) {
                    is IntRange -> sb.append(decode(src.substring(item.first, item.last + 1)))
                    is Node -> if (!(skipSubLists && (item.name == "ol" || item.name == "ul"))) item.appendText(sb, src, false)
                }
            }
        }
    }

    fun parse(src: String): Node {
        val root = Node("#root", 0, null)
        var cur = root
        var i = 0
        fun text(from: Int, to: Int) {
            if (to > from) cur.items.add(from until to)
        }
        while (i < src.length) {
            val lt = src.indexOf('<', i)
            if (lt < 0) {
                text(i, src.length)
                break
            }
            text(i, lt)
            if (src.startsWith("<!--", lt)) {
                val e = src.indexOf("-->", lt + 4)
                i = if (e < 0) src.length else e + 3
                continue
            }
            val gt = tagEnd(src, lt)
            if (gt < 0) {
                text(lt, src.length)
                break
            }
            val tag = src.substring(lt + 1, gt)
            if (tag.startsWith("/")) {
                val name = tag.substring(1).trim().lowercase()
                // Close up to the matching open element (elements left open end here too).
                var n: Node? = cur
                while (n != null && n.name != name) n = n.parent
                if (n != null && n !== root) {
                    var c: Node = cur
                    while (c !== n) {
                        c.endTagStart = lt
                        c.end = lt
                        c = c.parent!!
                    }
                    n.endTagStart = lt
                    n.end = gt + 1
                    cur = n.parent!!
                }
            } else if (tag.startsWith("!") || tag.startsWith("?")) {
                // doctype or processing instruction: nothing
            } else {
                val name = tag.takeWhile { !it.isWhitespace() && it != '/' && it != '>' }.lowercase()
                if (name.isEmpty()) {
                    text(lt, gt + 1)
                } else {
                    val node = Node(name, lt, cur)
                    node.contentStart = gt + 1
                    cur.children += node
                    cur.items.add(node)
                    if (name in VOID || tag.endsWith("/")) {
                        node.endTagStart = gt + 1
                        node.end = gt + 1
                    } else {
                        cur = node
                    }
                }
            }
            i = gt + 1
        }
        var c: Node? = cur
        while (c != null && c !== root) {
            c.endTagStart = src.length
            c.end = src.length
            c = c.parent
        }
        return root
    }

    /** The `>` that ends the tag starting at [lt], skipping quoted attribute values. */
    private fun tagEnd(src: String, lt: Int): Int {
        var q = 0.toChar()
        var j = lt + 1
        while (j < src.length) {
            val ch = src[j]
            if (q != 0.toChar()) {
                if (ch == q) q = 0.toChar()
            } else if (ch == '"' || ch == '\'') {
                q = ch
            } else if (ch == '>') {
                return j
            }
            j++
        }
        return -1
    }

    private val ENTITY = Regex("&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z]+);")
    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00a0",
        "rsquo" to "\u2019", "lsquo" to "\u2018", "rdquo" to "\u201d", "ldquo" to "\u201c", "ndash" to "\u2013", "mdash" to "\u2014",
        "hellip" to "\u2026",
    )

    fun decode(s: String): String = if ('&' !in s) s else ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") || e.startsWith("#X") -> codePoint(e.substring(2).toIntOrNull(16))
            e.startsWith("#") -> codePoint(e.substring(1).toIntOrNull())
            else -> NAMED[e]
        } ?: m.value
    }

    private fun codePoint(c: Int?): String? = c?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }

    // JavaScript's \s: also no-break and other Unicode spaces.
    private val SPACES = Regex("[\\s\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]+")

    private fun normalize(s: String, trim: Boolean = true): String = s.replace(SPACES, " ").let { if (trim) it.trim() else it }
}
