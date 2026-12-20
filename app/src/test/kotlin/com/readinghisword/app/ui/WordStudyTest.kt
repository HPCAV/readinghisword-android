package com.readinghisword.app.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import android.annotation.SuppressLint
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import com.readinghisword.app.R
import com.readinghisword.app.ui.study.word.WordPrefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The interlinear and the word study panel with study packs on the device (real site files, trimmed), and without. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class WordStudyTest : UiTestBase() {
    /**
     * Robolectric doesn't run WorkManager's startup initializer. Workers never run here (no downloads in tests);
     * queued work is still recorded, so the test can see what the prompt queued.
     */
    @Before
    fun workManager() {
        WorkManager.initialize(app, Configuration.Builder().setExecutor { }.build())
    }

    /** WorkManager is a process-wide singleton; each test has a new application (as WorkManagerTestInitHelper does). */
    @SuppressLint("RestrictedApi")
    @After
    fun resetWorkManager() {
        WorkManagerImpl.setDelegate(null)
    }

    private fun res(path: String) = javaClass.getResource("/study/$path")!!.readText()

    private fun installJonah() = installTestPack(app, "study-jonah", "/study/data/jonah/", mapOf("1.json" to res("jonah/1.json")))

    private fun installWords() = installTestPack(app, "words", "/study/data/words/", mapOf("H19.json" to res("words/H19.json"), "H00.json" to res("words/H00.json")))

    @Test
    fun interlinearAndWordPanel() {
        installJonah()
        installWords()
        launch()
        openPassage("Jonah 1:1", "Jonah 1:1")
        // The interlinear under verse 1: the Hebrew word, its transliteration, gloss, parsing and Strong's number.
        val word = waitFor(hasContentDescription(str(R.string.site_word_study_x, "וַֽיְהִי֙, and it came")) and hasClickAction())
        waitForText("vayHi")
        waitForText("Hc/Vqw3ms")
        shot("50_interlinear_jonah1")
        word.performClick()
        // The panel: lemma, Strong's number, and the lexicons with Strong's first and open.
        waitForText("הָיָה")
        waitForText("H1961", substring = true)
        waitForText("Strong's Hebrew and Chaldee Dictionary", substring = true)
        waitForText("Brown-Driver-Briggs", substring = true)
        val tree = screenTree()
        assertTrue("Strong's before BDB", tree.indexOf("Strong's Hebrew and Chaldee") in 0 until tree.indexOf("Brown-Driver-Briggs"))
        waitForText("Derivation:", substring = true)
        shot("51_word_panel_lexicon")
        // Concordance: the (trimmed) occurrences, filters.
        node(str(R.string.site_tab_conc)).performClick()
        waitForText(str(R.string.site_occ_count, "37", "37"))
        waitForText(str(R.string.site_book) + ":", substring = true)
        shot("52_word_panel_concordance")
        node(str(R.string.site_tab_ety)).performClick()
        waitForText(str(R.string.site_how_translated))
        waitForText(str(R.string.site_lxx_head))
        node(str(R.string.site_tab_xref)).performClick()
        waitForText("Luke 11:32")
    }

    @Test
    fun verseSheetOpensWordPicker() {
        installJonah()
        // With the interlinear off, the verse sheet's "Word study" lists the verse's words to choose from.
        WordPrefs.get(app).setInterlinear(false)
        launch()
        openPassage("Jonah 1:1", "Jonah 1:1")
        waitFor(descStartsWith("1. ")).performClick()
        waitFor(button(str(R.string.site_word_study))).performClick()
        waitForText(str(R.string.words_pick))
        waitFor(hasContentDescription(str(R.string.site_word_study_x, "וַֽיְהִי֙, and it came")) and hasClickAction()).performClick()
        // Words pack not on the device: the panel shows what it can and offers the download.
        waitForText("H1961", substring = true)
        waitForText(str(R.string.words_download_words_nosize), substring = true)
        shot("53_word_panel_needs_words")
    }

    @Test
    fun missingStudyPackOffersDownload() {
        launch()
        openPassage("John 3:1", "John 3:1")
        val label = str(R.string.words_download_study_nosize, "John")
        waitFor(button(label, substring = true))
        shot("54_interlinear_download_prompt")
        compose.onNode(button(label, substring = true)).performClick()  // the label gains "(16 MB)" once a manifest is cached
        compose.waitUntil(10_000) {
            WorkManager.getInstance(app).getWorkInfosForUniqueWork("pack-study-john").get().isNotEmpty()
        }
        // Turning the interlinear off removes the prompt.
        // The card re-lays out as the queued download reports progress, so use the click action, not a tap position.
        compose.waitForIdle()
        node(str(R.string.words_hide_interlinear)).performSemanticsAction(SemanticsActions.OnClick)
        // Checked on screen: the card and its button go away (the prefs object is per Application, and the
        // test's Application reference can differ from the screen's when classes share a JVM).
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(str(R.string.words_hide_interlinear))).fetchSemanticsNodes().isEmpty() }
        compose.onNode(hasText(str(R.string.words_hide_interlinear))).assertDoesNotExist()
    }
}
