package com.readinghisword.app.content

import android.content.Context
import com.readinghisword.core.content.ContentEvents
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class Series(val slug: String, val title: String, val order: Int, val count: Int, val current: Boolean)

/** One lesson (search.json): `id` is the Google Doc id, stable across renames; reader data refers to it. */
data class Lesson(
    val id: String,
    val path: String,
    val passage: String,
    val heading: String,
    val seriesTitle: String,
    val seriesSlug: String,
    val date: String,
) {
    val title: String get() = if (heading.isNotEmpty()) "$passage — $heading" else passage
    val url: String get() = "https://readinghisword.com$path"
}

data class BibleBook(val id: String, val slug: String, val name: String, val chapters: Int, val testament: String)

/**
 * Read-only access to content packs (docs/kit/02-ARCHITECTURE.md, "Content is packs").
 * A pack installed in filesDir/content/<pack>/ (complete, with its pack.json) wins over the copy bundled
 * in the APK's assets, so downloaded updates replace bundled content without an app release. Parsed data
 * is cached and dropped whenever the content engine installs, updates or removes a pack.
 */
class ContentRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val installedRoot = File(context.filesDir, "content")

    /**
     * The installed copy of a pack, if one is complete (the content engine writes pack.json last and swaps
     * the folder in atomically), else null and the bundled copy is used.
     */
    private fun installedDir(pack: String): File? =
        File(installedRoot, pack).takeIf { File(it, "pack.json").isFile }

    private fun openBytes(pack: String, rel: String): ByteArray? {
        installedDir(pack)?.let { dir -> return File(dir, rel).takeIf { it.isFile }?.readBytes() }
        return try {
            context.assets.open("content/$pack/$rel").use { it.readBytes() }
        } catch (_: java.io.IOException) {
            null
        }
    }

    private fun open(pack: String, rel: String): String? = openBytes(pack, rel)?.decodeToString()

    /** Everything parsed from packs. Replaced wholesale when a pack is installed, updated or removed. */
    private inner class Caches {
        val series: List<Series> by lazy { loadSeries() }
        val lessons: List<Lesson> by lazy { loadLessons() }
        val lessonById: Map<String, Lesson> by lazy { lessons.associateBy { it.id } }
        val books: List<BibleBook> by lazy { loadBooks() }
        val bible = ConcurrentHashMap<String, Map<Int, List<Pair<Int, String>>>>()
    }

    @Volatile private var generation = ContentEvents.generation.value
    @Volatile private var cachesRef = Caches()

    private val caches: Caches
        get() {
            val g = ContentEvents.generation.value
            if (g != generation) {
                generation = g
                cachesRef = Caches()
            }
            return cachesRef
        }

    val series: List<Series> get() = caches.series
    val lessons: List<Lesson> get() = caches.lessons
    val books: List<BibleBook> get() = caches.books

    private fun loadSeries(): List<Series> {
        val text = open("lessons-index", "series.json") ?: return emptyList()
        return json.parseToJsonElement(text).jsonArray.map {
            val o = it.jsonObject
            Series(
                slug = o.str("slug"),
                title = o.str("title"),
                order = o["order"]?.jsonPrimitive?.int ?: 0,
                count = o["n"]?.jsonPrimitive?.int ?: 0,
                current = o["current"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }.sortedBy { it.order }
    }

    private fun loadLessons(): List<Lesson> {
        val text = open("lessons-index", "search.json") ?: return emptyList()
        return json.parseToJsonElement(text).jsonArray.map {
            val o = it.jsonObject
            Lesson(o.str("id"), o.str("u"), o.str("p"), o.str("h"), o.str("s"), o.str("ss"), o.str("d"))
        }
    }

    fun lesson(id: String): Lesson? = caches.lessonById[id]

    /** Lessons of a series in teaching order (by date, as the site orders them). */
    fun lessonsIn(seriesSlug: String): List<Lesson> = lessons.filter { it.seriesSlug == seriesSlug }.sortedBy { it.date }

    fun newestLesson(): Lesson? = lessons.maxByOrNull { it.date }

    /** The outline fragment (`<article class="card outline">…`) with Dick's figures already in place. */
    fun outlineHtml(id: String): String? = open("outlines-en", "$id.html")

    fun figureFile(rel: String): ByteArray? = openBytes("figures", rel)

    private fun loadBooks(): List<BibleBook> {
        val text = open("meta", "meta.json") ?: return emptyList()
        return json.parseToJsonElement(text).jsonObject.getValue("books").jsonArray.map {
            val o = it.jsonObject
            BibleBook(o.str("id"), o.str("slug"), o.str("name"), o.getValue("chapters").jsonPrimitive.int, o.str("t"))
        }
    }

    fun book(idOrSlug: String): BibleBook? = books.firstOrNull { it.id == idOrSlug || it.slug == idOrSlug }

    /** A Bible book from a version pack: chapter → verses in order. `null` if the version isn't installed. */
    fun bibleBook(version: String, bookId: String): Map<Int, List<Pair<Int, String>>>? {
        val key = "$version/$bookId"
        val bibleCache = caches.bible
        bibleCache[key]?.let { return it }
        val text = open("bible-$version", "$bookId.json") ?: return null
        val parsed = json.parseToJsonElement(text).jsonObject.entries.associate { (c, verses) ->
            c.toInt() to verses.jsonObject.entries.map { (v, t) -> v.toInt() to t.jsonPrimitive.content }.sortedBy { it.first }
        }
        if (bibleCache.size > 8) bibleCache.clear()
        bibleCache[key] = parsed
        return parsed
    }

    fun chapter(version: String, bookId: String, chapter: Int): List<Pair<Int, String>>? = bibleBook(version, bookId)?.get(chapter)

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.content ?: ""

    @Suppress("unused")
    private fun JsonObject.bool(k: String) = this[k]?.jsonPrimitive?.boolean ?: false
}
