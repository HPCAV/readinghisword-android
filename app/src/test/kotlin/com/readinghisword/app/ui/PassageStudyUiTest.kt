package com.readinghisword.app.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import com.readinghisword.app.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The passage study tools from the chapter screen, with a study pack on the device and without one. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class PassageStudyUiTest : UiTestBase() {
    private fun fixture(name: String) = javaClass.getResourceAsStream("/passage/$name")!!.use { it.readBytes().decodeToString() }

    @Test
    fun studyAVerseWithItsPackInstalled() {
        installTestPack(app, "study-jude", "/study/data/jude/", mapOf("1.json" to fixture("jude-1.json")))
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
        // The app's WorkManager starts through androidx.startup, which Robolectric doesn't run. Nothing runs the
        // download here (and nothing is fetched): the test only checks it is queued through the content engine.
        WorkManager.initialize(app, Configuration.Builder().setExecutor { }.build())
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
}
