package com.readinghisword.app.content.study

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** A dictionary entry: [title] and its HTML (links: `a.ref[data-r]` verses, `a.dict[data-d]` other entries). */
data class DictEntry(val slug: String, val src: String, val title: String, val html: String)

/** A word of a verse's KJV text that has a dictionary entry (dict/links/<book>.json): the word, its Easton slug. */
data class DictLink(val word: String, val slug: String)

/** A Nave's topic: its lines (a label and its references; [sub] indented) and "see also" topics. */
data class Topic(val slug: String, val title: String, val items: List<TopicItem>, val see: List<String>)
data class TopicItem(val label: String, val refs: List<String>, val sub: Boolean)

/** A section of the Harmony of the Gospels covering a verse, and the parallel passages in the other Gospels. */
data class HarmonyHit(val n: String, val title: String, val part: String, val parallels: List<String>)

/** A teaching picture of a chapter (images/bypassage/<book>.json): [thumb] is a path under the images pack's base (`/study/`). */
data class StudyImage(val id: String, val title: String, val thumb: String, val v1: Int?, val v2: Int?)

/**
 * Dictionaries (Easton, Smith, ISBE), Nave's topics, the Harmony of the Gospels and teaching pictures,
 * read as the website reads them (study/app.js: applyDictLinks, openDict, openTopic, renderCurExtra).
 */
object PassageExtras {
    private val json = Json { ignoreUnknownKeys = true }

    const val EASTON = "easton"
    const val SMITH = "smith"
    const val ISBE = "isbe"
    val DICT_NAMES = linkedMapOf(
        EASTON to "Easton’s Bible Dictionary (1897)",
        SMITH to "Smith’s Bible Dictionary (1863)",
        ISBE to "International Standard Bible Encyclopedia (1915)",
    )

    /** The bucket letter of a slug (the site's bucketOf). */
    fun bucketOf(slug: String): String = slug.firstOrNull()?.takeIf { it in 'a'..'z' }?.toString() ?: "a"

    /** The file (under the dict pack) that holds [slug] in [src]; ISBE uses buckets.json for its two-letter split. */
    fun dictFile(src: String, slug: String, isbeBuckets: String?): String {
        if (src != ISBE) return "$src/${bucketOf(slug)}.json"
        val b = isbeBuckets?.let { runCatching { obj(it)?.get(slug.take(2))?.str() }.getOrNull() }
        return "isbe/${b ?: bucketOf(slug)}.json"
    }

    fun dictEntry(fileText: String, slug: String, src: String): DictEntry? {
        val e = obj(fileText)?.get(slug) as? JsonObject ?: return null
        return DictEntry(slug, src, e["h"].str() ?: slug, e["html"].str().orEmpty())
    }

    /** The other dictionaries' slugs for an Easton slug (alias.json: `{"dagon": {"smith": "dagon", "isbe": "dagon"}}`). */
    fun aliases(aliasText: String, eastonSlug: String): Map<String, String> =
        (obj(aliasText)?.get(eastonSlug) as? JsonObject)?.mapNotNull { (k, v) -> v.str()?.let { k to it } }?.toMap() ?: emptyMap()

    /** The words of verse [v] of chapter [c] with dictionary entries. */
    fun dictLinks(linksText: String, c: Int, v: Int): List<DictLink> =
        ((obj(linksText)?.get("$c") as? JsonObject)?.get("$v") as? JsonArray)?.mapNotNull { p ->
            val a = p as? JsonArray ?: return@mapNotNull null
            val w = a.getOrNull(0).str() ?: return@mapNotNull null
            val s = a.getOrNull(1).str() ?: return@mapNotNull null
            DictLink(w, s)
        } ?: emptyList()

    /** Nave's topics on verse [v] of chapter [c] (topics/byverse/<book>.json). */
    fun topicsOn(byVerseText: String, c: Int, v: Int): List<String> =
        ((obj(byVerseText)?.get("$c") as? JsonObject)?.get("$v") as? JsonArray)?.mapNotNull { it.str() } ?: emptyList()

    /** Topic names (topics/nave/index.json: `[[slug, name], …]`). */
    fun topicNames(indexText: String): Map<String, String> =
        (json.parseToJsonElement(indexText) as? JsonArray)?.mapNotNull { p ->
            val a = p as? JsonArray ?: return@mapNotNull null
            val s = a.getOrNull(0).str() ?: return@mapNotNull null
            s to (a.getOrNull(1).str() ?: s)
        }?.toMap() ?: emptyMap()

    fun topic(fileText: String, slug: String): Topic? {
        val e = obj(fileText)?.get(slug) as? JsonObject ?: return null
        return Topic(
            slug,
            e["h"].str() ?: slug,
            (e["items"] as? JsonArray)?.mapNotNull { it ->
                val a = it as? JsonArray ?: return@mapNotNull null
                TopicItem(
                    a.getOrNull(0).str().orEmpty(),
                    (a.getOrNull(1) as? JsonArray)?.mapNotNull { r -> r.str() } ?: emptyList(),
                    a.getOrNull(2)?.let { s -> (s as? JsonPrimitive)?.let { p -> p.contentOrNull != null && p.content != "0" && p.content != "false" } } ?: false,
                )
            } ?: emptyList(),
            (e["see"] as? JsonArray)?.mapNotNull { it.str() } ?: emptyList(),
        )
    }

    /** One harmony reference ("Mat.5-7", "Luk.6.17-49", "Mat.7.13-8.1") as a span of c*1000+v; null if it isn't one. */
    private fun span(one: String): IntArray? {
        val p = one.split('.')
        if (p.size == 2) {
            val m = Regex("""^(\d+)(?:-(\d+))?$""").find(p[1]) ?: return null
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].ifEmpty { null }?.toInt() ?: a
            return intArrayOf(a * 1000, b * 1000 + 999)
        }
        val m = Regex("""^(\d+)\.(\d+)(?:-(?:(\d+)\.)?(\d+))?$""").find(p.drop(1).joinToString(".")) ?: return null
        val g = m.groupValues
        val c1 = g[1].toInt()
        val v1 = g[2].toInt()
        val end = if (g[4].isNotEmpty()) (g[3].ifEmpty { g[1] }).toInt() * 1000 + g[4].toInt() else c1 * 1000 + v1
        return intArrayOf(c1 * 1000 + v1, end)
    }

    /** The harmony section on verse [v] of chapter [c] of Gospel [bookId] (Mat, Mrk, Luk, Jhn), with its subsection's parallels. */
    fun harmony(harmonyText: String, bookId: String, c: Int, v: Int): HarmonyHit? {
        if (bookId !in setOf("Mat", "Mrk", "Luk", "Jhn")) return null
        val abs = c * 1000 + v
        fun refs(o: JsonObject?): Map<String, String> = (o?.get("refs") as? JsonObject)?.mapNotNull { (k, x) -> x.str()?.let { k to it } }?.toMap() ?: emptyMap()
        fun covers(r: Map<String, String>): Boolean =
            r[bookId]?.split(',')?.any { one -> span(one)?.let { abs >= it[0] && abs <= it[1] } == true } == true
        val sections = (obj(harmonyText)?.get("sections") as? JsonArray) ?: return null
        for (s in sections) {
            val so = s as? JsonObject ?: continue
            val r = refs(so)
            if (!covers(r)) continue
            val use = (so["sub"] as? JsonArray)?.map { refs(it as? JsonObject) }?.firstOrNull { covers(it) } ?: r
            val others = use.filterKeys { it != bookId }.values.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
            return HarmonyHit(so["n"].str().orEmpty(), so["title"].str().orEmpty(), so["part"].str().orEmpty(), others)
        }
        return null
    }

    /** Teaching pictures of chapter [c] for verse [v] (0: all of the chapter's), at most [max]. */
    fun images(byPassageText: String, c: Int, v: Int, max: Int = 8): List<StudyImage> {
        val list = (obj(byPassageText)?.get("$c") as? JsonArray) ?: return emptyList()
        return list.mapNotNull { p ->
            val a = p as? JsonArray ?: return@mapNotNull null
            StudyImage(
                a.getOrNull(0).str() ?: return@mapNotNull null,
                a.getOrNull(1).str().orEmpty(),
                a.getOrNull(2).str()?.removePrefix("/study/") ?: return@mapNotNull null,
                (a.getOrNull(3) as? JsonPrimitive)?.intOrNull,
                (a.getOrNull(4) as? JsonPrimitive)?.intOrNull,
            )
        }.filter { v <= 0 || it.v1 == null || (v >= it.v1 && v <= (it.v2 ?: 999)) }.take(max)
    }

    private fun obj(text: String): JsonObject? = json.parseToJsonElement(text) as? JsonObject

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull
}
