package com.readinghisword.app.content.study

import android.annotation.SuppressLint
import android.content.Context
import com.readinghisword.app.content.ContentRepository
import com.readinghisword.app.content.Lesson
import com.readinghisword.core.content.ContentEvents
import java.util.concurrent.ConcurrentHashMap

/** Dick Clark's sections on a chapter: [here] keyed to it, in verse order; [parallel] lessons on it keyed to their other passage. */
data class DickOnChapter(val here: List<DickSection>, val parallel: List<Pair<Lesson, List<DickSection>>>, val lessons: List<Lesson>)

/**
 * The passage-level study tools' data: commentaries, cross-references, Dick Clark's outline sections,
 * dictionaries, topics, the harmony and teaching pictures. Blocking reads (call off the main thread);
 * parsed files are cached until the content engine installs, updates or removes a pack.
 */
class PassageRepository(private val context: Context, private val content: ContentRepository) {
    val files = PassageFiles(context)

    private inner class Caches {
        val commentaries by lazy { files.text("study-core", "meta.json")?.let { runCatching { PassageStudy.parseCommentaries(it) }.getOrNull() } ?: emptyList() }
        val chapters = ConcurrentHashMap<String, PassageChapter>()
        val outlines = ConcurrentHashMap<String, List<DickSection>>()
        val texts = ConcurrentHashMap<String, String>()
        val topicNames by lazy { files.text(PassageFiles.TOPICS, "topics/nave/index.json")?.let { runCatching { PassageExtras.topicNames(it) }.getOrNull() } ?: emptyMap() }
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

    /** A pack file's text, kept while small files are asked for again (topic and dictionary buckets). */
    private fun cachedText(pack: String, rel: String): String? {
        val key = "$pack/$rel"
        val c = caches.texts
        c[key]?.let { return it }
        val t = files.text(pack, rel) ?: return null
        if (c.size > 12) c.clear()
        c[key] = t
        return t
    }

    val commentaries: List<Commentary> get() = caches.commentaries

    fun hasStudy(slug: String) = files.has(PassageFiles.studyPack(slug))

    /** The study chapter, or null when the book's study pack isn't on the device (or the chapter is missing). */
    fun chapter(slug: String, c: Int): PassageChapter? {
        val key = "$slug/$c"
        val cache = caches.chapters
        cache[key]?.let { return it }
        val text = files.text(PassageFiles.studyPack(slug), "$c.json") ?: return null
        val ch = runCatching { PassageStudy.parseChapter(text) }.getOrNull() ?: return null
        if (cache.size > 6) cache.clear()
        cache[key] = ch
        return ch
    }

    /**
     * Dick Clark's outline sections on chapter [c] of the book [slug], from the bundled lessons and English outlines;
     * in the reader's interface language [lang] where its translated outlines (outlines-<lang>) are on the device.
     */
    fun dickOn(slug: String, c: Int, lang: String = "en"): DickOnChapter {
        val books = content.books
        val cands = DickClark.lessonsForChapter(content.lessons, slug, c, books)
        val per = linkedMapOf<Lesson, List<DickSection>>()
        for (l in cands) {
            per[l] = caches.outlines.getOrPut(l.id + "|" + lang) {
                val o = if (lang == "en") null else content.outline(l.id, lang)
                val en = o?.english ?: content.outlineHtml(l.id)
                en?.let { runCatching { DickClark.segment(it, l, books, if (o?.english != null) o.html else null) }.getOrNull() } ?: emptyList()
            }
        }
        val here = DickClark.sectionsOn(per.values.flatten(), slug, c)
        return DickOnChapter(here, DickClark.parallelLessons(per, here), cands)
    }

    // ---- dictionaries ----
    fun hasDict() = files.has(PassageFiles.DICT)

    fun dictLinks(slug: String, c: Int, v: Int): List<DictLink> =
        cachedText(PassageFiles.DICT, "links/$slug.json")?.let { runCatching { PassageExtras.dictLinks(it, c, v) }.getOrNull() } ?: emptyList()

    fun dictEntry(slug: String, src: String = PassageExtras.EASTON): DictEntry? {
        val buckets = if (src == PassageExtras.ISBE) cachedText(PassageFiles.DICT, "isbe/buckets.json") else null
        val file = PassageExtras.dictFile(src, slug, buckets)
        return cachedText(PassageFiles.DICT, file)?.let { runCatching { PassageExtras.dictEntry(it, slug, src) }.getOrNull() }
    }

    fun dictAliases(eastonSlug: String): Map<String, String> =
        cachedText(PassageFiles.DICT, "alias.json")?.let { runCatching { PassageExtras.aliases(it, eastonSlug) }.getOrNull() } ?: emptyMap()

    // ---- topics and the harmony ----
    fun hasTopics() = files.has(PassageFiles.TOPICS)

    fun topicsOn(slug: String, c: Int, v: Int): List<Pair<String, String>> {
        val list = cachedText(PassageFiles.TOPICS, "topics/byverse/$slug.json")?.let { runCatching { PassageExtras.topicsOn(it, c, v) }.getOrNull() } ?: return emptyList()
        val names = caches.topicNames
        return list.map { it to (names[it] ?: it) }
    }

    fun topic(slug: String): Topic? =
        cachedText(PassageFiles.TOPICS, "topics/nave/${PassageExtras.bucketOf(slug)}.json")?.let { runCatching { PassageExtras.topic(it, slug) }.getOrNull() }

    fun topicName(slug: String): String = caches.topicNames[slug] ?: slug

    fun harmony(bookId: String, c: Int, v: Int): HarmonyHit? =
        cachedText(PassageFiles.TOPICS, "extra/harmony.json")?.let { runCatching { PassageExtras.harmony(it, bookId, c, v) }.getOrNull() }

    // ---- teaching pictures ----
    fun hasImages(slug: String) = files.has(PassageFiles.imagesPack(slug))

    fun images(slug: String, c: Int, v: Int): List<StudyImage> =
        cachedText(PassageFiles.imagesPack(slug), "data/images/bypassage/$slug.json")?.let { runCatching { PassageExtras.images(it, c, v) }.getOrNull() } ?: emptyList()

    fun imageBytes(slug: String, rel: String): ByteArray? = files.bytes(PassageFiles.imagesPack(slug), rel)

    companion object {
        // Holds only the application context.
        @SuppressLint("StaticFieldLeak")
        @Volatile private var instance: PassageRepository? = null

        /** One per application (a new one if the application object changed, as between Robolectric tests). */
        fun get(context: Context, content: ContentRepository): PassageRepository {
            val app = context.applicationContext
            instance?.takeIf { it.context === app && it.content === content }?.let { return it }
            return synchronized(this) {
                instance?.takeIf { it.context === app && it.content === content } ?: PassageRepository(app, content).also { instance = it }
            }
        }
    }
}
