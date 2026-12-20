package com.readinghisword.app.content.study

import android.content.Context
import com.readinghisword.core.content.ContentEngine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Files of the study packs the passage tools read, installed (filesDir/content/<pack>/, complete with its
 * pack.json) or bundled in the APK (assets/content/<pack>/), the same rule ContentRepository follows:
 *
 * - `study-<book-slug>` (base `/study/data/<slug>/`): `<c>.json` (commentaries, cross-references)
 * - `study-core` (base `/study/data/`): `meta.json` (commentary names and licenses), `sizes.json`
 * - `dict` (base `/study/data/dict/`): `alias.json`, `links/<slug>.json`, `easton|smith/<letter>.json`, `isbe/…`
 * - `topics` (base `/study/data/`): `topics/byverse/<slug>.json`, `topics/nave/…`, `extra/harmony.json`
 * - `images-<book-slug>` (base `/study/`): `data/images/bypassage/<slug>.json`, `images/thumbs/<file>`
 *
 * Nothing here touches the network: a pack that isn't on the device is downloaded only when the reader asks,
 * through the content engine ([queue]).
 */
class PassageFiles(private val context: Context) {
    private val installedRoot = File(context.filesDir, "content")

    private fun installedDir(pack: String): File? = File(installedRoot, pack).takeIf { File(it, "pack.json").isFile }

    /** Whether [pack] is on the device, downloaded or bundled. */
    fun has(pack: String): Boolean {
        if (installedDir(pack) != null) return true
        return try {
            context.assets.list("content/$pack")?.isNotEmpty() == true
        } catch (_: java.io.IOException) {
            false
        }
    }

    fun bytes(pack: String, rel: String): ByteArray? {
        installedDir(pack)?.let { dir -> return File(dir, rel).takeIf { it.isFile }?.readBytes() }
        return try {
            context.assets.open("content/$pack/$rel").use { it.readBytes() }
        } catch (_: java.io.IOException) {
            null
        }
    }

    fun text(pack: String, rel: String): String? = bytes(pack, rel)?.decodeToString()

    /**
     * The download size of [pack]: the feed's figure when the manifest is cached, else (study packs) the
     * study-core pack's sizes.json, else null.
     */
    fun size(pack: String): Long? {
        runCatching { ContentEngine.get(context).feed.cached()?.pack(pack)?.bytes }.getOrNull()?.let { return it }
        if (pack.startsWith("study-")) {
            val slug = pack.removePrefix("study-")
            return runCatching {
                val root = Json.parseToJsonElement(text("study-core", "sizes.json") ?: return null).jsonObject
                (root["books"] as? JsonObject)?.get(slug)?.jsonObject?.get("bytes")?.jsonPrimitive?.longOrNull
            }.getOrNull()
        }
        return null
    }

    /** Queues [pack] through the content engine (Wi‑Fi only for large packs unless the reader allows mobile data). */
    fun queue(pack: String) {
        ContentEngine.get(context).enqueueInstall(pack, size(pack) ?: Long.MAX_VALUE)
    }

    companion object {
        fun studyPack(slug: String) = "study-$slug"
        fun imagesPack(slug: String) = "images-$slug"
        const val DICT = "dict"
        const val TOPICS = "topics"
    }
}
