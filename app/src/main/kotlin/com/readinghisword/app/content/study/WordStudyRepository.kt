package com.readinghisword.app.content.study

import android.content.Context
import com.readinghisword.core.content.AssetBundledSource
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.content.PackStore
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Reads the word-level study data from the content packs (installed, or bundled in the APK). Nothing is fetched
 * here: a pack that isn't on the device gives null, and the UI offers to download it through the content engine.
 *
 * - `study-<book slug>` (base `/study/data/<slug>/`): `<c>.json`, the interlinear words and cross-references
 * - `words` (base `/study/data/words/`): `<H|G><nn>.json`, word studies by Strong's number
 * - `audio` (base `/study/`): `audio/<Strong's>.mp3`, recorded pronunciations of each lemma
 * - `study-core` (base `/study/data/`): `meta.json`, the lexicon names and licenses
 * - KJV counts (`/study/data/extra/kjvcounts/…`) and synonyms (`/study/data/syn/…`) from whichever pack on the device
 *   carries those site paths (see [siteFile]); the feed doesn't publish them in a pack yet.
 *
 * Parsed files are cached and dropped whenever a pack is installed, updated or removed.
 */
class WordStudyRepository(val store: PackStore) {
    companion object {
        const val WORDS_PACK = "words"
        const val AUDIO_PACK = "audio"
        const val CORE_PACK = "study-core"

        fun studyPack(bookSlug: String) = "study-$bookSlug"

        @Volatile private var instance: WordStudyRepository? = null

        /** One per content folder (filesDir/content, where the content engine installs packs, plus the APK's bundled packs). */
        fun get(context: Context): WordStudyRepository = synchronized(this) {
            val root = File(context.filesDir, "content")
            instance?.takeIf { it.store.root == root } ?: WordStudyRepository(PackStore(root, AssetBundledSource(context.applicationContext.assets))).also { instance = it }
        }
    }

    private inner class Caches {
        val chapters = ConcurrentHashMap<String, StudyChapter>()
        val buckets = ConcurrentHashMap<String, JsonObject>()
        val entries = ConcurrentHashMap<String, WordEntry>()
        val siteFiles = ConcurrentHashMap<String, String>()
        val bases: Map<String, String> by lazy {
            store.availableIds().mapNotNull { id -> store.current(id)?.base?.let { id to it } }.toMap()
        }
        val meta: String? by lazy { read(CORE_PACK, "meta.json") }
    }

    @Volatile private var generation = -1L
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

    private fun read(pack: String, path: String): String? = try {
        store.open(pack, path)?.use { it.readBytes().decodeToString() }
    } catch (_: Exception) {
        null
    }

    fun hasPack(id: String): Boolean = store.current(id) != null

    fun hasStudy(bookSlug: String) = hasPack(studyPack(bookSlug))

    fun hasWords() = hasPack(WORDS_PACK)

    /** The chapter's interlinear words, or null when `study-<slug>` isn't on the device (or lacks the chapter). */
    fun chapter(bookSlug: String, c: Int): StudyChapter? {
        val key = "$bookSlug/$c"
        val cache = caches.chapters
        cache[key]?.let { return it }
        val text = read(studyPack(bookSlug), "$c.json") ?: return null
        val parsed = try {
            WordStudy.parseChapter(text)
        } catch (_: Exception) {
            return null
        }
        if (cache.size > 6) cache.clear()
        cache[key] = parsed
        return parsed
    }

    /** The word study for Strong's number [s] (normalized), or null if the words pack isn't on the device or lacks it. */
    fun word(s: String): WordEntry? {
        val c = caches
        c.entries[s]?.let { return it }
        val file = WordStudy.bucketFile(s)
        val bucket = c.buckets[file] ?: run {
            val text = read(WORDS_PACK, file) ?: return null
            val b = try {
                WordStudy.parseBucket(text)
            } catch (_: Exception) {
                return null
            }
            if (c.buckets.size > 4) c.buckets.clear()
            c.buckets[file] = b
            b
        }
        val o = bucket[s] as? JsonObject ?: return null
        return WordStudy.parseEntry(s, o).also { c.entries[s] = it }
    }

    /** meta.json's lexicons for Hebrew or Greek words. */
    fun lexicons(hebrew: Boolean): List<Lexicon> = caches.meta?.let {
        try {
            WordStudy.parseLexicons(it, hebrew)
        } catch (_: Exception) {
            null
        }
    } ?: emptyList()

    /**
     * A file of the site by its path under `/study/data/` (e.g. `extra/kjvcounts/H00.json`), from any pack on the
     * device whose base folder contains it. Lets the app use KJV counts and synonyms whichever pack the feed puts them in.
     */
    fun siteFile(rel: String): String? {
        val c = caches
        c.siteFiles[rel]?.let { return it }
        val full = "/study/data/$rel"
        for ((id, base) in c.bases) {
            if (!full.startsWith(base) || base.isEmpty()) continue
            val text = read(id, full.removePrefix(base)) ?: continue
            if (c.siteFiles.size > 8) c.siteFiles.clear()
            c.siteFiles[rel] = text
            return text
        }
        return null
    }

    fun kjvCount(s: String): KjvCount? {
        if (!WordStudy.isStrongs(s)) return null
        val text = siteFile("extra/kjvcounts/" + s.take(3) + ".json") ?: return null
        return try {
            WordStudy.parseKjvCount(text, s)
        } catch (_: Exception) {
            null
        }
    }

    fun synonyms(s: String): List<SynonymRef> {
        if (!WordStudy.isStrongs(s)) return emptyList()
        val text = siteFile("syn/bystrong.json") ?: return emptyList()
        return try {
            WordStudy.parseSynonyms(text, s)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** The recorded pronunciation of [s]'s lemma from an installed `audio` pack, or null (then the device voice is used). */
    fun audioFile(s: String): File? {
        if (store.installed(AUDIO_PACK) == null) return null
        return File(store.packDir(AUDIO_PACK), "audio/$s.mp3").takeIf { it.isFile }
    }
}
