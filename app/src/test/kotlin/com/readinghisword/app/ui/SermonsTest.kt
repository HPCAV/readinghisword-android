package com.readinghisword.app.ui

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import com.readinghisword.app.R
import com.readinghisword.core.content.ContentEvents
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Sermons with fake installed packs (real files of the site): from Ruth 1:16 in the Bible to the list (the verse's
 * sermons first), the sermon itself from `sermons-by-spurgeon`, and the download prompt for a pack that isn't there.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class SermonsTest : UiTestBase() {
    private fun fixture(name: String) = javaClass.getResource("/sermons/$name")!!.readText()

    @Before
    fun packs() {
        // WorkManager as the app's startup provider sets it up on a device; its workers never run here (no network).
        runCatching { WorkManager.initialize(app, Configuration.Builder().setExecutor { }.build()) }
        // Each test starts without sermon packs (the app's files outlive a test in the same JVM).
        File(app.filesDir, "content").listFiles()?.filter { it.name.startsWith("sermons") || it.name == "bios" }?.forEach { it.deleteRecursively() }
        ContentEvents.packChanged("sermons-index")
        // Nothing queued from the feed behind the test's back.
        app.getSharedPreferences("sermons", 0).edit().putBoolean("auto_queued:sermons-index", true).commit()
        // The feed's last manifest, for the download sizes (as the content engine keeps it).
        File(app.filesDir, "content/.state").apply { mkdirs() }.resolve("manifest.json").writeText(
            """{"format":1,"generated":"2026-12-20T14:45:03Z","minAppVersion":1,"packs":[
              {"id":"sermons-by-mcheyne","kind":"sermons","title":"Sermons by Robert Murray M’Cheyne","version":"0123456789abcdef","bytes":2500000,"files":140,"list":"packs/sermons-by-mcheyne.json","base":"/study/sermons/","default":"optional","requires":["sermons-index"]},
              {"id":"bios","kind":"bios","title":"About the commentators and preachers","version":"0123456789abcdef","bytes":33548287,"files":1323,"list":"packs/bios.json","base":"/study/","default":"auto","requires":[]}
            ]}""",
        )
    }

    private fun installIndex() {
        installTestPack(app, "sermons-index", "/study/data/sermons/", mapOf("ruth.json" to fixture("ruth.json"), "2-john.json" to fixture("2-john.json"), "hi.json" to fixture("hi.json")))
        installTestPack(app, "sermons-by-spurgeon", "/study/sermons/", mapOf("spurgeon-2680.html" to fixture("sermon-spurgeon-2680.html")))
    }

    @Test
    fun fromTheVerseToTheSermon() {
        installIndex()
        launch()
        openPassage("Ruth 1:16", "Ruth 1:16")
        waitFor(descStartsWith("16. ")).performClick()
        waitForText(str(R.string.site_highlight))
        node(str(R.string.site_sermons)).performClick()
        // The sermons on 1:16 first, then the chapter's others (none here), then the letters.
        waitForText(str(R.string.site_sermons_on, "Ruth 1:16"))
        waitForText("Ruth Deciding for God")
        waitForText("A Gentle Heroine, a Gentile Convert")
        shot("40_sermons_on_verse")
        val titles = listOf("Ruth Deciding for God", "Follow Those Who Follow Christ", "A Gentle Heroine, a Gentile Convert", "Letter to Paula")
        val tops = titles.map { t -> compose.onNode(hasText(t)).fetchSemanticsNode().boundsInRoot.top }
        assertTrue("verse first, letters last: $tops", tops == tops.sorted())
        node("Ruth Deciding for God").performClick()
        waitForText(str(R.string.site_about_x, "C. H. Spurgeon"))
        val page = loaded()
        assertTrue(page.contains("THIS was a very brave, outspoken confession of faith."))
        assertTrue("no site header", !page.contains("masthead"))
        shot("41_sermon_reader")
        back()
        // A sermon whose pack isn't on the device: what it is, and a clear download through the content engine.
        node("Follow Those Who Follow Christ").performClick()
        waitForText(str(R.string.sermons_not_here))
        val label = str(R.string.sermons_pack_download, "Robert Murray M’Cheyne")
        waitFor(button(label, substring = true))
        waitForText("MB)", substring = true)
        shot("42_sermon_download")
        node(label, substring = true).performClick()
        // Queued through the content engine (its worker would download it when the network allows).
        waitForText(str(R.string.sermons_queued))
        val queued = WorkManager.getInstance(app).getWorkInfosForUniqueWork("pack-sermons-by-mcheyne").get()
        assertTrue("queued: $queued", queued.isNotEmpty())
    }

    @Test
    fun withoutTheListsAndFromMore() {
        launch()
        tab(R.string.site_t_more)
        node(str(R.string.site_sermons)).performClick()
        // No sermon lists on the device yet: the download prompt.
        waitForText(str(R.string.sermons_index_missing))
        waitFor(button(str(R.string.sermons_index_download), substring = true))
        installIndex()
        // Once the pack is there the books appear (the content engine's change event), Ruth with its count.
        waitFor(button("Ruth"))
        shot("43_sermons_home")
        node("Ruth").performClick()
        waitFor(button("1")).performClick()
        waitForText(str(R.string.site_sermons_on, "Ruth 1"))
        waitForText("Ruth Deciding for God")
        // The bios pack isn't here: the preachers page offers it with its size.
        back(); back()
        waitFor(button(str(R.string.sermons_preachers))).performClick()
        waitFor(button(str(R.string.sermons_bios_download), substring = true))
        waitForText("MB)", substring = true)
    }

    @Test
    fun chapterHasASermonsLink() {
        installIndex()
        launch()
        openPassage("Ruth 1", "Ruth 1")
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("sermons")
        waitFor(button(str(R.string.site_sermons_on, "Ruth 1"))).performClick()
        waitForText("Letter to Paula")
    }

    private fun loaded(): String {
        compose.waitForIdle()
        var found: WebView? = null
        scenario!!.onActivity { a ->
            fun walk(v: View) {
                if (v is WebView) found = v
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(a.window.decorView)
        }
        return checkNotNull(found) { "no WebView on screen" }.tag as String
    }
}
