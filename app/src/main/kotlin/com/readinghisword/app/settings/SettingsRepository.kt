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

/** The most versions shown side by side, as on the site. */
const val MAX_BIBLE_VERSIONS = 4

private val VERSION_DIR = Regex("^[a-z0-9]+$")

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

    /**
     * The versions (pack dirs) the reader chose for the Bible reader, in order (1 to 4, as on the site); empty until
     * they choose, when the reader shows their language's default Bible if it's on the device, else the KJV.
     * A chosen version that isn't on the device (removed) is skipped where the text is shown.
     */
    val bibleVersions: Flow<List<String>> = context.dataStore.data.map { p ->
        p[versions]?.split(",")?.filter { VERSION_DIR.matches(it) }?.distinct()?.take(MAX_BIBLE_VERSIONS) ?: emptyList()
    }

    suspend fun setBibleVersions(dirs: List<String>) {
        context.dataStore.edit { it[versions] = dirs.filter { d -> VERSION_DIR.matches(d) }.distinct().take(MAX_BIBLE_VERSIONS).joinToString(",") }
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
