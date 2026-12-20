package com.readinghisword.app.content.study

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Word-level study data as the website's Study Tools reads it (study/app.js): the interlinear words of each verse
 * (`study-<book>` packs, `/study/data/<slug>/<c>.json`), the word studies (`words` pack, `/study/data/words/<H|G><nn>.json`,
 * keyed by Strong's number), KJV word counts (`/study/data/extra/kjvcounts/<H|G><nn>.json`) and the Trench/Girdlestone
 * synonym index (`/study/data/syn/bystrong.json`).
 */

/** One word of the interlinear (a `words[]` item of a verse). [s] is normalized (H0001 / G0002), empty if none. */
data class IlWord(
    val g: String,
    val tr: String,
    val gl: String,
    val s: String,
    val m: String,
    val md: String,
    val lemma: String,
    /** Greek editions that have this word (SBL, TR, Byz); empty = every edition. */
    val ed: List<String> = emptyList(),
    /** Part of a psalm title. */
    val ti: Boolean = false,
)

/** A cross-reference of a verse (`xref[]`): ref id like `Luk.11.32`, label, sources (`TSK|OpenBible`), votes. */
data class VerseXref(val r: String, val t: String, val src: String, val votes: Int)

data class StudyVerse(val c: Int, val v: Int, val words: List<IlWord>, val xref: List<VerseXref>)

/** A chapter's word-level data. [lang] is `he` for the Old Testament (right to left), `grc` otherwise. */
data class StudyChapter(val chapter: Int, val lang: String, val verses: List<StudyVerse>) {
    val hebrew: Boolean get() = lang == "he"

    fun verse(v: Int): StudyVerse? = verses.firstOrNull { it.v == v && (it.c == 0 || it.c == chapter) }

    /** The words of verse [v] in Greek edition [edition] (as the site's wordsFor: words without `ed` are in every edition). */
    fun words(v: Int, edition: String = DEFAULT_EDITION): List<IlWord> =
        verse(v)?.words?.filter { it.ed.isEmpty() || edition in it.ed } ?: emptyList()

    companion object {
        const val DEFAULT_EDITION = "SBL"
    }
}

/** One concordance line (`occ[]`): ref id, form in the text, morphology, gloss. */
data class Occurrence(val ref: String, val form: String, val morph: String, val gloss: String) {
    val book: String get() = ref.substringBefore('.')
}

data class RelatedWord(val s: String, val lemma: String, val gloss: String)

/** `lxxr` (Hebrew words: Greek renderings) and `lxxh` (Greek words: Hebrew words it renders), counted. */
data class LxxRendering(val word: String, val s: String, val gloss: String, val count: Int, val refs: List<String>)

data class WordStats(val ot: Int, val nt: Int, val renderings: List<Pair<String, Int>>, val byBook: List<Pair<String, Int>>) {
    fun inBook(id: String): Int = byBook.firstOrNull { it.first == id }?.second ?: 0
}

/** A word study (one entry of a `words` bucket). [lex] maps lexicon id → HTML. */
data class WordEntry(
    val s: String,
    val lemma: String,
    val tr: String,
    val gloss: String,
    val lex: Map<String, String>,
    val stats: WordStats,
    val occ: List<Occurrence>,
    val forms: List<Pair<String, Int>>,
    val family: List<RelatedWord>,
    /** Abbott-Smith's LXX bridge: for Hebrew words the Greek words, for Greek words the Hebrew ones (`s` holds `h`). */
    val lxx: List<RelatedWord>,
    val lxxr: List<LxxRendering>,
    val lxxh: List<LxxRendering>,
    val sameWordXref: List<String>,
) {
    val hebrew: Boolean get() = s.startsWith("H")
}

/** KJV renderings of a Strong's number (`av`: [word, count]), [total] times in all; [partial] when incomplete. */
data class KjvCount(val total: Int, val av: List<Pair<String, Int>>, val partial: Boolean) {
    /** The site's list: without the little words, at most 12. */
    fun shown(): List<Pair<String, Int>> = av.filter { !SMALL.matches(it.first.lowercase()) }.take(12)
    val more: Boolean get() = av.size > 12

    private companion object {
        val SMALL = Regex("^(the|of|on|a|an|to|and|in|by|for|with|unto)$")
    }
}

/** A lexicon as meta.json lists it (`lexicons` for Greek, `hebrewLexicons` for Hebrew). */
data class Lexicon(val id: String, val name: String, val license: String)

/** Synonym study that covers a Strong's number: book (`trench`/`girdlestone`), entry id, title. */
data class SynonymRef(val book: String, val id: String, val title: String)

object WordStudy {
    /**
     * The order of the lexicons (Dick, Dec 4, 2026, study/app.js tabLex): Strong's first (and the one opened), then BDB,
     * Gesenius, Thayer, Abbott-Smith, LSJ, then the STEPBible brief lexicons. Others keep their place after these.
     */
    val LEXICON_ORDER = listOf("strongs", "bdb", "gesenius", "thayer", "abbott", "lsj", "tbesh", "tbesg")

    /** The lexicons of [entry] to show, in the site's order: meta's list sorted by [LEXICON_ORDER], then any others the entry has. */
    fun lexiconOrder(listed: List<String>, entryKeys: Collection<String>): List<String> {
        fun rank(id: String) = LEXICON_ORDER.indexOf(id).let { if (it < 0) 99 else it }
        val order = listed.sortedBy { rank(it) }.toMutableList()
        entryKeys.forEach { if (it !in order) order.add(it) }
        return order.filter { it in entryKeys }
    }

    /** The site's normS: `H1`, `h0001`, `H1697G` → `H0001`, `H1697`; empty when it isn't a Strong's number. */
    fun normS(s: String?): String {
        val m = Regex("^([GH])0*(\\d+)", RegexOption.IGNORE_CASE).find(s.orEmpty()) ?: return ""
        return m.groupValues[1].uppercase() + m.groupValues[2].padStart(4, '0')
    }

    /** The words-pack file of a Strong's number: `H0001` → `H00.json`. */
    fun bucketFile(s: String): String = s.take(3) + ".json"

    fun isStrongs(s: String): Boolean = Regex("^[GH]\\d{4}").containsMatchIn(s)

    private val json = Json { ignoreUnknownKeys = true }

    fun parseChapter(text: String): StudyChapter {
        val o = json.parseToJsonElement(text).jsonObject
        val chapter = o.int("chapter")
        val verses = (o["verses"] as? JsonArray)?.mapNotNull { el ->
            val v = el as? JsonObject ?: return@mapNotNull null
            StudyVerse(
                c = v.int("c"),
                v = v.int("v"),
                words = (v["words"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseWord) } ?: emptyList(),
                xref = (v["xref"] as? JsonArray)?.mapNotNull { x ->
                    (x as? JsonObject)?.let { VerseXref(it.str("r"), it.str("t"), it.str("src"), it.int("votes")) }
                } ?: emptyList(),
            )
        } ?: emptyList()
        return StudyChapter(chapter, o.str("lang").ifEmpty { "grc" }, verses)
    }

    private fun parseWord(o: JsonObject) = IlWord(
        g = o.str("g"),
        tr = o.str("tr"),
        gl = o.str("gl"),
        s = normS(o.str("s")),
        m = o.str("m"),
        md = o.str("md"),
        lemma = o.str("lemma"),
        ed = o.strings("ed"),
        ti = (o["ti"] as? JsonPrimitive)?.let { it.booleanOrNull ?: (it.intOrNull?.let { n -> n != 0 }) } ?: false,
    )

    /** Every entry of a words bucket file, parsed lazily by the caller via [parseEntry]. */
    fun parseBucket(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    fun parseEntry(s: String, o: JsonObject): WordEntry {
        val st = o["stats"] as? JsonObject
        return WordEntry(
            s = normS(o.str("s")).ifEmpty { s },
            lemma = o.str("lemma"),
            tr = o.str("tr"),
            gloss = o.str("gloss"),
            lex = (o["lex"] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { k to it } }?.toMap()
                ?: emptyMap(),
            stats = WordStats(
                ot = st?.int("ot") ?: 0,
                nt = st?.int("nt") ?: 0,
                renderings = st?.pairs("renderings") ?: emptyList(),
                byBook = st?.pairs("byBook") ?: emptyList(),
            ),
            occ = (o["occ"] as? JsonArray)?.mapNotNull { r ->
                val a = r as? JsonArray ?: return@mapNotNull null
                Occurrence(a.s(0), a.s(1), a.s(2), a.s(3))
            } ?: emptyList(),
            forms = o.pairs("forms"),
            family = (o["family"] as? JsonArray)?.mapNotNull { f ->
                (f as? JsonObject)?.let { RelatedWord(normS(it.str("s")), it.str("lemma"), it.str("gloss")) }
            } ?: emptyList(),
            lxx = (o["lxx"] as? JsonArray)?.mapNotNull { f ->
                (f as? JsonObject)?.let { RelatedWord(normS(it.str("s").ifEmpty { it.str("h") }), it.str("lemma"), it.str("gloss")) }
            } ?: emptyList(),
            // lxxr: [greek, G-number, gloss, count, refs]; lxxh: [H-number, hebrew, gloss, count, refs]
            lxxr = o.renderings("lxxr") { a -> LxxRendering(a.s(0), normS(a.s(1)), a.s(2), a.n(3), a.refs(4)) },
            lxxh = o.renderings("lxxh") { a -> LxxRendering(a.s(1), normS(a.s(0)), a.s(2), a.n(3), a.refs(4)) },
            sameWordXref = (o["sameWordXref"] as? JsonArray)?.mapNotNull { r ->
                when (r) {
                    is JsonPrimitive -> r.contentOrNull
                    is JsonObject -> r.str("r").ifEmpty { null }
                    else -> null
                }
            } ?: emptyList(),
        )
    }

    /** One Strong's number of a kjvcounts file (`{"H0001": {"t": 1215, "av": [["father", 1205], …], "partial"?: true}}`). */
    fun parseKjvCount(text: String, s: String): KjvCount? {
        val e = json.parseToJsonElement(text).jsonObject[s.take(5)] as? JsonObject ?: return null
        return KjvCount(e.int("t"), e.pairs("av"), (e["partial"] as? JsonPrimitive)?.let { it.booleanOrNull ?: (it.intOrNull != null && it.intOrNull != 0) } ?: false)
    }

    /** meta.json's `lexicons` (Greek) or `hebrewLexicons`. */
    fun parseLexicons(metaText: String, hebrew: Boolean): List<Lexicon> {
        val o = json.parseToJsonElement(metaText).jsonObject
        return (o[if (hebrew) "hebrewLexicons" else "lexicons"] as? JsonArray)?.mapNotNull { el ->
            (el as? JsonObject)?.let { Lexicon(it.str("id"), it.str("name"), it.str("license")) }
        } ?: emptyList()
    }

    /** syn/bystrong.json: `{"G0026": [["trench", "id", "Title"], …]}`. */
    fun parseSynonyms(text: String, s: String): List<SynonymRef> =
        (json.parseToJsonElement(text).jsonObject[s.take(5)] as? JsonArray)?.mapNotNull { r ->
            val a = r as? JsonArray ?: return@mapNotNull null
            SynonymRef(a.s(0), a.s(1), a.s(2))
        } ?: emptyList()

    /** Lexicon names as the site shows them (it renames Gesenius). */
    fun lexiconName(id: String, listed: List<Lexicon>): Lexicon {
        val l = listed.firstOrNull { it.id == id } ?: Lexicon(id, id, "")
        return if (id == "gesenius") l.copy(name = "Gesenius' Hebrew and Chaldee Lexicon (Tregelles, 1857)") else l
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull ?: 0
    private fun JsonObject.strings(k: String) = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
    private fun JsonObject.pairs(k: String): List<Pair<String, Int>> = (this[k] as? JsonArray)?.mapNotNull { p ->
        val a = p as? JsonArray ?: return@mapNotNull null
        a.s(0) to a.n(1)
    } ?: emptyList()
    private fun JsonObject.renderings(k: String, f: (JsonArray) -> LxxRendering) =
        (this[k] as? JsonArray)?.mapNotNull { (it as? JsonArray)?.let(f) } ?: emptyList()
    private fun JsonArray.at(i: Int): JsonElement? = if (i < size) this[i] else null
    private fun JsonArray.s(i: Int) = (at(i) as? JsonPrimitive)?.contentOrNull ?: ""
    private fun JsonArray.n(i: Int) = (at(i) as? JsonPrimitive)?.intOrNull ?: 0
    private fun JsonArray.refs(i: Int) = (at(i) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
}

/** A reference as the study data writes it (`Luk.11.32`, `John.3.16`): book id (the app's ids), chapter, verse (0 if none). */
data class StudyRef(val book: String, val c: Int, val v: Int) {
    companion object {
        /** The site's ALIAS (study/app.js): other spellings of book ids that turn up in the data. */
        private val ALIAS = mapOf(
            "Exod" to "Exo", "Deut" to "Deu", "Josh" to "Jos", "Judg" to "Jdg", "Ruth" to "Rut", "1Sam" to "1Sa", "2Sam" to "2Sa",
            "1Kgs" to "1Ki", "2Kgs" to "2Ki", "1Chr" to "1Ch", "2Chr" to "2Ch", "Ezra" to "Ezr", "Esth" to "Est", "Ps" to "Psa",
            "Prov" to "Pro", "Eccl" to "Ecc", "Song" to "Sng", "Ezek" to "Ezk", "Joel" to "Jol", "Amos" to "Amo", "Obad" to "Oba",
            "Jonah" to "Jon", "Nah" to "Nam", "Zeph" to "Zep", "Zech" to "Zec", "John" to "Jhn", "Matt" to "Mat", "Mark" to "Mrk",
            "Luke" to "Luk", "Acts" to "Act", "Phil" to "Php", "1John" to "1Jn", "2John" to "2Jn", "3John" to "3Jn", "1Pet" to "1Pe",
            "2Pet" to "2Pe", "Jude" to "Jud",
        )

        fun parse(r: String): StudyRef? {
            val p = r.split('.')
            val c = p.getOrNull(1)?.toIntOrNull() ?: return null
            if (c <= 0) return null
            return StudyRef(ALIAS[p[0]] ?: p[0], c, p.getOrNull(2)?.toIntOrNull() ?: 0)
        }
    }

    fun label(names: Map<String, String>): String = (names[book] ?: book) + " " + c + if (v > 0) ":$v" else ""
}
