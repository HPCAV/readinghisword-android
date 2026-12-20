package com.readinghisword.app.userdata.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.readinghisword.app.userdata.ReaderData
import com.readinghisword.app.userdata.UserDataMerge
import com.readinghisword.app.userdata.UserDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Settings › Your data › Sync (docs/kit/05): the folder the reader chose, the optional sync passphrase, and when
 * to sync: when the app opens, when it goes to the background after changes (debounced), and on "Sync now".
 * Everything here is kept on this device only (app-private preferences, excluded from Android backups); the
 * passphrase never goes into the folder.
 *
 * Sync runs on [scope] (an IO scope), never on the reading path: the UI only watches [status].
 */
class SyncManager(
    context: Context,
    private val store: () -> UserDataStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val folderFor: (Uri) -> SyncFolder = { SafSyncFolder(context.contentResolver, it) },
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private var lastSynced: ReaderData? = null
    private var backgroundJob: Job? = null
    private val decoded = HashMap<String, Pair<String, ReaderData>>()

    data class Status(
        val folder: Uri? = null,
        val folderName: String? = null,
        val hasPassphrase: Boolean = false,
        val running: Boolean = false,
        /** Epoch millis of the last sync that wrote (or confirmed) this device's file; 0 for never. */
        val lastSuccess: Long = 0,
        val problems: Set<SyncEngine.Problem> = emptySet(),
        /** What the last sync brought in from other devices. */
        val lastSummary: UserDataMerge.Summary? = null,
    ) {
        val on: Boolean get() = folder != null
    }

    private val _status = MutableStateFlow(load())
    val status: StateFlow<Status> = _status.asStateFlow()

    private fun load() = Status(
        folder = prefs.getString(K_FOLDER, null)?.let(Uri::parse),
        folderName = prefs.getString(K_NAME, null),
        hasPassphrase = !prefs.getString(K_PASS, null).isNullOrEmpty(),
        lastSuccess = prefs.getLong(K_LAST, 0),
        problems = prefs.getStringSet(K_PROBLEMS, emptySet()).orEmpty().mapNotNull { p -> SyncEngine.Problem.entries.firstOrNull { it.name == p } }.toSet(),
    )

    /** True while a folder is set (read without touching the database: the store asks this as it opens). */
    val isOn: Boolean get() = prefs.getString(K_FOLDER, null) != null

    /** The reader picked [tree] in the system picker: keep access to it across restarts, and sync now. */
    fun choose(tree: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { app.contentResolver.takePersistableUriPermission(tree, flags) }
        val previous = _status.value.folder
        if (previous != null && previous != tree) release(previous)
        prefs.edit().putString(K_FOLDER, tree.toString()).remove(K_NAME).remove(K_WRITTEN).remove(K_PROBLEMS).remove(K_LAST).apply()
        _status.value = _status.value.copy(folder = tree, folderName = null, lastSuccess = 0, problems = emptySet(), lastSummary = null)
        backgroundJob?.cancel()
        scope.launch {
            // The provider may be slow (a network drive): ask for the folder's name off the main thread.
            val name = (folderFor(tree) as? SafSyncFolder)?.displayName()
            if (name != null && prefs.getString(K_FOLDER, null) == tree.toString()) {
                prefs.edit().putString(K_NAME, name).apply()
                _status.value = _status.value.copy(folderName = name)
            }
            runSync()
        }
    }

    /** "Stop syncing": gives the folder access back to Android and leaves every file where it is. */
    fun stop() {
        backgroundJob?.cancel()
        _status.value.folder?.let(::release)
        prefs.edit().remove(K_FOLDER).remove(K_NAME).remove(K_WRITTEN).remove(K_PROBLEMS).remove(K_LAST).apply()
        _status.value = Status(hasPassphrase = _status.value.hasPassphrase)
    }

    private fun release(tree: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { app.contentResolver.releasePersistableUriPermission(tree, flags) }
    }

    /** Sets (or with null/empty, removes) the sync passphrase, then syncs so this device's file follows. */
    fun setPassphrase(passphrase: String?) {
        prefs.edit().apply { if (passphrase.isNullOrEmpty()) remove(K_PASS) else putString(K_PASS, passphrase) }.apply()
        _status.value = _status.value.copy(hasPassphrase = !passphrase.isNullOrEmpty())
        if (isOn) syncNow()
    }

    /** "Sync now", and the trigger when the app opens. Returns at once; [status] follows. */
    fun syncNow(): Job? {
        if (!isOn) return null
        backgroundJob?.cancel()
        return scope.launch { runSync() }
    }

    /** The app went to the background: sync after a moment, if the reader changed anything since the last sync. */
    fun onBackground() {
        if (!isOn) return
        backgroundJob?.cancel()
        backgroundJob = scope.launch {
            delay(BACKGROUND_DELAY_MS)
            if (store().data.value !== lastSynced) runSync()
        }
    }

    /** One sync, never two at once. Exposed for tests. */
    suspend fun runSync(): SyncEngine.Result? = mutex.withLock {
        val tree = prefs.getString(K_FOLDER, null)?.let(Uri::parse) ?: return@withLock null
        _status.value = _status.value.copy(running = true)
        val s = store()
        val result = if (!hasAccess(tree)) {
            SyncEngine.Result(false, problems = setOf(SyncEngine.Problem.NO_ACCESS))
        } else runCatching {
            SyncEngine(s, clock, decoded).sync(folderFor(tree), prefs.getString(K_PASS, null), prefs.getString(K_WRITTEN, null))
        }.getOrElse { SyncEngine.Result(false, problems = setOf(SyncEngine.Problem.UNREACHABLE)) }
        if (!isOn) {  // stopped while it ran
            _status.value = _status.value.copy(running = false)
            return@withLock result
        }
        result.data?.let { lastSynced = it }
        val edit = prefs.edit().putStringSet(K_PROBLEMS, result.problems.map { it.name }.toSet())
        if (result.ok) {
            edit.putLong(K_LAST, clock())
            result.written?.let { edit.putString(K_WRITTEN, it) }
        }
        edit.apply()
        _status.value = _status.value.copy(
            running = false,
            lastSuccess = if (result.ok) clock() else _status.value.lastSuccess,
            problems = result.problems,
            lastSummary = result.summary.takeIf { it.changed } ?: _status.value.lastSummary,
        )
        result
    }

    /** A picked folder needs its persisted permission (gone when the reader revoked it or the provider went away). */
    private fun hasAccess(tree: Uri): Boolean =
        tree.scheme != "content" || app.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }

    companion object {
        const val PREFS = "sync"
        const val BACKGROUND_DELAY_MS = 3_000L
        private const val K_FOLDER = "folder"
        private const val K_NAME = "folder_name"
        private const val K_PASS = "passphrase"
        private const val K_LAST = "last_success"
        private const val K_PROBLEMS = "problems"
        private const val K_WRITTEN = "written"

        /** Whether a sync folder is set, without building a manager (UserDataStore asks this as it opens). */
        fun isOn(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_FOLDER, null) != null
    }
}
