package com.readinghisword.app.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** The most versions shown side by side, as on the site. */
const val MAX_BIBLE_VERSIONS = 4

private val VERSION_DIR = Regex("^[a-z0-9]+$")

/** App settings kept on the device (DataStore). The interface language itself is kept by Android/AppCompat. */
class SettingsRepository(private val context: Context) {
    private val firstRunDone = booleanPreferencesKey("first_run_done")
    private val versions = stringPreferencesKey("bible_versions")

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
}
