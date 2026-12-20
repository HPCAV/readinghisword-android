package com.readinghisword.app.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** A Bible version the app can show. `dir` is the site's folder and the pack id suffix (bible-<dir>). */
data class BibleVersion(val dir: String, val abbr: String, val name: String)

/** The free English versions bundled in the app (KJV, and BSB as the modern one). */
val BUNDLED_VERSIONS = listOf(
    BibleVersion("kjv", "KJV", "King James Version"),
    BibleVersion("bsb", "BSB", "Berean Standard Bible"),
)

/** Light or dark: follow the system, or the reader's choice. */
enum class ThemeMode(val key: String) {
    System("system"), Light("light"), Dark("dark");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: System
    }
}

/** Reading text size, in percent of the normal size (on top of the system's font size). */
object ReadingSize {
    const val MIN = 80
    const val MAX = 200
    const val STEP = 10
    const val DEFAULT = 100

    fun clamp(percent: Int) = percent.coerceIn(MIN, MAX)
}

/** App settings kept on the device (DataStore). The interface language itself is kept by Android/AppCompat. */
class SettingsRepository(private val context: Context) {
    private val firstRunDone = booleanPreferencesKey("first_run_done")
    private val versions = stringPreferencesKey("bible_versions")
    private val readingSize = intPreferencesKey("reading_size")
    private val theme = stringPreferencesKey("theme")

    val isFirstRunDone: Flow<Boolean> = context.dataStore.data.map { it[firstRunDone] ?: false }

    suspend fun setFirstRunDone() {
        context.dataStore.edit { it[firstRunDone] = true }
    }

    /** The versions shown in the Bible reader, in order (1 to 4, as on the site). Default: KJV. */
    val bibleVersions: Flow<List<String>> = context.dataStore.data.map { p ->
        p[versions]?.split(",")?.filter { d -> BUNDLED_VERSIONS.any { it.dir == d } }?.takeIf { it.isNotEmpty() } ?: listOf("kjv")
    }

    suspend fun setBibleVersions(dirs: List<String>) {
        context.dataStore.edit { it[versions] = dirs.take(4).joinToString(",") }
    }

    /** Size of the reading text (verses, outlines) in percent; see [ReadingSize]. */
    val readingSizePercent: Flow<Int> = context.dataStore.data.map { ReadingSize.clamp(it[readingSize] ?: ReadingSize.DEFAULT) }

    suspend fun setReadingSizePercent(percent: Int) {
        context.dataStore.edit { it[readingSize] = ReadingSize.clamp(percent) }
    }

    /** One step bigger (+1) or smaller (-1). */
    suspend fun stepReadingSize(direction: Int) {
        context.dataStore.edit {
            val now = ReadingSize.clamp(it[readingSize] ?: ReadingSize.DEFAULT)
            it[readingSize] = ReadingSize.clamp(now + direction * ReadingSize.STEP)
        }
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { ThemeMode.of(it[theme]) }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[theme] = mode.key }
    }
}
