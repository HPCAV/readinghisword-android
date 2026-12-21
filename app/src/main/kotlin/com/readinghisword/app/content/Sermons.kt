package com.readinghisword.app.content

import android.annotation.SuppressLint
import android.content.Context
import com.readinghisword.core.content.ContentEvents
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * One entry of the site's sermons-by-passage lists (`/study/data/sermons/<book-slug>.json`,
 * `{"<chapter>": [{id, title, ref, v1, v2, vol, no, by, url?, lang?, refEn?, kind?}]}`, study/app.js
 * renderSermons). [v1]/[v2] are 0 when the sermon is on the whole chapter. [url] is set for sermons the site
 * still opens at CCEL (not stored on readinghisword.com); [lang] for sermons written in another language
 * than English; [letter] for the church fathers' letters, listed apart.
 */
data class Sermon(
    val id: String,
    val title: String,
    val ref: String,
    val refEn: String,
    val v1: Int,
    val v2: Int,
    val vol: String,
    val no: String,
    val by: String,
    val url: String?,
    val lang: String?,
    val letter: Boolean,
) {
    /** The id's prefix (`spurgeon` for `spurgeon-0660`): the feed groups sermon files into `sermons-by-<prefix>`. */
    val collection: String get() = id.substringBeforeLast('-')

    /** On verse [v], as the site decides it: `v1 || 1 ≤ v ≤ v2 || v1 || 999` (a whole-chapter sermon is on every verse). */
    fun covers(v: Int): Boolean {
        val lo = if (v1 > 0) v1 else 1
        val hi = if (v2 > 0) v2 else if (v1 > 0) v1 else 999
        return v in lo..hi
    }

    /** "No. 2680" ([numbered] formats it) for numbered sermons; other collections' numbers ("Letter XXXIX") as they are. */
    fun number(numbered: (String) -> String): String = when {
        no.isEmpty() -> ""
        no[0].isDigit() -> numbered(no)
        else -> no
    }
}

/** A chapter's sermons for one reader, in the site's order: sermons on the chosen verse first, letters apart. */
data class SermonGroups(
    /** Sermons (not letters) on the chosen verse. Empty when no verse is chosen. */
    val onVerse: List<Sermon>,
    /** The chapter's other sermons. */
    val other: List<Sermon>,
    /** Letters, those on the verse first. */
    val letters: List<Sermon>,
    /** Whether anything (sermon or letter) is on the chosen verse: the site then titles the lists with the verse. */
    val anyOnVerse: Boolean,
) {
    val isEmpty: Boolean get() = onVerse.isEmpty() && other.isEmpty() && letters.isEmpty()
}

/** Where a sermon's text is: a file in a pack, or (sermons the site still opens at CCEL) a web page. */
sealed interface SermonSource {
    /** [pack] holds [path] (relative to its base, `/study/sermons/` or `/study/sermons/<lang>/`). [lang] is the text's language. */
    data class Pack(val pack: String, val path: String, val lang: String, val translated: Boolean) : SermonSource

    data class Web(val url: String) : SermonSource
}

/** The parsing and ordering rules, kept apart from Android so they are tested on the JVM. */
object SermonIndex {
    private val json = Json { ignoreUnknownKeys = true }
    private val ID = Regex("^[a-z][a-z0-9-]*-[0-9]+[a-z]?$")

    /** Parses a book's list: chapter → sermons, in the file's order. Bad entries are skipped. */
    fun parseBook(text: String): Map<Int, List<Sermon>> {
        val root = json.parseToJsonElement(text) as? JsonObject ?: return emptyMap()
        return root.entries.mapNotNull { (c, arr) ->
            val ch = c.toIntOrNull() ?: return@mapNotNull null
            ch to ((arr as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::sermon) } ?: emptyList())
        }.toMap()
    }

    private fun sermon(o: JsonObject): Sermon? {
        val id = o.str("id")
        if (!ID.matches(id)) return null
        return Sermon(
            id = id,
            title = o.str("title"),
            ref = o.str("ref"),
            refEn = o.str("refEn").ifEmpty { o.str("ref") },
            v1 = (o["v1"] as? JsonPrimitive)?.intOrNull ?: 0,
            v2 = (o["v2"] as? JsonPrimitive)?.intOrNull ?: 0,
            vol = o.str("vol"),
            no = o.str("no"),
            by = o.str("by").ifEmpty { "C. H. Spurgeon" },
            url = o.str("url").takeIf { it.startsWith("https://") },
            lang = o.str("lang").takeIf { it.isNotEmpty() },
            letter = o.str("kind") == "letter",
        )
    }

    /** A translation list (`/study/data/sermons/<lang>.json`): the ids of the sermons translated into that language. */
    fun parseTranslated(text: String): Set<String> =
        (json.parseToJsonElement(text) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet() ?: emptySet()

    private val LANG_FILE = Regex("^([a-z]{2,3}(?:-[a-z0-9]{2,8})?)\\.json$")

    /**
     * The languages with translated sermons, from the sermons-index pack's file paths: every `<lang>.json` that isn't a
     * book's list (study/app.js trSet; the site adds languages as files, e.g. `es.json`, `ar.json`). Sorted.
     */
    fun translationLangs(paths: Collection<String>): List<String> = paths.mapNotNull { p ->
        LANG_FILE.matchEntire(p)?.groupValues?.get(1)?.takeIf { it !in SermonRepository.BOOK_SLUGS && it != "en" }
    }.distinct().sorted()

    /** The language the site matches sermons against: the interface language without its region (`pt-PT` → `pt`). */
    fun readerLang(code: String): String = code.substringBefore('-').lowercase()

    /**
     * The sermons a reader of [lang] sees (Dick, Dec 17, 2026): sermons written in their language, plus, for English
     * readers, the English sermons, and for readers whose language has translations ([translated], e.g. Hindi), the
     * English sermons translated into it. [allLanguages] shows every sermon (an app option; the site has none).
     */
    fun forReader(list: List<Sermon>, lang: String, translated: Set<String>?, allLanguages: Boolean = false): List<Sermon> {
        if (allLanguages) return list
        val rl = readerLang(lang)
        return list.filter { x -> if (x.lang != null) x.lang == rl else rl == "en" || translated?.contains(x.id) == true }
    }

    /** Orders a chapter's [list] for [verse] (0: none chosen), as the site's Sermons box does. */
    fun group(list: List<Sermon>, verse: Int): SermonGroups {
        val (on, other) = if (verse > 0) list.partition { it.covers(verse) } else emptyList<Sermon>() to list
        val sorted = on + other
        return SermonGroups(
            onVerse = on.filter { !it.letter },
            other = other.filter { !it.letter },
            letters = sorted.filter { it.letter },
            anyOnVerse = on.isNotEmpty(),
        )
    }

    /**
     * Where [s] is for a reader of [lang]: the translation (`sermons-<lang>`, `/study/sermons/<lang>/<id>.html`) when the
     * reader's language has one; else the English or original-language page in `sermons-by-<prefix>`; else, for the
     * sermons the site sends to CCEL, that page. [english] asks for the original even when there is a translation.
     */
    fun source(s: Sermon, lang: String, translated: Set<String>?, english: Boolean = false): SermonSource {
        val rl = readerLang(lang)
        if (!english && s.lang == null && rl != "en" && translated?.contains(s.id) == true) {
            return SermonSource.Pack("sermons-$rl", "${s.id}.html", rl, translated = true)
        }
        s.url?.let { return SermonSource.Web(it) }
        return SermonSource.Pack("sermons-by-${s.collection}", "${s.id}.html", s.lang ?: "en", translated = false)
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
}

/**
 * Read-only access to the sermon and bio packs (docs/kit/04-CONTENT-FEED.md):
 *
 * - `sermons-index` (base `/study/data/sermons/`): `<book-slug>.json`, `<lang>.json` (translated ids)
 * - `sermons-by-<prefix>` (base `/study/sermons/`): `<id>.html`
 * - `sermons-<lang>` (base `/study/sermons/<lang>/`): `<id>.html`
 * - `bios` (base `/study/`): `preachers/[<lang>/]<id>.html`, `commentators/[<lang>/]<id>.html`, portraits
 *
 * Like [ContentRepository], an installed pack (with its pack.json) wins over a bundled copy, and parsed lists
 * are dropped whenever the content engine changes a pack.
 */
class SermonRepository(private val context: Context) {
    private val installedRoot = File(context.filesDir, "content")

    private fun installedDir(pack: String): File? = File(installedRoot, pack).takeIf { File(it, "pack.json").isFile }

    private fun bundled(pack: String): Boolean = try {
        context.assets.open("content/$pack/pack.json").close()
        true
    } catch (_: java.io.IOException) {
        false
    }

    /** Whether [pack] is on the device (downloaded, or bundled in the APK). */
    fun has(pack: String): Boolean = installedDir(pack) != null || bundled(pack)

    /** A file of [pack], or null when the pack or the file isn't on the device. [rel] never leaves the pack's folder. */
    fun bytes(pack: String, rel: String): ByteArray? {
        if (rel.isEmpty() || rel.startsWith("/") || rel.split('/').any { it == ".." || it.isEmpty() }) return null
        installedDir(pack)?.let { dir -> return File(dir, rel).takeIf { it.isFile }?.readBytes() }
        return try {
            context.assets.open("content/$pack/$rel").use { it.readBytes() }
        } catch (_: java.io.IOException) {
            null
        }
    }

    fun text(pack: String, rel: String): String? = bytes(pack, rel)?.decodeToString()

    private inner class Caches {
        val books = ConcurrentHashMap<String, Map<Int, List<Sermon>>>()
        val translated = ConcurrentHashMap<String, Set<String>>()
        val byId: Map<String, Pair<String, Int>> by lazy { indexIds() }
        val translationLangs: List<String> by lazy { loadTranslationLangs() }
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

    val hasIndex: Boolean get() = has(INDEX)

    /** A book's sermons by chapter (empty when the index isn't on the device or has none for the book). */
    fun book(slug: String): Map<Int, List<Sermon>> {
        val c = caches
        c.books[slug]?.let { return it }
        val parsed = text(INDEX, "$slug.json")?.let { runCatching { SermonIndex.parseBook(it) }.getOrNull() } ?: emptyMap()
        c.books[slug] = parsed
        return parsed
    }

    fun chapter(slug: String, chapter: Int): List<Sermon> = book(slug)[chapter] ?: emptyList()

    /** Ids translated into the reader's language, or null when the site has no translations into it. */
    fun translated(lang: String): Set<String>? {
        val rl = SermonIndex.readerLang(lang)
        if (rl == "en") return null
        val c = caches
        c.translated[rl]?.let { return it.takeIf { s -> s.isNotEmpty() } }
        val set = text(INDEX, "$rl.json")?.let { runCatching { SermonIndex.parseTranslated(it) }.getOrNull() } ?: emptySet()
        c.translated[rl] = set
        return set.takeIf { it.isNotEmpty() }
    }

    /** Languages with translated sermons whose lists say [id] is translated (for "also in" links). */
    fun translationsOf(id: String): List<String> = translationLangs().filter { translated(it)?.contains(id) == true }

    /**
     * The languages the sermons-index pack on the device has translation lists for (`<lang>.json`), read from the pack's
     * file list, so a language the site adds works once the pack updates. Empty when the pack isn't on the device.
     */
    fun translationLangs(): List<String> = caches.translationLangs

    private fun loadTranslationLangs(): List<String> {
        val list = text(INDEX, "pack.json") ?: return emptyList()
        return runCatching {
            val files = Json.parseToJsonElement(list) as? JsonObject ?: return emptyList()
            val paths = (files["files"] as? JsonArray)?.mapNotNull { ((it as? JsonObject)?.get("p") as? JsonPrimitive)?.contentOrNull }
            SermonIndex.translationLangs(paths ?: emptyList())
        }.getOrDefault(emptyList())
    }

    /** Finds a sermon by id: in [slug]'s [chapter] when given, else in the whole index (read once, then kept). */
    fun find(id: String, slug: String? = null, chapter: Int = 0): Sermon? {
        if (slug != null && chapter > 0) chapter(slug, chapter).firstOrNull { it.id == id }?.let { return it }
        if (slug != null) book(slug).values.flatten().firstOrNull { it.id == id }?.let { return it }
        val (s, c) = caches.byId[id] ?: return null
        return chapter(s, c).firstOrNull { it.id == id }
    }

    private fun indexIds(): Map<String, Pair<String, Int>> {
        val m = HashMap<String, Pair<String, Int>>()
        BOOK_SLUGS.forEach { slug -> book(slug).forEach { (c, list) -> list.forEach { m.putIfAbsent(it.id, slug to c) } } }
        return m
    }

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile private var instance: SermonRepository? = null

        /** One per application (it only holds the application context; tests make a new application each time). */
        fun get(context: Context): SermonRepository {
            val appContext = context.applicationContext
            instance?.takeIf { it.context === appContext }?.let { return it }
            return synchronized(this) {
                instance?.takeIf { it.context === appContext } ?: SermonRepository(appContext).also { instance = it }
            }
        }

        const val INDEX = "sermons-index"
        const val BIOS = "bios"

        /** The index's file names: the site's book slugs. */
        val BOOK_SLUGS = listOf(
            "genesis", "exodus", "leviticus", "numbers", "deuteronomy", "joshua", "judges", "ruth", "1-samuel", "2-samuel",
            "1-kings", "2-kings", "1-chronicles", "2-chronicles", "ezra", "nehemiah", "esther", "job", "psalms", "proverbs",
            "ecclesiastes", "song-of-songs", "isaiah", "jeremiah", "lamentations", "ezekiel", "daniel", "hosea", "joel", "amos",
            "obadiah", "jonah", "micah", "nahum", "habakkuk", "zephaniah", "haggai", "zechariah", "malachi",
            "matthew", "mark", "luke", "john", "acts", "romans", "1-corinthians", "2-corinthians", "galatians", "ephesians",
            "philippians", "colossians", "1-thessalonians", "2-thessalonians", "1-timothy", "2-timothy", "titus", "philemon",
            "hebrews", "james", "1-peter", "2-peter", "1-john", "2-john", "3-john", "jude", "revelation",
        )
    }
}
