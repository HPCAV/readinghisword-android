package com.readinghisword.app.content

import android.content.Context
import androidx.core.content.edit
import com.readinghisword.core.content.ContentEngine
import com.readinghisword.core.content.ManifestPack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The sermon packs' place in the feed, and the reader's sermon options.
 *
 * `auto` packs (docs/app-feed.md): the sermon lists (`sermons-index`, about 3 MB) are queued once through the content
 * engine on launch, like the reader's language packs, so the Wi‑Fi rule applies and Downloads shows progress. Auto
 * packs over the engine's large-pack size (the bios, about 33 MB of portraits and pages) are not fetched behind the
 * reader's back: the app offers them where they are needed.
 */
class SermonPacks(context: Context) {
    private val prefs = context.getSharedPreferences("sermons", Context.MODE_PRIVATE)
    private val _allLanguages = MutableStateFlow(prefs.getBoolean(KEY_ALL_LANGS, false))

    /** "Sermons in other languages": list every sermon, not only those in the reader's language (the site's rule). */
    val allLanguages: StateFlow<Boolean> = _allLanguages.asStateFlow()

    fun setAllLanguages(on: Boolean) {
        prefs.edit { putBoolean(KEY_ALL_LANGS, on) }
        _allLanguages.value = on
    }

    /**
     * Queues the feed's small `auto` sermon packs that aren't on the device, once each (one the reader removes later
     * isn't brought back). Returns the ids queued, or null when the feed couldn't be reached (the next launch tries again).
     */
    suspend fun queueAuto(engine: ContentEngine): List<String>? {
        val manifest = try {
            engine.feed.fetch().manifest
        } catch (_: Exception) {
            return null
        }
        return autoPacks(manifest.packs)
            .filter { !prefs.getBoolean("auto_queued:${it.id}", false) && engine.store.current(it.id) == null }
            .onEach {
                engine.enqueueInstall(it.id, it.bytes)
                prefs.edit { putBoolean("auto_queued:${it.id}", true) }
            }
            .map { it.id }
    }

    companion object {
        private const val KEY_ALL_LANGS = "all_languages"

        /** The sermon-related `auto` packs small enough to fetch without asking. */
        fun autoPacks(packs: List<ManifestPack>): List<ManifestPack> = packs.filter {
            !it.retired && it.defaultMode == "auto" && it.lang == null && it.bytes <= ContentEngine.LARGE_PACK_BYTES &&
                (it.kind == "sermons-index" || it.id == SermonRepository.INDEX)
        }

        /** The pack holding sermon pages for an id prefix (`spurgeon` → `sermons-by-spurgeon`). */
        fun collectionPack(prefix: String) = "sermons-by-$prefix"

        /** The feed's sermon packs for the downloads list: the lists, each preacher's sermons, the translations, the bios. */
        fun listed(packs: List<ManifestPack>): List<ManifestPack> = packs.filter {
            !it.retired && (it.id == SermonRepository.INDEX || it.id == SermonRepository.BIOS || it.kind == "sermons-lang" ||
                (it.kind == "sermons" && !it.id.endsWith("-letters") && it.id != "sermons-by-index"))
        }
    }
}
