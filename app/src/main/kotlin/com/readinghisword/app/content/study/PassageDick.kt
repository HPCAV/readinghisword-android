package com.readinghisword.app.content.study

import com.readinghisword.app.content.BibleBook
import com.readinghisword.app.content.Lesson
import com.readinghisword.app.content.OutlineHtml

/** A range of a lesson's passage ("Matthew 5:27–32, 19:1–12" is two). v1/v2 0: whole chapters. */
data class PassageRange(val b: String, val c1: Int, val v1: Int, val c2: Int, val v2: Int)

/** The verses a section of an outline is on. [weak]: guessed from the section before it (no reference of its own). v2 999: to the end. */
data class SectionRef(val book: BibleBook, val c1: Int, val v1: Int, val c2: Int, val v2: Int, val weak: Boolean = false) {
    val start: Int get() = c1 * 1000 + v1
    val end: Int get() = c2 * 1000 + v2

    /** The site's refLabel: "Jude 1:1–2", "Genesis 3:1–end", "Genesis 3" (weak). */
    fun label(name: String = book.name): String = when {
        weak -> "$name $c1"
        c1 == c2 -> "$name $c1:$v1" + when {
            v2 >= 999 -> "–end"
            v2 != 0 && v2 != v1 -> "–$v2"
            else -> ""
        }
        else -> "$name $c1:$v1–$c2:" + (if (v2 >= 999) "end" else "$v2")
    }
}

/**
 * One section of one of Dick's outlines: a top-level item or paragraph, with the verses it's on. [n]: its place in
 * the outline. [translated]: [html] is from the reader's language's outline (the verses are found from the English).
 */
data class DickSection(val ref: SectionRef, val html: String, val lesson: Lesson, val n: Int, val translated: Boolean = false)

/** The sections to show for a verse, and why: [how] NEAREST when none covers it and the nearest before it is shown. */
data class DickPick(val list: List<DickSection>, val how: How) {
    enum class How { COVERS, NEAREST, FIRST, NONE }
}

/**
 * "Dick Clark on this passage": the sections of his lesson outlines that cover the verses, as the website finds
 * them (study/app.js: parsePassage, lessonsForChapter, headingRef, segmentOutline, dickSections, pickDick).
 */
object DickClark {
    private val PREAMBLE = Regex("""^\s*(last\s+(time|week|weeks|few\s+weeks)|this\s+week|key\s+verses?)\b""", RegexOption.IGNORE_CASE)

    private fun normName(x: String) = x.lowercase().replace(Regex("[^a-z0-9]"), "")

    /** A book from a name or a prefix of one ("Gen", "1 John", "Song of Solomon", "Psalm"); English names. */
    fun findBook(tok: String, books: List<BibleBook>): BibleBook? {
        val n = normName(tok)
        if (n.length < 2) return null
        var hit: BibleBook? = null
        for (b in books) {
            val bn = normName(b.name)
            if (bn.isEmpty()) continue
            if (bn == n) return b
            if (bn.startsWith(n) && (hit == null || bn.length < normName(hit.name).length)) hit = b
        }
        if (hit == null && n == "songofsolomon") hit = books.firstOrNull { it.id == "Sng" }
        if (hit == null && n == "psalm") hit = books.firstOrNull { it.id == "Psa" }
        return hit
    }

    private val PART = Regex("""^((?:[1-3]\s*)?[A-Za-z][A-Za-z .]*?)?\s*(?:(\d+)(?::(\d+))?(?:\s*[–—-]\s*(\d+)(?::(\d+))?)?)?(?:\s+etc\.?)?\s*$""")

    /** "Gen 2–3", "1 John 1:5–2:2", "Matthew 5:27–32, 19:1–12", "1 Kings 8 & 2 Chronicles 6–7", "Obadiah". */
    fun parsePassage(p: String, books: List<BibleBook>): List<PassageRange> {
        val out = mutableListOf<PassageRange>()
        var book: BibleBook? = null
        for (part in p.split(Regex("""\s*(?:,|&|;)\s*"""))) {
            val m = PART.find(part.trim()) ?: continue
            val g = m.groups
            if (g[1] != null) book = findBook(g[1]!!.value, books) ?: continue
            val b = book ?: continue
            val c1 = g[2]?.value?.toInt() ?: if (b.chapters == 1 && g[1] != null) 1 else 0
            if (c1 == 0) continue
            val v1 = g[3]?.value?.toInt() ?: 0
            var c2 = c1
            var v2 = 0
            if (g[4] != null) {
                val x = g[4]!!.value.toInt()
                when {
                    g[5] != null -> { c2 = x; v2 = g[5]!!.value.toInt() }
                    v1 != 0 && x >= v1 -> v2 = x
                    else -> c2 = x
                }
            } else if (v1 != 0) v2 = v1
            if (c2 < c1) c2 = c1
            out += PassageRange(b.slug, c1, v1, c2, v2)
        }
        return out
    }

    /** Lessons whose passage covers chapter [c] of book [slug], oldest first. */
    fun lessonsForChapter(lessons: List<Lesson>, slug: String, c: Int, books: List<BibleBook>): List<Lesson> =
        lessons.filter { l -> parsePassage(l.passage, books).any { it.b == slug && it.c1 <= c && c <= it.c2 } }.sortedBy { it.date }

    private val HEAD_REF = Regex("""(?:\b((?:[1-3]\s*)?[A-Z][a-z]+(?:\s+of\s+[A-Z][a-z]+)?)\.?\s+)?(\d+):(\d+)(?:\s*[–—-]\s*(?:(\d+):)?(\d+))?""")
    private val READ_CH = Regex("""\bRead\s+((?:[1-3]\s*)?[A-Z][a-z]+)\s+(\d+)(?:\s*[–—-]\s*(\d+))?(?![\d:])""")
    private val SKIP_WORD = Regex("^(Read|See|Cf|Compare|Also)$", RegexOption.IGNORE_CASE)

    /** The first Scripture reference in a heading: "(Read John 1:6–8)", "(1:10–2:1)", "(Read 2 Samuel 13)". */
    fun headingRef(t: String, book: BibleBook?, books: List<BibleBook>): SectionRef? {
        for (m in HEAD_REF.findAll(t)) {
            val g = m.groups
            val named = g[1]?.value
            var b = named?.let { findBook(it, books) }
            if (named != null && b == null && !SKIP_WORD.matches(named)) continue
            b = b ?: book ?: continue
            val c1 = g[2]!!.value.toInt()
            val v1 = g[3]!!.value.toInt()
            var c2 = g[4]?.value?.toInt() ?: c1
            var v2 = g[5]?.value?.toInt() ?: v1
            if (g[4] == null && g[5] != null && g[5]!!.value.toInt() < v1) { c2 = g[5]!!.value.toInt(); v2 = 999 }
            return SectionRef(b, c1, v1, c2, v2)
        }
        READ_CH.find(t)?.let { m ->
            val b = findBook(m.groupValues[1], books) ?: return null
            val c1 = m.groupValues[2].toInt()
            return SectionRef(b, c1, 1, m.groupValues[3].ifEmpty { null }?.toInt() ?: c1, 999)
        }
        return null
    }

    private val VV = Regex("""\bvv?\.\s*(\d+)(?:\s*[–—-]\s*(\d+))?""")
    private val CLASS_CENTER = Regex("""\bclass\s*=\s*["'][^"']*\bcenter\b""")
    private val TYPE_ATTR = Regex("""\btype\s*=\s*["']([^"']*)["']""")

    private val BLOCKS = setOf("p", "li", "ol", "ul", "div", "table", "figure", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6")

    /**
     * [html]'s outline cut into sections, each with the verses it is on (study/app.js segmentOutline). With
     * [translated] (the same outline in the reader's language, block for block), sections show the translation.
     */
    fun segment(html: String, lesson: Lesson, books: List<BibleBook>, translated: String? = null): List<DickSection> {
        val root = OutlineHtml.parse(html)
        val art = root.descendants().firstOrNull { it.name == "article" } ?: return emptyList()
        val secs = mutableListOf<DickSection>()
        // English block -> translated block, when both have the same blocks (the site's tmap).
        val trMap: Map<OutlineHtml.Node, OutlineHtml.Node>? = translated?.let { tr ->
            val tart = OutlineHtml.parse(tr).let { r -> r.descendants().firstOrNull { it.name == "article" } ?: r }
            val eb = art.descendants().filter { it.name in BLOCKS }.toList()
            val tb = tart.descendants().filter { it.name in BLOCKS }.toList()
            if (eb.isNotEmpty() && eb.size == tb.size) eb.zip(tb).toMap() else null
        }
        val r0 = parsePassage(lesson.passage, books).firstOrNull()
        var book = r0?.let { r -> books.firstOrNull { it.slug == r.b } }
        var c = r0?.c1 ?: 1
        var prev: SectionRef? = null
        fun outer(n: OutlineHtml.Node, src: String = html) = src.substring(n.start, if (n.end >= 0) n.end else src.length)
        fun add(node: OutlineHtml.Node, header: String, wrap: String?) {
            val full = node.text(html).replace(Regex("\\s+"), " ")
            var ref = headingRef(header, book, books)
            if (ref == null) {
                val vs = VV.findAll(full).flatMap { m -> listOfNotNull(m.groupValues[1].toInt(), m.groupValues[2].ifEmpty { null }?.toInt()) }.toList()
                val b = book
                if (vs.isNotEmpty() && b != null) ref = SectionRef(b, c, vs.min(), c, vs.max())
            }
            if (ref == null) {
                val p = prev
                val b = book
                ref = when {
                    p != null -> SectionRef(p.book, p.c1, p.v1, p.c1, p.v1, weak = true)
                    b != null -> SectionRef(b, c, 1, c, 1, weak = true)
                    else -> return
                }
            }
            book = ref.book
            c = ref.c2
            prev = ref
            val tNode = trMap?.get(node)
            val body = if (tNode != null) outer(tNode, translated!!) else outer(node)
            secs += DickSection(ref, if (wrap != null) "<$wrap>$body</${wrap.substringBefore(' ')}>" else body, lesson, secs.size, tNode != null)
        }
        for (el in art.children) {
            val openTag = html.substring(el.start, el.contentStart)
            when (el.name) {
                "p" -> {
                    val t = el.text(html)
                    if (CLASS_CENTER.containsMatchIn(openTag) || t.isBlank()) continue
                    if (PREAMBLE.containsMatchIn(t)) continue
                    add(el, t, null)
                }
                "ol", "ul" -> {
                    val type = TYPE_ATTR.find(openTag)?.groupValues?.get(1)
                    for (li in el.children) {
                        if (li.name != "li") continue
                        val head = li.ownText(html).replace(Regex("\\s+"), " ").trim()
                        if (PREAMBLE.containsMatchIn(head)) continue
                        add(li, head, el.name + (type?.let { " type=\"$it\"" } ?: ""))
                    }
                }
                else -> if (el.text(html).isNotBlank() || el.descendants().any { it.name == "img" || it.name == "svg" }) add(el, el.text(html), null)
            }
        }
        return secs
    }

    /** The sections of [all] on chapter [c] of book [slug], in verse order (then lesson date, then outline order). */
    fun sectionsOn(all: List<DickSection>, slug: String, c: Int): List<DickSection> =
        all.filter { it.ref.book.slug == slug && it.ref.c1 <= c && c <= it.ref.c2 }
            .sortedWith(compareBy<DickSection>({ it.ref.start }, { it.lesson.date }, { it.n }))

    /** The sections for verse [v] of chapter [c] (study/app.js pickDick): those covering it, else the nearest before it, else the first. */
    fun pick(all: List<DickSection>, c: Int, v: Int): DickPick {
        val x = c * 1000 + v
        val cover = all.filter { !it.ref.weak && it.ref.v1 != 0 && it.ref.start <= x && x <= it.ref.end }
        if (cover.isNotEmpty()) return DickPick(cover, DickPick.How.COVERS)
        val before = all.filter { it.ref.start <= x }
        if (before.isNotEmpty()) {
            val top = before.maxOf { it.ref.start }
            return DickPick(before.filter { it.ref.start == top }, DickPick.How.NEAREST)
        }
        val first = all.minByOrNull { it.ref.start } ?: return DickPick(emptyList(), DickPick.How.NONE)
        return DickPick(listOf(first), DickPick.How.FIRST)
    }

    /** A lesson on this chapter whose sections are all on its other passage (parallel accounts: "2 Kings 16, 2 Chronicles 28"). */
    fun parallelLessons(perLesson: Map<Lesson, List<DickSection>>, inHere: List<DickSection>): List<Pair<Lesson, List<DickSection>>> {
        val have = inHere.map { it.lesson.id }.toSet()
        return perLesson.filter { (l, s) -> l.id !in have && s.isNotEmpty() }.map { it.key to it.value }
    }
}
