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
            enqueueInstall(id, bytes, ExistingWorkPolicy.REPLACE)
        }
    }

    /** Queues a download/update of [id]. Unique per pack: queuing again while it runs does nothing. */
    fun enqueueInstall(id: String, bytes: Long, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        PackJson.checkId(id)
        val network = if (bytes > LARGE_PACK_BYTES && !_allowMobileData.value) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<PackInstallWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).setRequiresStorageNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(KEY_PACK to id))
            .addTag(TAG)
            .addTag("$TAG:$id")
            .addTag("bytes:$bytes")
            .build()
        workManager.enqueueUniqueWork(uniqueName(id), policy, request)
    }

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
                enqueueInstall(id, latest.bytes)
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
