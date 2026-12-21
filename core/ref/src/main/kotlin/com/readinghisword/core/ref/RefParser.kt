package com.readinghisword.core.ref

import java.text.Normalizer

/**
 * The answer to [RefParser.parse]. On success [ok] is true and the passage fields are set; otherwise
 * [msg] explains the problem, with [options] (books to choose from) and [suggest] (a passage to try).
 * Mirrors the object ref.js returns. Verse 999 means "to the end of the chapter".
 */
data class ParseResult(
    val ok: Boolean,
    val id: String? = null,
    val slug: String? = null,
    val name: String? = null,
    val mode: String? = null,
    val c1: Long? = null,
    val v1: Long? = null,
    val c2: Long? = null,
    val v2: Long? = null,
    val label: String? = null,
    val hash: String? = null,
    val msg: String? = null,
    val options: List<String>? = null,
    val suggest: String? = null,
) {
    companion object {
        const val MODE_CHAPTER = "chapter"
        const val MODE_VERSE = "verse"
        const val MODE_RANGE = "range"
    }
}

/** A type-ahead suggestion. */
data class BookSuggestion(val id: String, val name: String, val slug: String, val chapters: Int)

/**
 * Passage reference parser: a faithful port of the website's `study/ref.js` (CC0). It accepts every
 * language's book names at once, in any script, and the forms ref.js documents ("1 Jn 3:16-18",
 * "Joh 3,16", "约翰福音 3:16", "يوحنا ٣:١٦", "41:37-", …).
 *
 * Behavior must stay identical to ref.js: core/ref's golden test runs ref.js's own answers for
 * thousands of inputs (tools/make-ref-golden.mjs). Change ref.js first, regenerate, then port.
 *
 * Not thread-safe while [setLang] or [setPsalm] are being called; parse and suggest are read-only.
 */
class RefParser(data: RefData = RefData.fromResource()) {

    private class Group(val ids: List<String>, val names: MutableList<String>)
    private class Index(
        val byId: Map<String, Book>,
        val plain: LinkedHashMap<String, String>,
        val numbered: LinkedHashMap<String, String>,
    )
    private class Split(val num: Int, val words: String, val rest: String)
    private class Range(var mode: String, var c1: Long, var v1: Long, var c2: Long, var v2: Long, val chapters: Boolean = false)
    private class Found(val book: Book? = null, val ambiguous: List<Book>? = null)

    private val aliases = LinkedHashMap<String, MutableList<String>>()
    private val numbered: List<Group>
    private val numWords: Map<String, Int> = data.numWords
    private val stems: List<String> = data.stems
    private val cjk = HashMap<String, String>()
    private val cjkSuffix = data.cjkSuffix
    private val own = HashMap<String, LinkedHashMap<String, String>>()

    private var lang = "en"
    private var psalm = "Psalm"
    private var index: Index? = null
    private var indexFor: List<Book>? = null

    init {
        data.aliases.forEach { (id, list) -> aliases[id] = list.toMutableList() }
        numbered = data.numbered.map { (ids, names) -> Group(ids, names.toMutableList()) }
        data.aliasesEs.forEach { (id, list) ->
            val target = aliases.getOrPut(id) { mutableListOf() }
            list.forEach { a -> if (a !in target) target.add(a) }
        }
        data.numberedEs.forEachIndexed { i, names ->
            names.forEach { n -> if (n !in numbered[i].names) numbered[i].names.add(n) }
        }
        data.packs.forEach { addAliases(it.aliases, it.numbered, it.code) }
    }

    /** The interface language: its own numbered book names win ("1 Цар" is 1 Samuel in Russian, 1 Kings in Ukrainian). */
    fun setLang(code: String?) {
        lang = if (code.isNullOrEmpty()) "en" else code
    }

    /** The word for one psalm in the interface language, used in labels ("Psalm 23", "Salmo 23"). */
    fun setPsalm(p: String?) {
        psalm = if (p.isNullOrEmpty()) "Psalm" else p
        index = null
        indexFor = null
    }

    fun displayName(b: Book): String = if (b.id == "Psa") psalm else b.name

    // ---- text folding --------------------------------------------------------------------------

    private fun build(books: List<Book>): Index {
        val cached = index
        if (cached != null && indexFor === books) return cached
        val byId = LinkedHashMap<String, Book>()
        books.forEach { byId[it.id] = it }
        val plain = LinkedHashMap<String, String>()
        val num = LinkedHashMap<String, String>()
        aliases.forEach { (id, list) -> if (byId.containsKey(id)) list.forEach { plain[it] = id } }
        numbered.forEach { g ->
            g.names.forEach { n -> g.ids.forEachIndexed { i, id -> if (byId.containsKey(id)) num["${i + 1}$n"] = id } }
        }
        // Every full name, without spaces, is accepted too; abbreviations already claimed win.
        books.forEach { b ->
            listOf(b.name, b.en).forEach { nm ->
                val k = key(nm)
                if (k.isEmpty()) return@forEach
                if (k[0] in '0'..'9') {
                    if (!num.containsKey(k)) num[k] = b.id
                } else if (!plain.containsKey(k)) plain[k] = b.id
            }
        }
        return Index(byId, plain, num).also { index = it; indexFor = books }
    }

    private fun splitInput(text: String): Split? {
        var s = fold(text).lowercase(java.util.Locale.ROOT)
        s = ORDINAL_MARK.replace(s, "$1")
        s = NAME_HYPHEN.replace(s, "$1")
        s = DASHES.replace(s, "-")
        s = TO_WORDS.replace(s, "$1-$2")
        s = jsTrim(WS_RUN.replace(s, " "))
        val m = SPLIT.find(s) ?: return null
        var num = m.groupValues[1]
        var words = m.groupValues[2]
        val rest = jsTrim(m.groupValues[3])
        // Roman "i"/"ii"/"iii" only count as a number when separated from the name ("I John", not "Isaiah").
        if (num.isNotEmpty() && num.all { it == 'i' } && !ROMAN_SEP.containsMatchIn(s)) {
            words = num + words
            num = ""
        }
        return Split(if (num.isEmpty()) 0 else numWords[num] ?: 0, key(words), rest)
    }

    private fun findBook(num: Int, words: String, books: List<Book>): Found? {
        val ix = build(books)
        if (num != 0) {
            val nw = "$num$words"
            val o = own[lang]
            val ownId = o?.get(nw)?.takeIf { ix.byId.containsKey(it) }
            val id = ownId ?: ix.numbered[nw] ?: ix.plain[nw]
            if (id != null) return Found(book = ix.byId[id])
            val cands = books.filter { key(it.name).startsWith(nw) }
            if (cands.size == 1) return Found(book = cands[0])
            if (cands.size > 1) return Found(ambiguous = cands)
            return null
        }
        ix.plain[words]?.let { return Found(book = ix.byId[it]) }
        // A numbered book named without its number: "Samuel" → 1 or 2 Samuel? ("John" is the Gospel, in plain.)
        val groups = numbered.filter { words in it.names }
        if (groups.isNotEmpty()) return Found(ambiguous = groups[0].ids.mapNotNull { ix.byId[it] })
        if (words.length >= 2) {
            val pre = books.filter { !startsWithDigit(it.name) && key(it.name).startsWith(words) }
            if (pre.size == 1) return Found(book = pre[0])
            if (pre.size > 1) return Found(ambiguous = pre)
            val anyAlias = ix.plain.keys.filter { it.startsWith(words) }.map { ix.plain.getValue(it) }.distinct()
            if (anyAlias.size == 1) return Found(book = ix.byId[anyAlias[0]])
        }
        return null
    }

    private fun label(b: Book, mode: String, c1: Long, v1: Long, c2: Long, v2: Long): String {
        val n = displayName(b)
        return when (mode) {
            ParseResult.MODE_CHAPTER -> "$n $c1"
            ParseResult.MODE_VERSE -> "$n $c1:$v1"
            else -> "$n $c1:$v1–" + (if (c2 != c1) "$c2:" else "") + (if (v2 >= 999) "end" else v2.toString())
        }
    }

    private fun parseCJK(raw: String, books: List<Book>): ParseResult? {
        var s = buildString { raw.forEach { append(if (it in '０'..'９') (it - 0xFEE0) else it) } }
        s = s.replace(Regex("[：﹕]"), ":").replace(Regex("[，、]"), ",").replace(Regex("[－—–～~至到]"), "-")
        s = WS_RUN.replace(s, "")
        s = Regex("(\\d+)章(\\d+)节?").replace(s, "$1:$2")
        s = Regex("(\\d+)[章篇]").replace(s, "$1")
        s = Regex("(\\d+)节").replace(s, "$1")
        val m = Regex("^([^\\d]+?)(\\d.*)?$", RegexOption.DOT_MATCHES_ALL).find(s) ?: return null
        val name = m.groupValues[1]
        val id = cjk[name] ?: cjk[name.replace(Regex("[书書篇記记]$"), "")]
            ?: return ParseResult(ok = false, msg = "“$raw” isn’t a book name I know.")
        val b = books.firstOrNull { it.id == id } ?: return null
        val g = numbered.firstOrNull { id in it.ids && it.names.isNotEmpty() }
        val en = if (g != null && g.ids.size < 5) {
            "${g.ids.indexOf(id) + 1} ${g.names[0]}"
        } else {
            val list = aliases[id]
            if (list != null) list.firstOrNull() ?: "undefined" else (b.en ?: b.name)
        }
        val tail = m.groupValues[2]
        return parse(en + (if (tail.isNotEmpty()) " $tail" else ""), books)
    }

    /** Parses a passage typed in any language, like ref.js's `parse(text, books)`. */
    fun parse(text: String?, books: List<Book>): ParseResult {
        var raw = jsTrim(text ?: "")
        raw = buildString {
            raw.forEach { ch ->
                append(
                    when (ch) {
                        in '\u0966'..'\u096F' -> '0' + (ch - '\u0966')
                        in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                        in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                        in '\u09E6'..'\u09EF' -> '0' + (ch - '\u09E6') // Bengali digits
                        in '\u1040'..'\u1049' -> '0' + (ch - '\u1040') // Myanmar digits
                        '\u060C' -> ','
                        '\u061B' -> ';'
                        else -> ch
                    },
                )
            }
        }
        raw = UYGHUR_NUM.replaceFirst(raw, "$2 $1")
        raw = NUM_DASH.replaceFirst(raw, "$1 ")
        if (CJK_RE.containsMatchIn(raw)) parseCJK(raw, books)?.let { return it }
        if (HANGUL.containsMatchIn(raw)) {
            raw = Regex("(\\d+)$WS*장$WS*(\\d+)$WS*절?").replace(raw, "$1:$2")
            raw = Regex("(\\d+)$WS*[장편]").replace(raw, "$1")
            raw = Regex("(\\d+)$WS*절").replace(raw, "$1")
            raw = raw.replace(Regex("[~～]"), "-")
            Regex("요한$WS*([123])$WS*서").find(raw)?.let {
                raw = raw.replaceRange(it.range, "요한" + "일이삼"[it.groupValues[1].toInt() - 1] + "서")
            }
        }
        raw = PT_JOB.replaceFirst(raw, "Job")   // Portuguese "Jó" = Job; "Jo" = João (John)
        if (raw.isEmpty()) return ParseResult(ok = false, msg = "Type a passage, like John 3:16.")
        val p = splitInput(raw)
        if (p == null || p.words.isEmpty()) return ParseResult(ok = false, msg = "Start with a book name, like John 3:16 or Gen 1.")
        val f = findBook(p.num, p.words, books)
            ?: return ParseResult(ok = false, msg = "“$raw” isn’t a book name I know.")
        f.ambiguous?.let { amb ->
            return ParseResult(ok = false, msg = "Which book did you mean:", options = amb.map { it.name }, suggest = amb[0].name + " 1")
        }
        val b = f.book!!
        var rest = p.rest
        val one = b.chapters == 1
        var r: Range? = Range(ParseResult.MODE_CHAPTER, 1, 0, 1, 0)
        if (rest.isNotEmpty()) {
            // A trailing dash means "to the end of the chapter": 41:37- → 41:37 through the last verse.
            val open = OPEN_RANGE.find(rest)
            rest = when {
                open != null -> open.groupValues[1] + ":" + open.groupValues[2] + "-999"
                one && ONE_OPEN.containsMatchIn(rest) -> "1:" + jsParseInt(rest) + "-999"
                else -> CHAPTER_DASH.replaceFirst(rest, "$1")
            }
            val m = REST.find(rest)
                ?: return ParseResult(
                    ok = false,
                    msg = "I couldn’t read “$rest”. Try a form like 3, 3:16 or 3:16–18.",
                    suggest = label(b, ParseResult.MODE_CHAPTER, 1, 0, 0, 0),
                )
            val g = m.groupValues
            var a = g[1].toBigNum()
            var v = if (g[2].isNotEmpty()) g[2].toBigNum() else if (g[3].isNotEmpty()) g[3].toBigNum() else 0L
            val e1 = if (g[4].isNotEmpty()) g[4].toBigNum() else 0L
            val e2 = if (g[5].isNotEmpty()) g[5].toBigNum() else 0L
            if (one && v == 0L) {   // Jude 5, Jude 5-7: verses of the only chapter
                if (a == 1L && e1 == 0L) r = Range(ParseResult.MODE_CHAPTER, 1, 0, 1, 0)
                else { v = a; a = 1; r = null }
            }
            r = if (r == null || v != 0L) {
                if (v == 0L) v = 1
                when {
                    e1 != 0L && e2 != 0L -> Range(ParseResult.MODE_RANGE, a, v, e1, e2)
                    e1 != 0L -> Range(ParseResult.MODE_RANGE, a, v, a, e1)
                    else -> Range(ParseResult.MODE_VERSE, a, v, a, v)
                }
            } else if (e1 != 0L) {
                if (e1 == a) Range(ParseResult.MODE_CHAPTER, a, 0, a, 0)
                else Range(ParseResult.MODE_RANGE, a, 1, e1, 999, chapters = true)
            } else Range(ParseResult.MODE_CHAPTER, a, 0, a, 0)
        }
        val rr = r!!
        val nm = displayName(b)
        if (rr.c1 < 1 || rr.v1 < 0) return ParseResult(ok = false, msg = "Chapters and verses start at 1.", suggest = "$nm 1")
        if (rr.c1 > b.chapters) {
            return ParseResult(
                ok = false,
                msg = b.name + (if (b.chapters == 1) " has only one chapter." else " has ${b.chapters} chapters."),
                suggest = "$nm ${b.chapters}",
            )
        }
        if (rr.mode == ParseResult.MODE_RANGE) {
            if (rr.c2 > b.chapters) { rr.c2 = b.chapters.toLong(); rr.v2 = 999 }
            if (rr.c2 < rr.c1 || (rr.c2 == rr.c1 && rr.v2 < rr.v1)) {
                return ParseResult(
                    ok = false,
                    msg = "That range ends before it starts.",
                    suggest = label(b, ParseResult.MODE_VERSE, rr.c1, rr.v1, 0, 0),
                )
            }
            if (rr.c2 == rr.c1 && rr.v2 == rr.v1) rr.mode = ParseResult.MODE_VERSE
            if (rr.c2 - rr.c1 > 2) {
                return ParseResult(
                    ok = false,
                    msg = "Ranges can cover up to three chapters. To read more, go chapter by chapter.",
                    suggest = "$nm ${rr.c1}",
                )
            }
        }
        if (rr.mode == ParseResult.MODE_CHAPTER) rr.c2 = rr.c1
        val lbl = if (rr.chapters) "$nm ${rr.c1}–${rr.c2}" else label(b, rr.mode, rr.c1, rr.v1, rr.c2, rr.v2)
        return ParseResult(
            ok = true, id = b.id, slug = b.slug, name = b.name, mode = rr.mode,
            c1 = rr.c1, v1 = rr.v1, c2 = rr.c2, v2 = rr.v2, label = lbl,
            hash = hash(b.slug, rr.mode, rr.c1, rr.v1, rr.c2, rr.v2),
        )
    }

    /** The study page's address fragment for a result: `#/john/3/16`. */
    fun hash(r: ParseResult): String? =
        if (!r.ok) null else hash(r.slug!!, r.mode!!, r.c1!!, r.v1!!, r.c2!!, r.v2!!)

    private fun hash(slug: String, mode: String, c1: Long, v1: Long, c2: Long, v2: Long): String {
        val base = "#/$slug/$c1"
        return when (mode) {
            ParseResult.MODE_CHAPTER -> base
            ParseResult.MODE_VERSE -> "$base/$v1"
            else -> "$base/$v1-" + (if (c2 != c1) "$c2:" else "") + v2
        }
    }

    /** Type-ahead: books whose name or abbreviation starts with what was typed (before any numbers). */
    fun suggest(text: String?, books: List<Book>, max: Int = 8): List<BookSuggestion> {
        val p = splitInput(text ?: "") ?: return emptyList()
        if (p.rest.isNotEmpty()) return emptyList()
        val ix = build(books)
        val want = (if (p.num != 0) p.num.toString() else "") + p.words
        if (want.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<BookSuggestion>()
        fun add(b: Book?) {
            if (b != null && seen.add(b.id)) out.add(BookSuggestion(b.id, b.name, b.slug, b.chapters))
        }
        books.forEach { if (key(it.name).startsWith(want)) add(it) }
        val map = if (p.num != 0) ix.numbered else ix.plain
        map.keys.forEach { a -> if (a.startsWith(want)) add(ix.byId[map[a]]) }
        if (p.num == 0) books.forEach { if (startsWithDigit(it.name) && key(it.name).drop(1).startsWith(want)) add(it) }
        return out.take(if (max > 0) max else 8)
    }

    /** Adds a language pack's spellings (i18n.js `PACKS.<code>.aliases` and `numbered`). */
    private fun addAliases(packAliases: Map<String, List<String>>, packNumbered: Map<String, List<String>>, code: String?) {
        if (!code.isNullOrEmpty()) {
            val o = own.getOrPut(code) { LinkedHashMap() }
            packAliases.forEach { (id, list) ->
                list.forEach { a -> val k = key(a); if (startsWithDigit(k) && !o.containsKey(k)) o[k] = id }
            }
        }
        packAliases.forEach { (id, list) ->
            val target = aliases.getOrPut(id) { mutableListOf() }
            list.forEach { a -> if (CJK_RE.containsMatchIn(a)) cjk[a] = id }
            list.forEach { a0 ->
                val a = key(a0).ifEmpty { a0 }
                if (a.isNotEmpty() && a !in target) target.add(a)
            }
        }
        packNumbered.forEach { (stem, list) ->
            val i = stems.indexOf(stem)
            if (i < 0) return@forEach
            val suffix = cjkSuffix[stem]
            list.forEach { n ->
                if (!CJK_RE.containsMatchIn(n) || suffix == null) return@forEach
                suffix.forEachIndexed { k, forms ->
                    forms.forEach { f -> listOf("", "书", "書").forEach { end -> cjk[n + f + end] = numbered[i].ids[k] } }
                }
            }
            list.forEach { n0 ->
                val n = key(n0).ifEmpty { n0 }
                if (n.isNotEmpty() && n !in numbered[i].names) numbered[i].names.add(n)
            }
        }
        index = null
        indexFor = null
    }

    companion object {
        /** JavaScript's `\s` (Unicode white space), which Java's `\s` doesn't match by default. */
        private const val WS = "[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]"
        private val WS_RUN = Regex("$WS+")
        private val ORDINAL_MARK = Regex("(\\d)$WS*[ºª°]")
        private val NAME_HYPHEN = Regex("(\\p{L}\\p{M}*)[-‐‑‒–—―−](?=\\p{L})")
        private val DASHES = Regex("[‐-―−]")
        private val TO_WORDS = Regex("(\\d)$WS*(?:to|through|thru)$WS*(\\d)")
        private val SPLIT = Regex(
            "^(?:(1st|2nd|3rd|first|second|third|iii|ii|i|[1-5])(?:$WS+|\\.$WS*|(?=\\p{L})))?$WS*" +
                "(\\p{L}[\\p{L}\\p{M} .'’]*?)\\.?$WS*(\\d.*)?$",
        )
        private val ROMAN_SEP = Regex("^(i{1,3})[ .]")
        private val CJK_RE = Regex("[\\u3400-\\u9fff\\uf900-\\ufaff]")
        private val HANGUL = Regex("[\\uac00-\\ud7a3]")
        private val UYGHUR_NUM = Regex("^([^0-9]*?\\p{L})$WS*«$WS*([1-5])$WS*»")
        private val NUM_DASH = Regex("^([1-5])$WS*-$WS*(?=\\p{L})")
        private val PT_JOB = Regex("(?iu)^j[óò](?=[.\\d]|$WS|$)")
        private val OPEN_RANGE = Regex("^(\\d+)$WS*[:.,]$WS*(\\d+)$WS*-$WS*$")
        private val ONE_OPEN = Regex("^\\d+$WS*-$WS*$")
        private val CHAPTER_DASH = Regex("^(\\d+)$WS*-$WS*$")
        private val REST = Regex(
            "^(\\d+)(?:$WS*[:.,]$WS*(\\d+)|$WS+(\\d+))?(?:$WS*-$WS*(\\d+)(?:$WS*[:.,]$WS*(\\d+))?)?$WS*$",
        )
        private val FOLD_MARKS = Regex("[\\u0300-\\u036f\\u064B-\\u0652\\u0670\\u0654\\u0655\\u0640]")
        private val NOT_KEY = Regex("[^\\p{L}\\p{M}\\p{N}]")
        private val JS_TRIM_CHARS = "\t\n\u000B\u000C\r \u00A0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF"

        /** Drops Latin/Cyrillic accents and Arabic vowel marks, hamza marks and tatweel; Devanagari signs stay. */
        fun fold(s: String?): String {
            val t = (s ?: "").replace('ł', 'l').replace('Ł', 'l').replace('ø', 'o').replace('Ø', 'o')
                .replace('đ', 'd').replace('Đ', 'd')
            return FOLD_MARKS.replace(Normalizer.normalize(t, Normalizer.Form.NFD), "")
        }

        /** Lookup key: folded, lower case, letters, marks and digits only, in any alphabet. */
        fun key(s: String?): String = NOT_KEY.replace(fold(s).lowercase(java.util.Locale.ROOT), "")

        private fun startsWithDigit(s: String) = s.isNotEmpty() && s[0] in '0'..'9'

        private fun jsTrim(s: String) = s.trim { it in JS_TRIM_CHARS }

        /** JavaScript's parseInt(s, 10) for strings that start with digits. */
        private fun jsParseInt(s: String): Long = s.takeWhile { it in '0'..'9' }.toBigNum()

        /** JavaScript's `+"007"`; numbers too big for a Long are capped (ref.js would print them in exponent form). */
        private fun String.toBigNum(): Long = toLongOrNull() ?: Long.MAX_VALUE
    }
}
