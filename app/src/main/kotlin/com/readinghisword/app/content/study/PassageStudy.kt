package com.readinghisword.app.content.study

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** A cross-reference of a verse (`xref` in a study chapter file): [r] is `Book.c.v` or a range, [votes] OpenBible's. */
data class CrossRef(val r: String, val label: String, val src: String, val keyword: String, val votes: Int)

/** One verse of a study chapter, without its texts and words (the word-study tools read those). */
data class PassageVerse(
    val v: Int,
    val xref: List<CrossRef>,
    val comm: Map<String, String>,
    val commRange: Map<String, String>,
)

/** A study chapter file (`/study/data/<slug>/<c>.json`): the commentaries' chapter introductions, book prologues (chapter 1) and verse notes. */
data class PassageChapter(
    val chapter: Int,
    val intro: Map<String, String>,
    val prologue: Map<String, String>,
    val verses: List<PassageVerse>,
) {
    fun verse(v: Int): PassageVerse? = verses.firstOrNull { it.v == v }
}

/** A commentary from study-core's meta.json. [scope] `ot`/`nt` or null (both); [lang] null means English. */
data class Commentary(
    val id: String,
    val name: String,
    val author: String,
    val license: String,
    val scope: String?,
    val lang: String?,
)

/**
 * The note a commentary has for a verse (the site's commForIn): the last note at or before the verse; [covers]
 * false when that note's range ends before the verse ("nearest preceding comment"). With no note at or before it,
 * the chapter introduction ([intro]).
 */
data class CommNote(val html: String, val intro: Boolean, val range: String, val covers: Boolean, val verse: Int)

/** An entry of a commentator's whole chapter (the site's renderCommList): [start]/[end] are c*1000+v; intros have v = 0. */
data class CommItem(val kind: Kind, val html: String, val range: String, val start: Int, val end: Int) {
    enum class Kind { PROLOGUE, INTRO, VERSE }
}

object PassageStudy {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseChapter(text: String): PassageChapter {
        val o = json.parseToJsonElement(text) as JsonObject
        return PassageChapter(
            chapter = (o["chapter"] as? JsonPrimitive)?.intOrNull ?: 0,
            intro = strMap(o["intro"]),
            prologue = strMap(o["prologue"]),
            verses = (o["verses"] as? JsonArray)?.mapNotNull { el ->
                val x = el as? JsonObject ?: return@mapNotNull null
                val v = (x["v"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                PassageVerse(
                    v = v,
                    xref = (x["xref"] as? JsonArray)?.mapNotNull { r ->
                        val ro = r as? JsonObject ?: return@mapNotNull null
                        val id = ro.str("r").ifEmpty { return@mapNotNull null }
                        CrossRef(id, ro.str("t").ifEmpty { id }, ro.str("src"), ro.str("kw"), (ro["votes"] as? JsonPrimitive)?.intOrNull ?: 0)
                    } ?: emptyList(),
                    comm = strMap(x["comm"]),
                    commRange = strMap(x["commRange"]),
                )
            } ?: emptyList(),
        )
    }

    /** The commentaries of study-core's meta.json, in the site's order. */
    fun parseCommentaries(metaText: String): List<Commentary> {
        val o = json.parseToJsonElement(metaText) as? JsonObject ?: return emptyList()
        return (o["commentaries"] as? JsonArray)?.mapNotNull { el ->
            val c = el as? JsonObject ?: return@mapNotNull null
            Commentary(
                id = c.str("id").ifEmpty { return@mapNotNull null },
                name = c.str("name"),
                author = c.str("author"),
                license = c.str("license"),
                scope = c.str("scope").ifEmpty { null },
                lang = c.str("lang").ifEmpty { null },
            )
        } ?: emptyList()
    }

    /** Whether [ch] has anything from commentary [cid] (the site's hasCommHere). */
    fun hasComm(ch: PassageChapter, cid: String): Boolean =
        ch.intro.containsKey(cid) || ch.prologue.containsKey(cid) || ch.verses.any { it.comm.containsKey(cid) }

    /**
     * The commentaries with notes on this chapter, for a book of [testament] (`ot`/`nt`), the reader's language
     * first, then English, then the rest, each group in the site's order (study/app.js commsHere). Commentaries
     * the chapter file has but meta.json doesn't list are added at the end under their id.
     */
    fun commentariesHere(all: List<Commentary>, ch: PassageChapter, testament: String, uiLang: String): List<Commentary> {
        val known = all.map { it.id }.toSet()
        val extra = (ch.intro.keys + ch.prologue.keys + ch.verses.flatMap { it.comm.keys }).distinct()
            .filter { it !in known }.map { Commentary(it, it, it, "", null, null) }
        val list = (all + extra).filter { (it.scope == null || it.scope == testament) && hasComm(ch, it.id) }
        val rank = { c: Commentary -> val l = c.lang ?: "en"; if (l == uiLang) 0 else if (l == "en") 1 else 2 }
        return list.withIndex().sortedWith(compareBy({ rank(it.value) }, { it.index })).map { it.value }
    }

    /** The note of [cid] in force at verse [v] of chapter [ch] (study/app.js commForIn). */
    fun commFor(ch: PassageChapter, cid: String, v: Int): CommNote? {
        var best: PassageVerse? = null
        for (x in ch.verses) {
            if (x.v > v) break
            if (x.comm.containsKey(cid)) best = x
        }
        if (best == null) {
            val it = ch.intro[cid] ?: return null
            return CommNote(it, intro = true, range = "", covers = true, verse = 0)
        }
        val range = best.commRange[cid]
        var covers = best.v == v
        if (!covers && range != null) {
            RANGE.find(range)?.let { m ->
                val g = m.groupValues
                val endC = (g[3].ifEmpty { g[1] }).toInt()
                val endV = (g[4].ifEmpty { g[2] }).toInt()
                covers = endC > ch.chapter || (endC == ch.chapter && endV >= v)
            }
        }
        return CommNote(best.comm.getValue(cid), intro = false, range = range ?: "${ch.chapter}:${best.v}", covers = covers, verse = best.v)
    }

    /** The commentator's whole chapter, prologue (chapter 1) and introduction first (study/app.js renderCommList). */
    fun commList(ch: PassageChapter, cid: String): List<CommItem> {
        val c = ch.chapter
        val out = mutableListOf<CommItem>()
        if (c == 1) ch.prologue[cid]?.let { out += CommItem(CommItem.Kind.PROLOGUE, it, "", c * 1000, c * 1000) }
        ch.intro[cid]?.let { out += CommItem(CommItem.Kind.INTRO, it, "", c * 1000, c * 1000) }
        for (x in ch.verses) {
            val html = x.comm[cid] ?: continue
            val r = x.commRange[cid] ?: "$c:${x.v}"
            out += CommItem(CommItem.Kind.VERSE, html, r, c * 1000 + x.v, commEnd(r, c, x.v))
        }
        return out
    }

    /** The items of [items] to mark for verse [v]: the verse notes whose range covers it, else the nearest one before it. */
    fun currentItems(items: List<CommItem>, chapter: Int, v: Int): List<CommItem> {
        if (v <= 0) return emptyList()
        val sel = chapter * 1000 + v
        val hit = items.filter { it.start % 1000 != 0 && it.start <= sel && sel <= it.end }
        if (hit.isNotEmpty()) return hit
        return listOfNotNull(items.lastOrNull { it.start % 1000 != 0 && it.start <= sel })
    }

    /** End of a commentary range "c:v-c:v" / "c:v-v" as c*1000+v. */
    fun commEnd(r: String, c: Int, v: Int): Int {
        val m = RANGE.find(r) ?: return c * 1000 + v
        val g = m.groupValues
        return (g[3].ifEmpty { g[1] }).toInt() * 1000 + (g[4].ifEmpty { g[2] }).toInt()
    }

    /** A verse's cross-references, most votes first (study/app.js renderVerseXref). */
    fun crossRefs(v: PassageVerse?): List<CrossRef> = v?.xref?.sortedByDescending { it.votes } ?: emptyList()

    private val RANGE = Regex("""(\d+):(\d+)(?:\s*[-–]\s*(?:(\d+):)?(\d+))?""")

    private fun strMap(e: JsonElement?): Map<String, String> =
        (e as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap() ?: emptyMap()

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
}

/** A place in the Bible to open: book id (`Gen`), chapter, verse (0: the chapter). */
data class RefTarget(val book: String, val chapter: Int, val verse: Int)

object StudyRefs {
    /** The site's `data-r` (`Zec.3.2`, `Hos.12.2-4`, `Mat.7.13-8.1`, `Mat.5-7`): where it starts. */
    fun parseDataR(r: String): RefTarget? {
        val first = r.trim().split('-', ',').first().split('.')
        if (first.size < 2) return null
        val c = first[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val v = first.getOrNull(2)?.toIntOrNull() ?: 0
        return RefTarget(first[0], c, v)
    }

    /** A label for a `data-r` range in the site's form (`Hos 12:2–4`), with the book named by [bookName]. */
    fun label(r: String, bookName: (String) -> String): String {
        val p = r.split('.')
        val rest = p.drop(1).joinToString(":")
            .replace(Regex("""-([A-Za-z0-9]+):(\d+):"""), "–$2:") // Mat.7.13-Mat.8.1 → 7:13–8:1
            .replace(Regex("""-(\d+):"""), "–$1:")
            .replace("-", "–")
        return bookName(p[0]) + " " + rest
    }
}

/**
 * Links in study HTML, as tags the passage screen routes natively: `r:<data-r>` (a verse, the site's
 * `a.ref[data-r]`/`a.xref[data-r]`), `q:<reference text>` (an outline's `…/study/?ref=John%203%3A16`),
 * `d:<slug>|<src>` (a dictionary entry, `a.dict[data-d]`). Anything else is not a link in the app.
 */
object StudyLinks {
    private fun attr(tag: String, name: String): String? =
        Regex("""\b$name\s*=\s*(?:"([^"]*)"|'([^']*)')""").find(tag)?.let { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }
            ?.let { com.readinghisword.app.content.OutlineHtml.decode(it) }

    /** The tag for the link whose start tag (`<a …>`) is [openTag], or null. */
    fun linkFor(openTag: String): String? {
        attr(openTag, "data-r")?.takeIf { it.isNotBlank() }?.let { return "r:$it" }
        attr(openTag, "data-d")?.takeIf { it.isNotBlank() }?.let { return "d:$it|" + (attr(openTag, "data-src") ?: "") }
        val href = attr(openTag, "href") ?: return null
        val q = Regex("""[?&]ref=([^&#]*)""").find(href)?.groupValues?.get(1) ?: return null
        if (!(href.startsWith("/study") || href.startsWith("?") || Regex("""^https?://(www\.)?readinghisword\.com/study""").containsMatchIn(href))) return null
        return "q:" + runCatching { java.net.URLDecoder.decode(q, "UTF-8") }.getOrDefault(q)
    }

    /** Where a verse link goes; [parseText] reads a reference written out ("Revelation 12:10"). */
    fun target(tag: String, parseText: (String) -> RefTarget?): RefTarget? = when {
        tag.startsWith("r:") -> StudyRefs.parseDataR(tag.substring(2))
        tag.startsWith("q:") -> parseText(tag.substring(2))
        else -> null
    }
}
