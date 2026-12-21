package com.readinghisword.core.ref

/**
 * The interlinear's transliteration in the reader's own script or spelling: a faithful port of the website's
 * study/phon.js (version 20261220ph1). Input is a word's `tr` (Hebrew: a capital letter starts the stressed syllable,
 * ' = aleph/ayin; Greek: ē ō long vowels, h = rough breathing). English, and any language phon.js has no rule for,
 * keeps `tr` as it is. Golden-tested against phon.js (tools/make-phon-golden.mjs, PhonGoldenTest).
 */
object Phon {
    /** The transliteration [tr] for interface language [lang]; [heb]: a Hebrew word (its Strong's number starts with "H"). */
    fun conv(tr: String, heb: Boolean, lang: String): String {
        if (tr.isEmpty() || lang.isEmpty() || lang == "en") return tr
        val tk = tokens(tr, heb)
        return when (lang) {
            "ru" -> cyr(tk, false)
            "uk" -> cyr(tk, true)
            "hi", "te", "ta" -> indic(tk, INDIC.getValue(lang), lang)
            "am" -> eth(tk)
            "ko" -> ko(tk)
            "ar" -> ar(tk)
            "ug" -> ug(tk)
            "zh" -> pinyinSyls(tk).joinToString("·")
            "zh-TW" -> pinyinSyls(tk).joinToString(" ") { zySyl(it) }
            else -> LAT[lang]?.let { latin(tk, it) } ?: tr
        }
    }

    /** As the site's phon(): the conversion, or [tr] itself should anything go wrong. */
    fun convSafe(tr: String, strong: String, lang: String): String =
        try { conv(tr, strong.startsWith("H"), lang) } catch (_: RuntimeException) { tr }

    /** True when [lang]'s transliteration runs right to left. */
    fun rtl(lang: String): Boolean = lang == "ar" || lang == "ug"

    // ---------- tokens ----------

    /** k: 'c' consonant, 'v' vowel, 'x' a break (' or -); st: a stressed vowel. */
    internal class Tok(val k: Char, val t: String, val st: Boolean = false) { var yy = false }

    private val CONS = listOf("sh", "ch", "kh", "tz", "ts", "th", "ph", "ps", "ng", "gg", "b", "c", "d", "f", "g", "h", "j", "k", "l", "m",
        "n", "p", "q", "r", "s", "t", "v", "w", "x", "y", "z")
    private val VOW = listOf("ai", "ei", "oi", "ou", "au", "eu", "ui", "a", "e", "i", "o", "u", "ē", "ō")
    private val VOWS = VOW.toHashSet()
    private val ALL = CONS + VOW

    internal fun tokens(tr: String, heb: Boolean): List<Tok> {
        val low = tr.lowercase()
        val out = ArrayList<Tok>()
        var i = 0
        var stressNext = false
        var lastCap = -1
        if (heb) for (q in tr.indices) { val c = tr[q]; if (c in 'A'..'Z' || c == 'Ē' || c == 'Ō') lastCap = q }
        while (i < low.length) {
            val ch = tr.getOrNull(i)
            if (heb && i == lastCap) stressNext = true
            val hit = ALL.firstOrNull { low.startsWith(it, i) }
            if (hit != null) {
                val isV = hit in VOWS
                out += Tok(if (isV) 'v' else 'c', hit, isV && stressNext)
                if (isV) stressNext = false
                i += hit.length
            } else {
                if (ch == '\'' || ch == '\u1fbd' || ch == '-' || ch == '\u2019') out += Tok('x', if (ch == '-') "-" else "'")
                i++
            }
        }
        // a glottal mark at the very start or end of a word isn't pronounced
        while (out.isNotEmpty() && out.first().let { it.k == 'x' && it.t == "'" }) out.removeAt(0)
        while (out.isNotEmpty() && out.last().let { it.k == 'x' && it.t == "'" }) out.removeAt(out.size - 1)
        return out
    }

    private fun vow(t: Tok?) = t != null && t.k == 'v'

    /** JavaScript's string concatenation of a missing map value. */
    private fun js(s: String?) = s ?: "undefined"

    // ---------- Latin spellings ----------

    private class Lat(val acc: Boolean, val m: Map<String, String>)

    private val LAT: Map<String, Lat> = run {
        val pt = Lat(true, mapOf("sh" to "x", "ch" to "kh", "kh" to "kh", "y" to "i", "ē" to "e", "ō" to "o"))
        mapOf(
            "es" to Lat(true, mapOf("sh" to "sh", "ch" to "j", "kh" to "j", "h" to "j", "y" to "y", "ts" to "ts", "tz" to "ts", "ē" to "e", "ō" to "o")),
            "pt" to pt,
            "pt-PT" to pt,
            "fr" to Lat(false, mapOf("sh" to "ch", "ch" to "kh", "kh" to "kh", "u" to "ou", "ou" to "ou", "ē" to "è", "ō" to "ô", "y" to "y", "e" to "é")),
            "it" to Lat(true, mapOf("sh" to "sh", "ch" to "kh", "kh" to "kh", "y" to "i", "ē" to "e", "ō" to "o")),
            "de" to Lat(false, mapOf("sh" to "sch", "ch" to "ch", "kh" to "ch", "y" to "j", "z" to "s", "ts" to "z", "tz" to "z", "v" to "w", "ē" to "e", "ō" to "o")),
            "nl" to Lat(false, mapOf("sh" to "sj", "ch" to "ch", "kh" to "ch", "y" to "j", "u" to "oe", "ou" to "oe", "ē" to "ee", "ō" to "oo")),
            "pl" to Lat(false, mapOf("sh" to "sz", "ch" to "ch", "kh" to "ch", "y" to "j", "ts" to "c", "tz" to "c", "v" to "w", "ē" to "e", "ō" to "o")),
            "ht" to Lat(false, mapOf("sh" to "ch", "ch" to "kh", "kh" to "kh", "u" to "ou", "ou" to "ou", "ē" to "è", "ō" to "ò", "e" to "e")),
            "sw" to Lat(false, mapOf("ch" to "kh", "kh" to "kh", "ē" to "e", "ō" to "o")),
            "yo" to Lat(false, mapOf("sh" to "ṣ", "ch" to "h", "kh" to "h", "ē" to "ẹ", "ō" to "ọ")),
            "tl" to Lat(false, mapOf("sh" to "sy", "ch" to "kh", "kh" to "kh", "ē" to "e", "ō" to "o")),
            "vi" to Lat(false, mapOf("sh" to "s", "ch" to "kh", "kh" to "kh", "ē" to "ê", "ō" to "ô")),
        )
    }
    private val ACUTE = mapOf('a' to "á", 'e' to "é", 'i' to "í", 'o' to "ó", 'u' to "ú")

    private fun latin(tk: List<Tok>, l: Lat): String {
        val s = StringBuilder()
        for (t in tk) {
            if (t.k == 'x') { s.append(if (t.t == "-") "-" else "’"); continue }
            var x = l.m[t.t] ?: t.t
            if (t.k == 'v' && t.st && l.acc && x.isNotEmpty()) x = (ACUTE[x[0]] ?: x[0].toString()) + x.substring(1)
            s.append(x)
        }
        return s.toString()
    }

    // ---------- Cyrillic ----------

    private fun cyr(tk: List<Tok>, uk: Boolean): String {
        val c = mapOf("sh" to "ш", "ch" to "х", "kh" to "х", "tz" to "ц", "ts" to "ц", "th" to "т", "ph" to "ф", "ps" to "пс", "ng" to "нг",
            "gg" to "нг", "b" to "б", "c" to "к", "d" to "д", "f" to "ф", "g" to if (uk) "ґ" else "г", "h" to if (uk) "г" else "х", "j" to "дж",
            "k" to "к", "l" to "л", "m" to "м", "n" to "н", "p" to "п", "q" to "к", "r" to "р", "s" to "с", "t" to "т", "v" to "в", "w" to "в",
            "x" to "кс", "y" to "й", "z" to "з")
        val v = mapOf("a" to "а", "e" to "е", "i" to if (uk) "і" else "и", "o" to "о", "u" to "у", "ē" to "е", "ō" to "о", "ai" to "ай",
            "ei" to "ей", "oi" to "ой", "ou" to "у", "au" to "ав", "eu" to "ев", "ui" to if (uk) "уї" else "уи")
        val yv = mapOf('a' to "я", 'e' to if (uk) "є" else "е", 'i' to if (uk) "ї" else "и", 'o' to "йо", 'u' to "ю")
        val s = StringBuilder()
        tk.forEachIndexed { n, t ->
            if (t.k == 'x') { if (t.t == "-") s.append("-"); return@forEachIndexed }
            var x: String
            if (t.k == 'c') {
                // y + vowel → я/е/ю/йо
                if (t.t == "y" && vow(tk.getOrNull(n + 1))) { t.yy = true; return@forEachIndexed }
                x = js(c[t.t])
            } else {
                x = js(v[t.t])
                if (n > 0 && tk[n - 1].yy) x = js(yv[t.t[0]]) + js(v[t.t]).substring(1)
                if (t.st) x = (if (x.isEmpty()) "" else x.substring(0, 1)) + "\u0301" + (if (x.isEmpty()) "" else x.substring(1))
            }
            s.append(x)
        }
        return s.toString()
    }

    // ---------- Indic (Devanagari, Telugu, Tamil) ----------

    private class Indic(val c: Map<String, String>, val i: Map<String, String>, val m: Map<String, String>, val x: String)

    private fun table(keys: List<String>, values: String) = keys.zip(values.split(" ")).toMap()
    private val CK = listOf("sh", "ch", "kh", "tz", "ts", "th", "ph", "ps", "ng", "gg", "b", "c", "d", "f", "g", "h", "j", "k", "l", "m", "n",
        "p", "q", "r", "s", "t", "v", "w", "x", "y", "z")
    private val VK = listOf("a", "e", "i", "o", "u", "ē", "ō", "ai", "ei", "oi", "ou", "au", "eu", "ui")

    private val INDIC = mapOf(
        "hi" to Indic(
            table(CK, "श ख़ ख़ त्स त्स थ फ़ प्स ङ्ग ङ्ग ब क द फ़ ग ह ज क ल म न प क़ र स त व व क्स य ज़"),
            table(VK, "आ ए ई ओ ऊ ए ओ ऐ ए ओइ ऊ औ एउ उइ"),
            table(VK, "ा े ी ो ू े ो ै े ोइ ू ौ ेउ ुइ"), "्",
        ),
        "te" to Indic(
            table(CK, "ష ఖ ఖ త్స త్స థ ఫ ప్స ంగ ంగ బ క ద ఫ గ హ జ క ల మ న ప క ర స త వ వ క్స య జ"),
            table(VK, "అ ఎ ఇ ఒ ఉ ఏ ఓ ఐ ఏ ఒయి ఊ ఔ ఎవు ఉయి"),
            table(VK, listOf("", "ె", "ి", "ొ", "ు", "ే", "ో", "ై", "ే", "ొయి", "ూ", "ౌ", "ెవు", "ుయి").joinToString(" ")), "్",
        ),
        "ta" to Indic(
            table(CK, "ஷ க க ட்ஸ ட்ஸ த ஃப ப்ஸ ங்க ங்க ப க த ஃப க ஹ ஜ க ல ம ன ப க ர ஸ த வ வ க்ஸ ய ஸ"),
            table(VK, "அ எ இ ஒ உ ஏ ஓ ஐ ஏ ஒயி ஊ ஔ எவு உயி"),
            table(VK, listOf("", "ெ", "ி", "ொ", "ு", "ே", "ோ", "ை", "ே", "ொயி", "ூ", "ௌ", "ெவு", "ுயி").joinToString(" ")), "்",
        ),
    )

    private fun indic(tk: List<Tok>, sc: Indic, lang: String): String {
        val s = StringBuilder()
        var pc = false
        tk.forEachIndexed { n, t ->
            if (t.k == 'x') { if (pc) s.append(sc.x); pc = false; if (t.t == "-") s.append("-"); return@forEachIndexed }
            if (t.k == 'c') {
                var c = js(sc.c[t.t])
                if (lang == "ta" && t.t == "n" && n == 0) c = "ந" // Tamil: ந at the start of a word
                if (pc) s.append(sc.x)
                s.append(c); pc = true
            } else {
                s.append(js(if (pc) sc.m[t.t] else sc.i[t.t])); pc = false
            }
        }
        if (pc) s.append(sc.x)
        return s.toString()
    }

    // ---------- Ethiopic (Amharic) ----------

    private val ETH = mapOf("h" to 0x1200, "l" to 0x1208, "m" to 0x1218, "r" to 0x1228, "s" to 0x1230, "sh" to 0x1238, "q" to 0x1240,
        "b" to 0x1260, "v" to 0x1268, "t" to 0x1270, "th" to 0x1270, "ch" to 0x12B8, "kh" to 0x12B8, "n" to 0x1290, "k" to 0x12A8,
        "c" to 0x12A8, "w" to 0x12C8, "z" to 0x12D8, "y" to 0x12E8, "d" to 0x12F0, "j" to 0x1300, "g" to 0x1308, "tz" to 0x1338,
        "ts" to 0x1338, "p" to 0x1350, "f" to 0x1348, "ph" to 0x1348, "'" to 0x12A0)
    private val EORD = mapOf("a" to 3, "e" to 4, "ē" to 4, "i" to 2, "o" to 6, "ō" to 6, "u" to 1, "ou" to 1, "ei" to 4, "ai" to 3,
        "oi" to 6, "au" to 3, "eu" to 4, "ui" to 1)

    private fun eth(tk: List<Tok>): String {
        val s = StringBuilder()
        var n = 0
        while (n < tk.size) {
            val t = tk[n]
            if (t.k == 'x') { if (t.t == "-") s.append("-"); n++; continue }
            if (t.k == 'c') {
                val parts = when (t.t) { "x" -> listOf("k", "s"); "ps" -> listOf("p", "s"); "ng", "gg" -> listOf("n", "g"); else -> listOf(t.t) }
                for (p in parts.indices) {
                    val base = ETH.getValue(parts[p])
                    val last = p == parts.size - 1
                    if (last && vow(tk.getOrNull(n + 1))) {
                        val v = tk[n + 1].t
                        s.append((base + EORD.getValue(v)).toChar())
                        if (v == "ai" || v == "oi" || v == "ui") s.append("ይ")
                        if (v == "au") s.append("ው")
                        n++
                    } else {
                        s.append((base + 5).toChar())
                    }
                }
            } else {
                s.append((0x12A0 + EORD.getValue(t.t)).toChar())
                if (t.t == "ai" || t.t == "oi" || t.t == "ui") s.append("ይ")
            }
            n++
        }
        return s.toString()
    }

    // ---------- Hangul (Korean loanword style) ----------

    private val KL = mapOf("g" to 0, "gg" to 0, "k" to 15, "c" to 15, "q" to 15, "x" to 15, "n" to 2, "d" to 3, "t" to 16, "th" to 16,
        "r" to 5, "l" to 5, "m" to 6, "b" to 7, "v" to 7, "w" to 11, "p" to 17, "ph" to 17, "f" to 17, "ps" to 17, "s" to 9, "sh" to 9,
        "z" to 12, "j" to 12, "tz" to 14, "ts" to 14, "ch" to 18, "kh" to 18, "h" to 18, "y" to 11, "ng" to 0, "'" to 11)
    private val KV = mapOf("a" to 0, "e" to 5, "ē" to 5, "i" to 20, "o" to 8, "ō" to 8, "u" to 13, "ai" to 1, "ei" to 5, "oi" to 11,
        "ou" to 13, "au" to 8, "eu" to 13, "ui" to 16)
    private val KY = mapOf(0 to 2, 5 to 7, 8 to 12, 13 to 17, 20 to 20, 1 to 3) // y + vowel
    private val KSH = mapOf(0 to 2, 5 to 7, 8 to 12, 13 to 17, 20 to 20, 1 to 3) // sh + vowel → 샤 셰 쇼 슈 시
    private val KW = mapOf(0 to 9, 5 to 15, 8 to 14, 20 to 16, 13 to 13) // w + vowel → 와 웨 워 위
    private val KT = mapOf("m" to 16, "n" to 4, "ng" to 21, "l" to 8) // finals allowed

    private fun syl(l: Int, v: Int, t: Int = 0) = (0xAC00 + (l * 21 + v) * 28 + t).toChar().toString()

    private fun addFinal(s: String, f: Int): String? {
        if (s.isEmpty()) return null
        val c = s[s.length - 1].code - 0xAC00
        return if (c in 0 until 11172 && c % 28 == 0) s.substring(0, s.length - 1) + (0xAC00 + c + f).toChar() else null
    }

    private fun ko(tk: List<Tok>): String {
        var s = ""
        var n = 0
        while (n < tk.size) {
            val t = tk[n]
            if (t.k == 'x') { if (t.t == "-") s += "-"; n++; continue }
            if (t.k == 'v') { s += syl(11, KV.getValue(t.t)); n++; continue }
            val nx = tk.getOrNull(n + 1)
            if (vow(nx)) {
                var v = KV.getValue(nx!!.t)
                var l = KL.getValue(t.t)
                if (t.t == "y") v = KY[v] ?: v
                if (t.t == "sh") v = KSH[v] ?: v
                if (t.t == "w") { l = 11; v = KW[v] ?: v }
                if (t.t == "ps") s += "프"
                if (t.t == "x") { s += "크"; l = 9 }
                if (t.t == "l" && s.isNotEmpty()) addFinal(s, 8)?.let { s = it }
                s += syl(l, v)
                n += 2
                continue
            }
            // consonant with no vowel after it
            n++
            val kt = KT[t.t]
            if (kt != null && s.isNotEmpty()) { val f2 = addFinal(s, kt); if (f2 != null) { s = f2; continue } }
            if (t.t == "'" || (t.t == "h" && nx == null)) continue
            if (t.t == "r" && s.isNotEmpty() && nx == null) { s += "르"; continue }
            val l2 = KL.getValue(t.t)
            val v2 = if (t.t == "sh") 20 else 18
            if (t.t == "ps") { s += "프스"; continue }
            if (t.t == "x") { s += "크스"; continue }
            if (t.t == "tz" || t.t == "ts") { s += "츠"; continue }
            s += syl(l2, v2)
        }
        return s
    }

    // ---------- Arabic script (Arabic, Uyghur) ----------

    private val AR_C = mapOf("sh" to "ش", "ch" to "خ", "kh" to "خ", "tz" to "تس", "ts" to "تس", "th" to "ث", "ph" to "ف", "ps" to "بس",
        "ng" to "نغ", "gg" to "نغ", "b" to "ب", "c" to "ك", "d" to "د", "f" to "ف", "g" to "غ", "h" to "ه", "j" to "ج", "k" to "ك",
        "l" to "ل", "m" to "م", "n" to "ن", "p" to "ب", "q" to "ق", "r" to "ر", "s" to "س", "t" to "ت", "v" to "ف", "w" to "و",
        "x" to "كس", "y" to "ي", "z" to "ز")
    private val AR_V = mapOf("a" to "ا", "e" to "ي", "i" to "ي", "o" to "و", "u" to "و", "ē" to "ي", "ō" to "و", "ai" to "اي",
        "ei" to "ي", "oi" to "وي", "ou" to "و", "au" to "او", "eu" to "يو", "ui" to "وي")
    private val AR_VI = mapOf("a" to "أ", "e" to "إي", "i" to "إي", "o" to "أو", "u" to "أو", "ē" to "إي", "ō" to "أو", "ai" to "أي",
        "ei" to "إي", "oi" to "أوي", "ou" to "أو", "au" to "أو", "eu" to "إيو", "ui" to "أوي")

    private fun ar(tk: List<Tok>): String {
        val s = StringBuilder()
        var prev: Char? = null
        tk.forEachIndexed { n, t ->
            if (t.k == 'x') { if (t.t == "-") s.append("-"); prev = null; return@forEachIndexed }
            if (t.k == 'c') { s.append(js(AR_C[t.t])); prev = 'c'; return@forEachIndexed }
            // short unstressed e and a inside a word: a diacritic, not a letter
            if (prev == 'c' && !t.st && n < tk.size - 1 && (t.t == "e" || t.t == "a")) s.append(if (t.t == "e") "ِ" else "َ")
            else s.append(js(if (prev == 'c') AR_V[t.t] else AR_VI[t.t]))
            prev = 'v'
        }
        return s.toString()
    }

    private val UG_C = mapOf("sh" to "ش", "ch" to "خ", "kh" to "خ", "tz" to "تس", "ts" to "تس", "th" to "ت", "ph" to "ف", "ps" to "پس",
        "ng" to "ڭ", "gg" to "ڭگ", "b" to "ب", "c" to "ك", "d" to "د", "f" to "ف", "g" to "گ", "h" to "ھ", "j" to "ج", "k" to "ك",
        "l" to "ل", "m" to "م", "n" to "ن", "p" to "پ", "q" to "ق", "r" to "ر", "s" to "س", "t" to "ت", "v" to "ۋ", "w" to "ۋ",
        "x" to "كس", "y" to "ي", "z" to "ز")
    private val UG_V = mapOf("a" to "ا", "e" to "ې", "i" to "ى", "o" to "و", "u" to "ۇ", "ē" to "ې", "ō" to "و", "ai" to "اي",
        "ei" to "ېي", "oi" to "وي", "ou" to "ۇ", "au" to "اۋ", "eu" to "ېۋ", "ui" to "ۇي")

    private fun ug(tk: List<Tok>): String {
        val s = StringBuilder()
        var prev: Char? = null
        for (t in tk) {
            if (t.k == 'x') { if (t.t == "-") s.append("-"); prev = null; continue }
            if (t.k == 'c') { s.append(js(UG_C[t.t])); prev = 'c'; continue }
            s.append(if (prev == 'c') "" else "ئ").append(js(UG_V[t.t])); prev = 'v'
        }
        return s.toString()
    }

    // ---------- Chinese: pinyin-style syllables (Simplified), zhuyin (Traditional) ----------

    private val PY_I = mapOf("b" to "b", "p" to "p", "ph" to "f", "f" to "f", "v" to "w", "w" to "w", "m" to "m", "d" to "d", "t" to "t",
        "th" to "t", "n" to "n", "l" to "l", "r" to "l", "g" to "g", "gg" to "g", "k" to "k", "c" to "k", "q" to "k", "x" to "k",
        "h" to "h", "ch" to "h", "kh" to "h", "s" to "s", "sh" to "sh", "z" to "z", "j" to "j", "tz" to "c", "ts" to "c", "y" to "y",
        "ng" to "n", "ps" to "p")
    private val PY_F = mapOf("a" to "a", "e" to "ei", "ē" to "ei", "i" to "i", "o" to "o", "ō" to "o", "u" to "u", "ai" to "ai",
        "ei" to "ei", "oi" to "ui", "ou" to "ou", "au" to "ao", "eu" to "you", "ui" to "ui")
    // A vowel plus a following n/ng becomes a Mandarin final.
    private val PY_N = mapOf("a" to "an", "ei" to "en", "e" to "en", "i" to "in", "o" to "ong", "u" to "un", "ai" to "an", "ou" to "ong",
        "au" to "ang", "ui" to "un", "eu" to "en", "oi" to "ong")
    private val PY_NG = mapOf("a" to "ang", "ei" to "eng", "e" to "eng", "i" to "ing", "o" to "ong", "u" to "ong", "ai" to "ang",
        "ou" to "ong", "au" to "ang", "ui" to "ong", "eu" to "eng", "oi" to "ong")
    private val PY_Y = mapOf("a" to "ya", "ei" to "ye", "e" to "ye", "i" to "yi", "o" to "yo", "u" to "you", "ai" to "yai", "ou" to "you",
        "an" to "yan", "en" to "yin", "in" to "yin", "ong" to "yong", "ang" to "yang", "eng" to "ying", "ing" to "ying", "un" to "yun")
    private val PY_W = mapOf("a" to "wa", "ei" to "wei", "e" to "wei", "i" to "wei", "o" to "wo", "u" to "wu", "ai" to "wai", "an" to "wan",
        "en" to "wen", "in" to "wen", "ong" to "weng", "ang" to "wang", "eng" to "weng", "ing" to "weng", "un" to "wen")
    private val PY_0 = mapOf("i" to "yi", "u" to "wu", "ui" to "wei", "in" to "yin", "ing" to "ying", "un" to "wen", "ong" to "weng", "ou" to "ou")
    private val BPMF = setOf("b", "p", "m", "f")

    private fun pySyl(ini0: String, fin0: String): String {
        var ini = ini0
        var fin = fin0
        if (ini == "s" && fin.startsWith("i") && fin != "i!") ini = "x"
        if (fin == "i!") fin = "i"
        if (ini == "y") return PY_Y[fin] ?: ("y$fin")
        if (ini == "w") return PY_W[fin] ?: ("w$fin")
        if (ini.isEmpty()) return PY_0[fin] ?: fin
        if (fin == "you") fin = "ou"
        if (fin == "o" && ini !in BPMF) fin = "uo"
        if (fin == "ong" && ini in BPMF) fin = "eng"
        if (fin == "ei" && ini in setOf("d", "t", "z", "c", "s", "sh")) fin = "e"
        return ini + fin
    }

    private fun plainVowel(v: String) = when (v) { "ē" -> "e"; "ō" -> "o"; else -> v }

    private fun pinyinSyls(tk: List<Tok>): List<String> {
        val out = ArrayList<String>()
        // returns the final and whether a following n/ng was taken
        fun nasal(f: String, m: Int): Pair<String, Int> {
            val nn = tk.getOrNull(m)
            if (nn != null && nn.k == 'c' && (nn.t == "n" || nn.t == "ng") && !vow(tk.getOrNull(m + 1))) {
                return ((if (nn.t == "n") PY_N else PY_NG)[f] ?: (f + "n")) to 1
            }
            return f to 0
        }
        var n = 0
        while (n < tk.size) {
            val t = tk[n]
            if (t.k == 'x') { n++; continue }
            if (t.k == 'v') {
                val r = nasal(plainVowel(t.t), n + 1)
                out += pySyl("", if (r.second == 1) r.first else PY_F.getValue(t.t))
                n += r.second + 1
                continue
            }
            val ini = PY_I[t.t] ?: ""
            if (vow(tk.getOrNull(n + 1))) {
                val v = tk[n + 1].t
                val r2 = nasal(plainVowel(v), n + 2)
                out += pySyl(ini, if (r2.second == 1) r2.first else PY_F.getValue(v))
                n += 1 + r2.second
            } else if (t.t != "'" && !(t.t == "h" && n + 1 >= tk.size)) {
                out += if (ini == "s" || ini == "z" || ini == "c") ini + "i" else if (ini == "sh") "shi" else pySyl(ini, if (ini == "y") "i" else "e")
            }
            n++
        }
        return out
    }

    private val ZY_I = mapOf("b" to "ㄅ", "p" to "ㄆ", "m" to "ㄇ", "f" to "ㄈ", "d" to "ㄉ", "t" to "ㄊ", "n" to "ㄋ", "l" to "ㄌ", "g" to "ㄍ",
        "k" to "ㄎ", "h" to "ㄏ", "j" to "ㄐ", "q" to "ㄑ", "x" to "ㄒ", "zh" to "ㄓ", "ch" to "ㄔ", "sh" to "ㄕ", "r" to "ㄖ", "z" to "ㄗ",
        "c" to "ㄘ", "s" to "ㄙ")
    private val ZY_F = mapOf("a" to "ㄚ", "o" to "ㄛ", "e" to "ㄜ", "ei" to "ㄟ", "ai" to "ㄞ", "ao" to "ㄠ", "ou" to "ㄡ", "an" to "ㄢ",
        "en" to "ㄣ", "ang" to "ㄤ", "eng" to "ㄥ", "i" to "ㄧ", "u" to "ㄨ", "uo" to "ㄨㄛ", "ui" to "ㄨㄟ", "in" to "ㄧㄣ", "ing" to "ㄧㄥ",
        "un" to "ㄨㄣ", "ong" to "ㄨㄥ", "uan" to "ㄨㄢ", "ian" to "ㄧㄢ", "iu" to "ㄧㄡ", "ia" to "ㄧㄚ", "ie" to "ㄧㄝ", "iao" to "ㄧㄠ",
        "ua" to "ㄨㄚ", "uai" to "ㄨㄞ", "ue" to "ㄩㄝ", "iong" to "ㄩㄥ", "iun" to "ㄩㄣ", "uen" to "ㄨㄣ", "ueng" to "ㄨㄥ", "uang" to "ㄨㄤ",
        "iang" to "ㄧㄤ", "iai" to "ㄧㄞ", "io" to "ㄧㄛ")
    private val ZY_RE = Regex("^(zh|ch|sh|[bpmfdtnlgkhjqxrzcsyw]?)(.*)$")
    private val ZY_BARE = setOf("zh", "ch", "sh", "r", "z", "c", "s")

    private fun zySyl(p: String): String {
        val m = ZY_RE.find(p)!!
        var ini = m.groupValues[1]
        var fin = m.groupValues[2]
        if (ini == "y") { ini = ""; fin = if (fin == "i" || fin.startsWith("i")) fin else "i$fin"; if (fin == "iou") fin = "iu" }
        if (ini == "w") { ini = ""; fin = if (fin.startsWith("u")) fin else "u$fin"; if (fin == "uei") fin = "ui" }
        if (ini in ZY_BARE && fin == "i") return ZY_I.getValue(ini)
        val f = ZY_F[fin] ?: fin.map { ZY_F[it.toString()] ?: "" }.joinToString("")
        return (ZY_I[ini] ?: "") + f
    }
}
