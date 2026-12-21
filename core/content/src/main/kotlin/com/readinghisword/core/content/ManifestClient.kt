package com.readinghisword.core.content

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The live feed (docs/kit/04-CONTENT-FEED.md). */
const val DEFAULT_MANIFEST_URL = "https://readinghisword.com/app/v1/manifest.json"

/** Shared OkHttp client: no disk cache (the app keeps its own files), sane timeouts, no interceptors. */
fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .build()

/**
 * Fetches `manifest.json` (conditionally, with the last ETag) and pack lists. The last good manifest and
 * its ETag are kept in `<store>/.state/` so the app knows the feed while offline.
 */
class ManifestClient(
    private val http: OkHttpClient,
    manifestUrl: String = DEFAULT_MANIFEST_URL,
    private val stateDir: File,
    private val appVersion: Int = Int.MAX_VALUE,
) {
    val manifestUrl: HttpUrl = manifestUrl.toHttpUrl()
    private val cacheFile get() = File(stateDir, "manifest.json")
    private val etagFile get() = File(stateDir, "manifest.etag")

    data class Result(val manifest: Manifest, val notModified: Boolean)

    /** One fetch at a time: the launch checks and the daily refresh share the cached copy and its ETag. */
    private val fetching = Mutex()

    /** The last manifest fetched, if any (no network). */
    fun cached(): Manifest? = try {
        cacheFile.takeIf { it.isFile }?.readText()?.let { PackJson.parseManifest(it) }
    } catch (_: Exception) {
        null
    }

    /**
     * Fetches the manifest. Throws [UnsupportedManifestException] if its format is newer than the app
     * understands or it asks for a newer app, [IOException] on network trouble.
     */
    suspend fun fetch(): Result = fetching.withLock { fetchNow() }

    private suspend fun fetchNow(): Result = withContext(Dispatchers.IO) {
        val cachedText = cacheFile.takeIf { it.isFile }?.readText()
        val etag = etagFile.takeIf { it.isFile && cachedText != null }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
        val req = Request.Builder().url(manifestUrl).header("Cache-Control", "no-cache")
            .apply { if (etag != null) header("If-None-Match", etag) }
            .build()
        http.newCall(req).execute().use { resp ->
            if (resp.code == 304 && cachedText != null) {
                return@withContext Result(check(PackJson.parseManifest(cachedText)), notModified = true)
            }
            if (!resp.isSuccessful) throw IOException("Manifest: HTTP ${resp.code}")
            val text = resp.body.string()
            val manifest = check(PackJson.parseManifest(text))
            stateDir.mkdirs()
            writeAtomically(cacheFile, text)
            val newEtag = resp.header("ETag")
            if (newEtag != null) writeAtomically(etagFile, newEtag) else etagFile.delete()
            Result(manifest, notModified = false)
        }
    }

    private fun check(m: Manifest): Manifest {
        if (m.minAppVersion > appVersion) throw UnsupportedManifestException("The feed needs app version ${m.minAppVersion}; update the app")
        return m
    }

    fun listUrl(pack: ManifestPack): HttpUrl = manifestUrl.resolve(pack.list) ?: throw InvalidPackException("Bad list URL for ${pack.id}")

    /** Fetches and checks a pack's file list. */
    suspend fun fetchPackList(pack: ManifestPack): PackList = withContext(Dispatchers.IO) {
        val url = listUrl(pack)
        http.newCall(Request.Builder().url(url).header("Cache-Control", "no-cache").build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Pack list ${pack.id}: HTTP ${resp.code}")
            val list = PackJson.parsePackList(resp.body.string())
            if (list.id != pack.id) throw InvalidPackException("Pack list id ${list.id} != ${pack.id}")
            list
        }
    }

    /** `base + p`, resolved against the pack list's URL (base is usually a site path like `/study/kjv/`). */
    fun fileUrl(pack: ManifestPack, list: PackList, file: PackFile): HttpUrl {
        val baseUrl = listUrl(pack).resolve(list.base ?: "./") ?: throw InvalidPackException("Bad base for ${pack.id}")
        return baseUrl.newBuilder().apply { file.p.split('/').forEach { addPathSegment(it) } }.build()
    }
}

internal fun writeAtomically(target: File, text: String) {
    val tmp = File(target.parentFile, target.name + ".tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(target)) {
        target.delete()
        if (!tmp.renameTo(target)) throw IOException("Can't write ${target.name}")
    }
}
