package com.readinghisword.app.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import com.readinghisword.app.R
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The passage study tools from the chapter screen, with a study pack on the device and without one. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class PassageStudyUiTest : UiTestBase() {
    // The app's WorkManager starts through androidx.startup, which Robolectric doesn't run. Nothing runs a download
    // here (and nothing is fetched): the tests only check that a missing pack is queued through the content engine.
    @Before
    fun workManager() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().setExecutor { }.build())
    }

    /** installTestPack, again if the app's start-up recovery (content-recover thread) cleared the half-written folder. */
    private fun install(id: String, base: String, files: Map<String, String>) {
        repeat(5) {
            if (runCatching { installTestPack(app, id, base, files) }.isSuccess && java.io.File(app.filesDir, "content/$id/pack.json").isFile) return
            Thread.sleep(200)
        }
        error("could not install $id")
    }

    private fun fixture(name: String) = javaClass.getResourceAsStream("/passage/$name")!!.use { it.readBytes().decodeToString() }

    @Test
    fun studyAVerseWithItsPackInstalled() {
        install("study-jude", "/study/data/jude/", mapOf("1.json" to fixture("jude-1.json")))
        launch()
        openPassage("Jude 1:3", "Jude 1:3")
        waitFor(descStartsWith("3. ")).performClick()
        waitFor(button(str(R.string.site_study_helps))).performClick()
        waitForText(str(R.string.passage_study_x, "Jude 1:3"))
        // Matthew Henry first (the site's order); his note on verses 3–7 is in force at verse 3.
        waitForText("On Jude 1:3–7")
        shot("40_study_commentary")
        node("John Calvin").performClick()
        waitForText("On Jude 1:3–4")
        // Verse 2: Calvin has nothing at or before it.
        node("2").performClick()
        waitForText("John Calvin has no comment on Jude 1:2", substring = true)
        node("3").performClick()
        // Cross-references, most votes first; one opens the Bible at that verse.
        compose.onAllNodes(hasText(str(R.string.site_tab_xref)) and hasClickAction())[0].performClick()
        waitForText(str(R.string.site_xref_for, "Jude 1:3"))
        waitForText("1 Timothy 6:12")
        waitForText(str(R.string.site_n_votes, 30))
        shot("41_study_xrefs")
        // Dick Clark on this passage: the sections of his outline on Jude 1.
        node(str(R.string.passage_tab_dick)).performClick()
        waitForText(str(R.string.site_dick_on, "Jude 1:3"), substring = true)
        waitForText("From the lesson of", substring = true)
        shot("42_study_dick")
        compose.onAllNodes(hasText(str(R.string.site_tab_xref)) and hasClickAction())[0].performClick()
        node("1 Timothy 6:12").performClick()
        waitForText("1 Timothy 6", substring = true)
        waitFor(descStartsWith("12. "))
    }

    @Test
    fun missingPackOffersItsDownload() {
        launch()
        openPassage("Genesis 1", "Genesis 1")
        waitFor(hasContentDescription(str(R.string.site_study_helps)) and hasClickAction()).performClick()
        waitForText(str(R.string.passage_needs_study, "Genesis"))
        waitForText("Download study pack for Genesis", substring = true)
        shot("43_study_missing_pack")
        node("Download study pack for Genesis", substring = true).performClick()
        compose.waitForIdle()
        val work = WorkManager.getInstance(app).getWorkInfosForUniqueWork("pack-study-genesis").get()
        assertTrue("queued: $work", work.isNotEmpty())
        // Dick Clark's outlines are bundled: his tab works without the pack.
        node(str(R.string.passage_tab_dick)).performClick()
        waitForText(str(R.string.site_dick_all, "Genesis 1"))
    }

    @Test
    fun dictionaryTopicsAndHarmony() {
        install(
            "dict", "/study/data/dict/",
            mapOf("alias.json" to fixture("alias.json"), "links/jude.json" to fixture("links-jude.json"), "easton/j.json" to fixture("easton-j.json")),
        )
        install(
            "topics", "/study/data/",
            mapOf(
                "topics/byverse/jude.json" to fixture("topics-byverse-jude.json"),
                "topics/nave/b.json" to fixture("nave-b.json"),
                "topics/nave/index.json" to """[["balaam","Balaam"],["blessing","Blessing"]]""",
                "extra/harmony.json" to fixture("harmony.json"),
            ),
        )
        launch()
        openPassage("Jude 1:1", "Jude 1:1")
        waitFor(descStartsWith("1. ")).performClick()
        waitFor(button(str(R.string.site_study_helps))).performClick()
        node(str(R.string.passage_tab_dict)).performClick()
        // The words of the verse with entries (dict/links), then Easton's entry with Smith's and the ISBE beside it.
        waitFor(button("James")).performClick()
        waitForText("Smith")
        waitForText("ISBE")
        waitForText(str(R.string.passage_all_words), substring = true)
        shot("44_study_dictionary")
        node(str(R.string.passage_tab_topics)).performClick()
        waitFor(button("Balaam")).performClick()
        waitForText("A prophet", substring = true)
        waitForText(str(R.string.passage_nave_license))
        shot("45_study_topic")
        back()
        // The harmony of the Gospels on Matthew 5:5.
        back()
        tab(R.string.site_t_study)
        waitFor(hasSetTextAction()).performTextReplacement("Matthew 5:5")
        waitFor(button("Matthew 5:5")).performClick()
        waitFor(descStartsWith("5. ")).performClick()
        waitFor(button(str(R.string.site_study_helps))).performClick()
        node(str(R.string.passage_tab_topics)).performClick()
        waitForText("§54", substring = true)
        waitForText("Luke 6:20–26", substring = true)
    }
}
