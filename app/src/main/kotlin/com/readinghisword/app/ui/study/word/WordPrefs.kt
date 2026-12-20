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

        // One per application context, held weakly. In the app there is one; under Robolectric each test has its own,
        // and code that still holds an earlier test's context must not swap the instance the screen is observing.
        private val instances = java.util.WeakHashMap<Context, WordPrefs>()

        fun get(context: Context): WordPrefs = synchronized(this) {
            val app = context.applicationContext
            instances.getOrPut(app) { WordPrefs(app) }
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
