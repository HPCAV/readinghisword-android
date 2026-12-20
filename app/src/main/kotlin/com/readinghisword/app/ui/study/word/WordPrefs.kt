package com.readinghisword.app.ui.study.word

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import com.readinghisword.app.content.study.StudyChapter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The reader's word-study choices, as on the site: the "Interlinear" checkbox (on = word blocks under every verse;
 * the site's default is on) and the Greek text (SBL, TR or Byz) whose words the interlinear shows.
 * Device settings, not reader data: they aren't exported or synced (the site keeps them in localStorage too).
 */
class WordPrefs private constructor(private val app: Context) {
    companion object {
        val EDITIONS = listOf("SBL", "TR", "Byz")

        // Holds only the application context.
        @SuppressLint("StaticFieldLeak")
        @Volatile private var instance: WordPrefs? = null

        /** One per application (a new one when the application changes, as between Robolectric tests). */
        fun get(context: Context): WordPrefs = synchronized(this) {
            instance?.takeIf { it.app === context.applicationContext } ?: WordPrefs(context.applicationContext).also { instance = it }
        }
    }

    private val prefs = app.getSharedPreferences("word_study", Context.MODE_PRIVATE)

    private val _interlinear = MutableStateFlow(prefs.getBoolean("il", true))
    val interlinear: StateFlow<Boolean> = _interlinear.asStateFlow()

    private val _edition = MutableStateFlow(prefs.getString("ed", null)?.takeIf { it in EDITIONS } ?: StudyChapter.DEFAULT_EDITION)
    val edition: StateFlow<String> = _edition.asStateFlow()

    fun setInterlinear(on: Boolean) {
        prefs.edit { putBoolean("il", on) }
        _interlinear.value = on
    }

    fun setEdition(ed: String) {
        if (ed !in EDITIONS) return
        prefs.edit { putString("ed", ed) }
        _edition.value = ed
    }
}
