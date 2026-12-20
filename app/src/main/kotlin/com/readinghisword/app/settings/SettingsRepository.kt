package com.readinghisword.app.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** App settings kept on the device (DataStore). The interface language itself is kept by Android/AppCompat. */
class SettingsRepository(private val context: Context) {
    private val firstRunDone = booleanPreferencesKey("first_run_done")

    val isFirstRunDone: Flow<Boolean> = context.dataStore.data.map { it[firstRunDone] ?: false }

    suspend fun setFirstRunDone() {
        context.dataStore.edit { it[firstRunDone] = true }
    }
}
