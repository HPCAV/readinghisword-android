package com.readinghisword.app.update

import android.content.Context
import android.os.Build
import com.readinghisword.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/** A newer beta than the one installed, as listed in the site's latest.json (docs/beta-release.md). */
data class BetaUpdate(val versionName: String, val versionCode: Int, val url: String)

/**
 * Tells readers who installed the beta from readinghisword.com that a newer one is out. It only reads a
 * public file; nothing about the reader is sent. Installs from Google Play (which updates itself) and
 * debug builds never check. At most one request a day; the last answer is kept between launches.
 */
class BetaUpdates(private val context: Context, private val feedUrl: String = LATEST_URL) {
    private val prefs = context.getSharedPreferences("beta_updates", Context.MODE_PRIVATE)
    private val _available = MutableStateFlow(cached())
    val available: StateFlow<BetaUpdate?> = _available

    private fun cached(): BetaUpdate? {
        val code = prefs.getInt("code", 0)
        if (code <= BuildConfig.VERSION_CODE) return null
        return BetaUpdate(prefs.getString("name", "") ?: "", code, prefs.getString("url", DOWNLOAD_PAGE) ?: DOWNLOAD_PAGE)
    }

    fun enabled(): Boolean = !BuildConfig.DEBUG && installer() != "com.android.vending"

    @Suppress("DEPRECATION")
    private fun installer(): String? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(context.packageName).installingPackageName
        else pm.getInstallerPackageName(context.packageName)
    }.getOrNull()

    /** Blocking; call off the main thread. Quietly does nothing when offline or the file is missing. */
    fun check(now: Long = System.currentTimeMillis(), force: Boolean = false) {
        if (!force && (!enabled() || now - prefs.getLong("checked", 0) < DAY_MS)) return
        val text = runCatching {
            (URL(feedUrl).openConnection() as HttpURLConnection).run {
                connectTimeout = 10_000; readTimeout = 10_000
                useCaches = false
                try { if (responseCode == 200) inputStream.bufferedReader().readText() else null } finally { disconnect() }
            }
        }.getOrNull() ?: return
        val update = parse(text) ?: return
        prefs.edit().putLong("checked", now).putInt("code", update.versionCode)
            .putString("name", update.versionName).putString("url", update.url).apply()
        _available.value = update.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
    }

    companion object {
        const val LATEST_URL = "https://readinghisword.com/app/beta/latest.json"
        const val DOWNLOAD_PAGE = "https://readinghisword.com/app/"
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** Format 1 of latest.json. Returns null when it doesn't fit this device or can't be read. */
        fun parse(text: String, sdk: Int = Build.VERSION.SDK_INT): BetaUpdate? = runCatching {
            val o = Json.parseToJsonElement(text).jsonObject
            val code = o.getValue("versionCode").jsonPrimitive.int
            val minSdk = o["minSdk"]?.jsonPrimitive?.intOrNull ?: 0
            if (minSdk > sdk) return null
            // Only a download on the site itself (the GitHub release behind it is private).
            val url = o["url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("https://readinghisword.com/") } ?: DOWNLOAD_PAGE
            BetaUpdate(o["versionName"]?.jsonPrimitive?.content ?: code.toString(), code, url)
        }.getOrNull()
    }
}
