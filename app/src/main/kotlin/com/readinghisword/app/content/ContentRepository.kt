package com.readinghisword.app.content

import android.content.Context
import com.readinghisword.core.content.ContentEvents
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class Series(val slug: String, val title: String, val order: Int, val count: Int, val current: Boolean)

/** A lesson's passage and heading in another interface language (lessons/index.json, `translated`). */
data class LessonText(val passage: String, val heading: String)

/**
 * One lesson (lessons/index.json in the lessons-index pack; search.json before it): `id` is the Google Doc id,
 * stable across renames; reader data refers to it. [order] is its place in its series (1, 2, …; 0 if unknown).
 */
data class Lesson(
    val id: String,
    val path: String,
    val passage: String,
    val heading: String,
    val seriesTitle: String,
    val seriesSlug: String,
    val date: String,
    val order: Int = 0,
    val translated: Map<String, LessonText> = emptyMap(),
) {
    val title: String get() = if (heading.isNotEmpty()) "$passage — $heading" else passage
    val url: String get() = "https://readinghisword.com$path"

    /** The passage as the site shows it in interface language [lang] (English if there's no translation). */
    fun passageIn(lang: String): String = translated[lang]?.passage?.takeIf { it.isNotEmpty() } ?: passage

    /** The heading in [lang]; empty when the lesson has none. */
    fun headingIn(lang: String): String = if (heading.isEmpty()) "" else translated[lang]?.heading?.takeIf { it.isNotEmpty() } ?: heading

    fun titleIn(lang: String): String = headingIn(lang).let { h -> if (h.isNotEmpty()) "${passageIn(lang)} — $h" else passageIn(lang) }
}

/** One interface language in the feed's `ui/index.json`: its default Bible (an id of bibles.json) and outline language. */
data class UiLang(val code: String, val defaultBible: String, val outlines: String)

/**
 * A Bible the server stores (`bibles.json` in the ui pack). [dir] is the pack id suffix (`bible-<dir>`); show
 * [notice] with the text, and the license matters when it isn't `public-domain` (CC BY-SA and the like).
 */
data class BibleInfo(
    val id: String,
    val dir: String,
    val lang: String,
    val name: String,
    val short: String,
    val notice: String,
    val license: String,
    val scope: String?,
    val defaultFor: List<String>,
) {
    val publicDomain: Boolean get() = license == "public-domain"
}

/** A lesson's outline as the reader shows it: [html] in [lang], with [english] as the original when it's a translation. */
data class Outline(val html: String, val lang: String, val english: String?) {
    val translated: Boolean get() = english != null
}

data class BibleBook(val id: String, val slug: String, val name: String, val chapters: Int, val testament: String)

/**
 * Read-only access to content packs (docs/kit/02-ARCHITECTURE.md, "Content is packs"), laid out as the feed's
 * packs (readinghisword.com docs/app-feed.md): every file at its pack-list path, which is its URL under the
 * pack's base. The packs read here:
 *
 * - `lessons-index` (base `/`): `series.json`, `search.json`, `app/v1/lessons/index.json`
 * - `outlines-en` (base `/app/v1/lessons/en/`): `<docId>.html`, the outline without figures
 * - `outlines-<lang>` (base `/study/data/outlines/<lang>/`): `lessons~<slug>.html` (translated, from the lesson URL)
 * - `figures` (base `/study/`): `data/dick-figures.json`, `figures/<file>`
 * - `ui` (base `/app/v1/`): `ui/index.json`, `bibles.json`
 * - `study-core` (base `/study/data/`): `meta.json`
 * - `bible-<dir>` (base `/study/<dir>/`): `<Book>.json`
 *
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

    /** Ids of the packs bundled in the APK (content/bundled.json). */
    private val bundledIds: List<String> by lazy {
        try {
            val text = context.assets.open("content/bundled.json").use { it.readBytes().decodeToString() }
            json.parseToJsonElement(text).jsonObject["packs"]?.jsonArray?.mapNotNull { (it as? JsonObject)?.str("id")?.takeIf { id -> id.isNotEmpty() } }
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Every pack the reader can open: installed ones and bundled ones. */
    private fun packIds(): List<String> {
        val installed = installedRoot.listFiles()?.filter { !it.name.startsWith(".") && File(it, "pack.json").isFile }?.map { it.name } ?: emptyList()
        return (installed + bundledIds).distinct()
    }

    /** Everything parsed from packs. Replaced wholesale when a pack is installed, updated or removed. */
    private inner class Caches {
        val series: List<Series> by lazy { loadSeries() }
        val lessons: List<Lesson> by lazy { loadLessons() }
        val lessonById: Map<String, Lesson> by lazy { lessons.associateBy { it.id } }
        val books: List<BibleBook> by lazy { loadBooks() }
        val figures: Map<String, List<OutlineHtml.Figure>> by lazy { loadFigures() }
        val uiLangs: List<UiLang> by lazy { loadUiLangs() }
        val bibles: List<BibleInfo> by lazy { loadBibles() }
        val packIds: List<String> by lazy { packIds() }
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

    /** The feed's lessons/index.json, in the site's series order; search.json if the pack predates it. */
    private fun loadLessons(): List<Lesson> {
        open("lessons-index", LESSON_INDEX)?.let { text ->
            return json.parseToJsonElement(text).jsonArray.map {
                val o = it.jsonObject
                Lesson(
                    id = o.str("id"),
                    path = o.str("url"),
                    passage = o.str("passage"),
                    heading = o.str("heading"),
                    seriesTitle = o.str("seriesTitle"),
                    seriesSlug = o.str("series"),
                    date = o.str("date"),
                    order = o["order"]?.jsonPrimitive?.intOrNull ?: 0,
                    translated = (o["translated"] as? JsonObject)?.mapNotNull { (lang, t) ->
                        (t as? JsonObject)?.let { lang to LessonText(it.str("passage"), it.str("heading")) }
                    }?.toMap() ?: emptyMap(),
                )
            }
        }
        val text = open("lessons-index", "search.json") ?: return emptyList()
        return json.parseToJsonElement(text).jsonArray.map {
            val o = it.jsonObject
            Lesson(o.str("id"), o.str("u"), o.str("p"), o.str("h"), o.str("s"), o.str("ss"), o.str("d"))
        }
    }

    fun lesson(id: String): Lesson? = caches.lessonById[id]

    /** The lesson whose site page is [path] ("/lessons/<slug>/"), for links to readinghisword.com. */
    fun lessonIdForPath(path: String): String? = lessons.firstOrNull { it.path == path }?.id

    fun seriesExists(slug: String): Boolean = series.any { it.slug == slug }

    /** Lessons of a series in teaching order (the index's order, as the site lists them; else by date). */
    fun lessonsIn(seriesSlug: String): List<Lesson> =
        lessons.filter { it.seriesSlug == seriesSlug }.sortedWith(compareBy<Lesson> { it.order }.thenBy { it.date })

    fun newestLesson(): Lesson? = lessons.maxByOrNull { it.date }

    private fun loadFigures(): Map<String, List<OutlineHtml.Figure>> = try {
        open("figures", FIGURES_JSON)?.let { OutlineHtml.parseFigures(it) } ?: emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }

    /** The English outline fragment (`<article class="card outline">…`) with Dick's figures in place, as the site shows it. */
    fun outlineHtml(id: String): String? {
        val html = open("outlines-en", "$id.html") ?: return null
        val figs = lesson(id)?.let { caches.figures[it.path] } ?: return html
        return OutlineHtml.placeFigures(html, figs)
    }

    /**
     * The outline for a reader of interface language [lang]: the translated outline from `outlines-<lang>` when that
     * pack is on the device and has this lesson (Portugal reads the Brazilian outlines, per ui/index.json), with the
     * English original alongside; else the English outline.
     */
    fun outline(id: String, lang: String): Outline? {
        val lesson = lesson(id)
        val outlinesLang = outlinesLangFor(lang)
        if (lesson != null && outlinesLang != "en") {
            val tr = open("outlines-" + outlinesLang.lowercase(), translatedOutlineFile(lesson.path))
            val en = open("outlines-en", "$id.html")
            if (tr != null && en != null) {
                val figs = caches.figures[lesson.path] ?: emptyList()
                val (enHtml, trHtml) = OutlineHtml.placeFigures(en, tr, figs)
                return Outline(trHtml, outlinesLang, enHtml)
            }
        }
        return outlineHtml(id)?.let { Outline(it, "en", null) }
    }

    fun figureFile(rel: String): ByteArray? = openBytes("figures", rel)

    /** A file of the plans pack (`mcheyne.json`), installed or bundled. */
    fun planFile(name: String): String? = open("plans", name)

    private fun loadUiLangs(): List<UiLang> = try {
        open("ui", "ui/index.json")?.let { text ->
            json.parseToJsonElement(text).jsonObject.getValue("langs").jsonArray.map {
                val o = it.jsonObject
                UiLang(o.str("code"), o.str("defaultBible"), o.str("outlines").ifEmpty { o.str("code") })
            }
        } ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    /** The feed's entry for interface language [lang] (default Bible, outline language), if the ui pack has one. */
    fun uiLang(lang: String): UiLang? = caches.uiLangs.firstOrNull { it.code == lang }

    /** The outline language for interface language [lang]: `pt-PT` reads `pt`, as on the site. */
    fun outlinesLangFor(lang: String): String = uiLang(lang)?.outlines ?: if (lang == "pt-PT") "pt" else lang

    private fun loadBibles(): List<BibleInfo> = try {
        open("ui", "bibles.json")?.let { text ->
            json.parseToJsonElement(text).jsonObject.getValue("bibles").jsonArray.map {
                val o = it.jsonObject
                BibleInfo(
                    id = o.str("id"),
                    dir = o.str("dir"),
                    lang = o.str("lang"),
                    name = o.str("name"),
                    short = o.str("short").ifEmpty { o.str("id") },
                    notice = o.str("notice"),
                    license = o.str("license").ifEmpty { "public-domain" },
                    scope = (o["scope"] as? JsonPrimitive)?.contentOrNull,
                    defaultFor = (o["defaultFor"] as? JsonArray)?.mapNotNull { d -> (d as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                )
            }
        } ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    /** Every Bible the feed lists (bibles.json), whether on the device or not. */
    val bibles: List<BibleInfo> get() = caches.bibles

    /** The catalog entry for a Bible pack's [dir], or a bare one when the catalog doesn't list it. */
    fun bibleInfo(dir: String): BibleInfo = caches.bibles.firstOrNull { it.dir == dir }
        ?: BibleInfo(dir.uppercase(), dir, "", dir.uppercase(), dir.uppercase(), "", "public-domain", null, emptyList())

    /** The pack dir of interface language [lang]'s default Bible (ui/index.json's defaultBible, else bibles.json's defaultFor). */
    fun languageDefaultBible(lang: String): String? {
        val id = uiLang(lang)?.defaultBible
        return caches.bibles.firstOrNull { it.id == id }?.dir ?: caches.bibles.firstOrNull { lang in it.defaultFor }?.dir
    }

    /** The Bibles on this device (bundled or downloaded), in the catalog's order. */
    fun availableBibles(): List<BibleInfo> {
        val dirs = caches.packIds.filter { it.startsWith("bible-") }.map { it.removePrefix("bible-") }.toSet()
        val order = caches.bibles.map { it.dir }
        return dirs.sortedWith(compareBy<String> { order.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }.thenBy { it }).map { bibleInfo(it) }
    }

    private fun loadBooks(): List<BibleBook> {
        val text = open("study-core", "meta.json") ?: return emptyList()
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

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""

    companion object {
        /** In the lessons-index pack (base `/`). */
        const val LESSON_INDEX = "app/v1/lessons/index.json"

        /** In the figures pack (base `/study/`). */
        const val FIGURES_JSON = "data/dick-figures.json"

        /** A translated outline's file in `outlines-<lang>`: the lesson URL without its slashes, `/` → `~` (study/app.js). */
        fun translatedOutlineFile(lessonPath: String): String = lessonPath.trim('/').replace('/', '~') + ".html"
    }
}
