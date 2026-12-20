package com.readinghisword.app

import android.app.Application
import com.readinghisword.app.content.ContentRepository
import com.readinghisword.app.content.SermonPacks
import com.readinghisword.app.settings.SettingsRepository
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.update.BetaUpdates
import com.readinghisword.app.userdata.UserDataStore
import com.readinghisword.core.content.ContentEngine
import com.readinghisword.core.ref.RefData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RhwApplication : Application() {
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
    val content: ContentRepository by lazy { ContentRepository(this) }
    val userData: UserDataStore by lazy { UserDataStore(this) }
    val refData: RefData by lazy { RefData.fromResource() }
    val contentEngine: ContentEngine by lazy { ContentEngine.get(this) }
    val betaUpdates: BetaUpdates by lazy { BetaUpdates(this) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Finish or roll back any pack swap that a kill interrupted, before anything reads content.
        Thread({ runCatching { contentEngine.recover() } }, "content-recover").start()
    }

    /**
     * The feed's small `auto` sermon pack (the sermon lists, about 3 MB) for every reader, queued once through the
     * content engine (see SermonPacks.queueAuto). Like [queueLanguagePacks], nothing happens while the feed can't be reached.
     */
    fun queueAutoPacks() {
        appScope.launch { runCatching { SermonPacks(this@RhwApplication).queueAuto(contentEngine) } }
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
