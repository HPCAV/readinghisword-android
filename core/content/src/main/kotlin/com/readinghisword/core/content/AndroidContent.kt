package com.readinghisword.core.content

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** Bundled packs in the APK's assets: `content/bundled.json` lists them, `content/<pack>/pack.json` describes each. */
class AssetBundledSource(private val assets: AssetManager) : BundledSource {
    private val lists = HashMap<String, PackList?>()

    override fun packIds(): List<String> = try {
        val text = assets.open("content/bundled.json").use { it.readBytes().decodeToString() }
        val o = PackJson.json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        (o["packs"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull {
            ((it as? kotlinx.serialization.json.JsonObject)?.get("id") as? kotlinx.serialization.json.JsonPrimitive)?.content
        } ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    override fun packList(id: String): PackList? = lists.getOrPut(id) {
        try {
            assets.open("content/$id/${PackStore.PACK_JSON}").use { PackJson.parsePackList(it.readBytes().decodeToString()) }
        } catch (_: Exception) {
            null
        }
    }

    override fun open(id: String, path: String): InputStream? = try {
        assets.open("content/$id/$path")
    } catch (_: IOException) {
        null
    }
}

/** A pack as the Downloads & storage screen shows it. */
data class PackStatus(
    val id: String,
    val title: String,
    val version: String?,
    val bytesOnDisk: Long,
    val totalBytes: Long,
    val bundled: Boolean,
    val installed: Boolean,
    val latestVersion: String?,
) {
    val updateAvailable: Boolean get() = latestVersion != null && version != null && latestVersion != version
}

/** State of a pack's download work, for progress in the UI. */
data class PackWork(val id: String, val state: WorkInfo.State, val done: Long, val total: Long, val error: String?)

/**
 * The content engine as the app uses it: one per process. Owns the store, the feed client and the
 * WorkManager plumbing (unique work per pack, network constraints, exponential backoff).
 */
class ContentEngine private constructor(private val context: Context) {
    companion object {
        /** Packs bigger than this wait for an unmetered network unless the reader allows mobile data. */
        const val LARGE_PACK_BYTES = 5L * 1024 * 1024
        internal const val TAG = "rhw-pack"
        internal const val KEY_PACK = "pack"
        internal const val KEY_DONE = "done"
        internal const val KEY_TOTAL = "total"
        internal const val KEY_ERROR = "error"

        /** Tag of downloads the engine queued by itself in the background: they wait for an unmetered network. */
        internal const val TAG_WIFI_ONLY = "wifi-only"

        /** How often the app looks at the feed by itself for newer packs (on start, at most this often). */
        const val CATALOG_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
        const val CATALOG_WORK = "catalog-refresh"
        private const val KEY_LAST_CATALOG_CHECK = "last_catalog_check"

        /**
         * The catalog packs (docs/kit/04-CONTENT-FEED.md: bundled and refreshed, or `auto`): the lists and outlines the
         * app's screens are built from, all small (outlines of some languages just over [LARGE_PACK_BYTES]).
         */
        val CATALOG_KINDS = setOf("ui", "lessons", "outlines", "figures", "plans", "study-core", "sermons-index")

        /**
         * Whether a background update of [pack] follows the engine's usual network rule (a catalog pack: any network up
         * to [LARGE_PACK_BYTES], above it as the reader chose) rather than always waiting for Wi‑Fi.
         */
        fun isCatalogPack(pack: ManifestPack): Boolean = pack.kind in CATALOG_KINDS

        // Holds only the application context.
        @SuppressLint("StaticFieldLeak")
        @Volatile private var instance: ContentEngine? = null

        fun get(context: Context): ContentEngine = instance ?: synchronized(this) {
            instance ?: ContentEngine(context.applicationContext).also { instance = it }
        }

        fun uniqueName(id: String) = "pack-$id"
    }

    val store = PackStore(File(context.filesDir, "content"), AssetBundledSource(context.assets))
    private val http = defaultHttpClient()
    val feed = ManifestClient(
        http,
        DEFAULT_MANIFEST_URL,
        store.stateDir,
        appVersion = try {
            PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)).toInt()
        } catch (_: Exception) {
            Int.MAX_VALUE
        },
    )
    val installer = PackInstaller(store, http)
    val rhwPack = RhwPack(store) { id -> feed.cached()?.pack(id) }

    private val prefs = context.getSharedPreferences("content_engine", Context.MODE_PRIVATE)
    private val _allowMobileData = MutableStateFlow(prefs.getBoolean("allow_mobile_data", false))

    /** The reader's "Allow downloads on mobile data" choice (default: large packs wait for Wi‑Fi). */
    val allowMobileData: StateFlow<Boolean> = _allowMobileData.asStateFlow()

    private val workManager get() = WorkManager.getInstance(context)

    /** Finishes any swap a kill interrupted. Cheap; call at startup off the main thread. */
    fun recover() = store.recoverAll()

    fun setAllowMobileData(allow: Boolean) {
        prefs.edit { putBoolean("allow_mobile_data", allow) }
        _allowMobileData.value = allow
        // Re-enqueue unfinished downloads so they pick up the new network constraint (they resume where they were).
        val pending = workManager.getWorkInfosByTag(TAG).get().filter { !it.state.isFinished }
        pending.forEach { w ->
            val id = w.tags.firstOrNull { it.startsWith("$TAG:") }?.removePrefix("$TAG:") ?: return@forEach
            val bytes = w.tags.firstOrNull { it.startsWith("bytes:") }?.removePrefix("bytes:")?.toLongOrNull() ?: Long.MAX_VALUE
            enqueueInstall(id, bytes, ExistingWorkPolicy.REPLACE, wifiOnly = TAG_WIFI_ONLY in w.tags)
        }
    }

    /**
     * Queues a download/update of [id]. Unique per pack: queuing again while it runs does nothing. Packs over
     * [LARGE_PACK_BYTES] wait for an unmetered network unless the reader allows mobile data; [wifiOnly] (updates the
     * engine queues by itself) always waits for one.
     */
    fun enqueueInstall(id: String, bytes: Long, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP, wifiOnly: Boolean = false) {
        PackJson.checkId(id)
        val network = if (wifiOnly || (bytes > LARGE_PACK_BYTES && !_allowMobileData.value)) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<PackInstallWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(KEY_PACK to id))
            .addTag(TAG)
            .addTag("$TAG:$id")
            .addTag("bytes:$bytes")
            .apply { if (wifiOnly) addTag(TAG_WIFI_ONLY) }
            .build()
        workManager.enqueueUniqueWork(uniqueName(id), policy, request)
    }

    /** Whether [id] has a background update queued that waits for Wi‑Fi (the reader asking for it replaces it). */
    private fun pendingWifiOnly(id: String): Boolean =
        workManager.getWorkInfosForUniqueWork(uniqueName(id)).get().any { !it.state.isFinished && TAG_WIFI_ONLY in it.tags }

    fun cancel(id: String) {
        workManager.cancelUniqueWork(uniqueName(id))
    }

    /** Download work for all packs, for progress and errors in the UI. */
    val work: Flow<List<PackWork>> = WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG).map { infos ->
        infos.mapNotNull { w ->
            val id = w.tags.firstOrNull { it.startsWith("$TAG:") }?.removePrefix("$TAG:") ?: return@mapNotNull null
            PackWork(
                id,
                w.state,
                w.progress.getLong(KEY_DONE, 0),
                w.progress.getLong(KEY_TOTAL, 0),
                w.outputData.getString(KEY_ERROR),
            )
        }
    }

    /** Fetches the feed's manifest, then the pack's list, then installs (diffing by hash). */
    suspend fun installFromNetwork(id: String, progress: InstallProgress = { _, _ -> }): InstallResult {
        val manifest = feed.fetch().manifest
        val pack = manifest.pack(id) ?: throw InvalidPackException("Pack $id is not in the feed")
        val list = feed.fetchPackList(pack)
        return installer.install(list, { feed.fileUrl(pack, list, it) }, progress)
    }

    /** Checks the feed and queues an update for every pack on the device whose version changed. Returns those ids. */
    suspend fun checkForUpdates(): List<String> {
        val manifest = feed.fetch().manifest
        return withContext(Dispatchers.IO) {
            store.availableIds().mapNotNull { id ->
                val latest = manifest.pack(id)?.takeIf { !it.retired } ?: return@mapNotNull null
                if (store.current(id)?.version == latest.version) return@mapNotNull null
                // The reader asked: a background update waiting for Wi‑Fi now follows the reader's own network rule.
                enqueueInstall(id, latest.bytes, if (pendingWifiOnly(id)) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP)
                id
            }
        }
    }

    /**
     * On app start: queues [CatalogRefreshWorker] (any network; it waits for one while offline) unless the feed was
     * checked less than [CATALOG_CHECK_INTERVAL_MS] ago. Returns whether it was queued. Never throws.
     */
    fun scheduleCatalogRefresh(now: Long = System.currentTimeMillis()): Boolean {
        if (!catalogCheckDue(now)) return false
        return try {
            val request = OneTimeWorkRequestBuilder<CatalogRefreshWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .build()
            workManager.enqueueUniqueWork(CATALOG_WORK, ExistingWorkPolicy.KEEP, request)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Whether the daily feed check is due (the last good one was [CATALOG_CHECK_INTERVAL_MS] ago or more, or in the future). */
    fun catalogCheckDue(now: Long = System.currentTimeMillis()): Boolean {
        val last = prefs.getLong(KEY_LAST_CATALOG_CHECK, 0L)
        return last <= 0L || now - last >= CATALOG_CHECK_INTERVAL_MS || now < last
    }

    /**
     * The daily, quiet feed check: fetches the manifest (by ETag; [fetchManifest] is replaced in tests) and queues an
     * update of every pack on the device whose version changed. Catalog packs ([isCatalogPack]: ui, lesson and sermon
     * lists, outlines, figures, plans, …) follow the usual network rule, so the small ones arrive on mobile data too;
     * everything else (Bibles, study, sermons, bios, …) waits for an unmetered network, whatever the reader chose for
     * their own downloads. A download already queued for a pack is left alone. Records
     * the check only when the feed answered; returns the ids queued. Throws what the feed throws.
     */
    suspend fun refreshCatalogs(
        now: Long = System.currentTimeMillis(),
        fetchManifest: suspend () -> Manifest = { feed.fetch().manifest },
    ): List<String> {
        val manifest = fetchManifest()
        prefs.edit { putLong(KEY_LAST_CATALOG_CHECK, now) }
        return withContext(Dispatchers.IO) {
            store.availableIds().mapNotNull { id ->
                val latest = manifest.pack(id)?.takeIf { !it.retired && it.version.isNotEmpty() } ?: return@mapNotNull null
                if (store.current(id)?.version == latest.version) return@mapNotNull null
                if (workManager.getWorkInfosForUniqueWork(uniqueName(id)).get().any { !it.state.isFinished }) return@mapNotNull null
                enqueueInstall(id, latest.bytes, wifiOnly = !isCatalogPack(latest))
                id
            }
        }
    }

    /**
     * First launch in a language (docs/app-feed.md, `auto` packs): queues that language's translated outlines and
     * default Bible, unless they are already on the device, through the usual per-pack work (so the Wi‑Fi rule
     * applies and the Downloads screen shows progress). Each pack is queued this way once: one the reader removes
     * later isn't brought back. Returns the ids queued, or null if the feed couldn't be reached. Until the feed
     * has both packs for the language (a language may have no translated outlines yet) later calls look again.
     */
    suspend fun queueLanguagePacks(lang: String, outlinesLang: String, defaultBible: String?): List<String>? {
        val doneKey = "lang_packs_done:$lang"
        if (prefs.getBoolean(doneKey, false)) return emptyList()
        val manifest = try {
            feed.fetch().manifest
        } catch (_: Exception) {
            return null
        }
        return withContext(Dispatchers.IO) {
            val packs = manifest.languagePacks(lang, outlinesLang, defaultBible)
            val queued = packs
                .filter { !prefs.getBoolean("auto_queued:${it.id}", false) && store.current(it.id) == null }
                .onEach {
                    enqueueInstall(it.id, it.bytes)
                    prefs.edit { putBoolean("auto_queued:${it.id}", true) }
                }
                .map { it.id }
            val complete = packs.any { it.kind == "bible" } && (outlinesLang == "en" || packs.any { it.kind == "outlines" })
            if (complete) prefs.edit { putBoolean(doneKey, true) }
            queued
        }
    }

    /** Removes the downloaded copy of [id] (a bundled pack goes back to its bundled version). */
    suspend fun remove(id: String) {
        cancel(id)
        withContext(Dispatchers.IO) { store.remove(id) }
    }

    /** Every pack on the device, plus what the cached manifest says is newest. */
    suspend fun statuses(): List<PackStatus> = withContext(Dispatchers.IO) {
        val manifest = feed.cached()
        store.availableIds().map { id ->
            val installed = store.installed(id)
            val bundledList = store.bundled.packList(id)
            val current = installed ?: bundledList
            PackStatus(
                id = id,
                title = manifest?.pack(id)?.title ?: id,
                version = current?.version,
                bytesOnDisk = if (installed != null) store.installedBytes(id) else 0L,
                totalBytes = current?.bytes ?: 0L,
                bundled = bundledList != null,
                installed = installed != null,
                latestVersion = manifest?.pack(id)?.version,
            )
        }
    }
}

/**
 * The daily feed check ([ContentEngine.refreshCatalogs]). Quiet: a feed that can't be reached is tried again with
 * backoff a few times, then left for the next app start; a feed for a newer app does nothing.
 */
class CatalogRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        ContentEngine.get(applicationContext).refreshCatalogs()
        Result.success()
    } catch (_: UnsupportedManifestException) {
        Result.success()
    } catch (_: InvalidPackException) {
        Result.success()
    } catch (_: IOException) {
        if (runAttemptCount < 3) Result.retry() else Result.success()
    }
}

/**
 * Downloads, verifies and installs one pack. Network errors retry with exponential backoff (the next run
 * resumes partial files); a newer manifest format, an invalid pack or a full disk fail with a reason.
 */
class PackInstallWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(ContentEngine.KEY_PACK) ?: return Result.failure()
        val engine = ContentEngine.get(applicationContext)
        var lastReport = 0L
        return try {
            engine.installFromNetwork(id) { done, total ->
                val now = System.currentTimeMillis()
                if (now - lastReport > 500 || done == total) {
                    lastReport = now
                    setProgress(workDataOf(ContentEngine.KEY_DONE to done, ContentEngine.KEY_TOTAL to total))
                }
            }
            Result.success()
        } catch (e: UnsupportedManifestException) {
            fail("format")
        } catch (e: InvalidPackException) {
            fail("invalid")
        } catch (e: HashMismatchException) {
            if (runAttemptCount < 4) Result.retry() else fail("hash")
        } catch (e: IOException) {
            if (isNoSpace(e)) fail("nospace") else Result.retry()
        }
    }

    private fun fail(reason: String) = Result.failure(Data.Builder().putString(ContentEngine.KEY_ERROR, reason).build())
}
