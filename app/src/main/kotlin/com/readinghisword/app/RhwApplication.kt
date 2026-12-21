package com.readinghisword.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.readinghisword.app.content.ContentRepository
import com.readinghisword.app.content.SermonPacks
import com.readinghisword.app.settings.SettingsRepository
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.update.BetaUpdates
import com.readinghisword.app.userdata.UserDataStore
import com.readinghisword.app.userdata.sync.SyncManager
import com.readinghisword.core.content.ContentEngine
import com.readinghisword.core.ref.RefData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RhwApplication : Application() {
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
    val content: ContentRepository by lazy { ContentRepository(this) }
    val userData: UserDataStore by lazy { UserDataStore(this, keepTombstones = { SyncManager.isOn(this) }) }
    val refData: RefData by lazy { RefData.fromResource() }
    val contentEngine: ContentEngine by lazy { ContentEngine.get(this) }
    val betaUpdates: BetaUpdates by lazy { BetaUpdates(this) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Sync through the reader's own folder (Phase 5): runs when the app opens and after changes when it leaves. */
    val sync: SyncManager by lazy { SyncManager(this, { userData }, appScope) }

    override fun onCreate() {
        super.onCreate()
        // Finish or roll back any pack swap that a kill interrupted, before anything reads content.
        Thread({ runCatching { contentEngine.recover() } }, "content-recover").start()
        registerActivityLifecycleCallbacks(SyncTriggers())
    }

    /** App open (first activity started) and app to the background (last one stopped) drive [sync]. */
    private inner class SyncTriggers : ActivityLifecycleCallbacks {
        private var started = 0
        private var rotating = false
        override fun onActivityStarted(activity: Activity) {
            if (started++ == 0 && !rotating && SyncManager.isOn(this@RhwApplication)) appScope.launch { sync.syncNow() }
            rotating = false
        }
        override fun onActivityStopped(activity: Activity) {
            if (--started > 0) return
            rotating = activity.isChangingConfigurations
            if (!rotating && SyncManager.isOn(this@RhwApplication)) appScope.launch { sync.onBackground() }
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    /**
     * The feed's small `auto` sermon pack (the sermon lists, about 3 MB) for every reader, queued once through the
     * content engine (see SermonPacks.queueAuto). Like [queueLanguagePacks], nothing happens while the feed can't be reached.
     */
    fun queueAutoPacks() {
        appScope.launch { runCatching { SermonPacks(this@RhwApplication).queueAuto(contentEngine) } }
    }

    /**
     * At most once a day, a quiet look at the feed for newer packs (ContentEngine.refreshCatalogs, run by WorkManager
     * when there is a network): the small catalogs (Bible list, lessons, sermon lists, …) update on any network, the
     * reader's big packs only on Wi‑Fi. Installed packs reach open screens through ContentEvents.
     */
    fun refreshCatalogs() {
        appScope.launch { runCatching { contentEngine.scheduleCatalogRefresh() } }
    }

    /** Website beta installs only: once a day, look for a newer beta (see BetaUpdates). */
    fun checkBetaUpdate() {
        appScope.launch { runCatching { betaUpdates.check() } }
    }

    /**
     * A reader in another language than English gets that language's translated outlines and default Bible
     * (docs/app-feed.md, `auto` packs): queued through the content engine, so the Wi‑Fi rule applies and the
     * Downloads screen shows progress; nothing is asked. Once per language; while the feed can't be reached
     * (it isn't live yet, or the device is offline) nothing happens and the next launch tries again.
     */
    fun queueLanguagePacks() {
        val lang = Languages.current(this).code
        if (lang == "en") return
        appScope.launch {
            runCatching {
                contentEngine.queueLanguagePacks(lang, content.outlinesLangFor(lang), content.uiLang(lang)?.defaultBible)
            }
        }
    }
}
