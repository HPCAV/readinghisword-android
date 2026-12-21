package com.readinghisword.app.content

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.readinghisword.app.ui.installTestPack
import com.readinghisword.core.content.ContentEngine
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.content.Manifest
import com.readinghisword.core.content.ManifestPack
import com.readinghisword.core.content.PackFile
import com.readinghisword.core.content.packVersion
import com.readinghisword.core.content.sha256Hex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/**
 * The daily feed check (ContentEngine.refreshCatalogs): at most once a day, newer small catalogs queued on any network,
 * the reader's big packs (and Bibles) only on Wi‑Fi; and the translated-sermon languages read from the sermons-index pack.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class CatalogRefreshTest {
    private val app: Context get() = ApplicationProvider.getApplicationContext()

    // One engine per process (it outlives each test's application), so packs go where its store is.
    private val engine get() = ContentEngine.get(app)
    private val wm get() = WorkManager.getInstance(app)

    @Before
    fun setUp() {
        // WorkManager as the app's startup provider sets it up on a device; its workers never run here (no network).
        runCatching { WorkManager.initialize(app, Configuration.Builder().setExecutor { }.build()) }
        wm.cancelAllWork().result.get()
        wm.pruneWork().result.get()
        engine.setAllowMobileData(false)
    }

    /** Puts a pack in the engine's store as an install leaves it; returns its version. */
    private fun install(id: String, files: Map<String, String>, base: String = "/test/$id/"): String {
        val dir = File(engine.store.root, id).apply { deleteRecursively(); mkdirs() }
        val list = files.map { (p, text) ->
            val f = File(dir, p).apply { writeText(text) }
            PackFile(p, f.length(), sha256Hex(f))
        }
        val version = packVersion(list, base)
        val json = list.joinToString(",", "[", "]") { """{"p":"${it.p}","b":${it.b},"h":"${it.h}"}""" }
        File(dir, "pack.json").writeText("""{"id":"$id","version":"$version","base":"$base","files":$json}""")
        ContentEvents.packChanged(id)
        return version
    }

    private fun entry(id: String, kind: String, version: String, bytes: Long, default: String = "optional", retired: Boolean = false) =
        ManifestPack(id, kind, null, id, version, bytes, 1, "packs/$id.json", null, null, emptyList(), null, retired, defaultMode = default)

    private fun manifest(vararg packs: ManifestPack) = Manifest(1, "2026-12-21T00:00:00Z", 1, packs.toList())

    private fun queued(id: String): WorkInfo? =
        wm.getWorkInfosForUniqueWork(ContentEngine.uniqueName(id)).get().firstOrNull { !it.state.isFinished }

    @Test
    fun checksTheFeedAtMostOnceADay() = runBlocking<Unit> {
        val t = 1_000_000_000_000_000L   // Far after any other test's clock.
        assertTrue(engine.catalogCheckDue(t))
        assertTrue(engine.scheduleCatalogRefresh(t))
        val work = wm.getWorkInfosForUniqueWork(ContentEngine.CATALOG_WORK).get()
        assertEquals(1, work.size)
        assertEquals(NetworkType.CONNECTED, work[0].constraints.requiredNetworkType)
        // Until the feed answers, the next start asks again, but the queued check isn't doubled.
        assertTrue(engine.scheduleCatalogRefresh(t + 1000))
        assertEquals(1, wm.getWorkInfosForUniqueWork(ContentEngine.CATALOG_WORK).get().count { !it.state.isFinished })
        // A failed check (offline) records nothing.
        assertThrows(IOException::class.java) { runBlocking { engine.refreshCatalogs(t) { throw IOException("offline") } } }
        assertTrue(engine.catalogCheckDue(t + 1000))
        // A good one: no new check for a day.
        engine.refreshCatalogs(t) { manifest() }
        wm.cancelAllWork().result.get()
        wm.pruneWork().result.get()
        assertFalse(engine.catalogCheckDue(t + 60 * 60 * 1000))
        assertFalse(engine.scheduleCatalogRefresh(t + 23 * 60 * 60 * 1000))
        assertTrue(wm.getWorkInfosForUniqueWork(ContentEngine.CATALOG_WORK).get().isEmpty())
        assertTrue(engine.catalogCheckDue(t + ContentEngine.CATALOG_CHECK_INTERVAL_MS))
        assertTrue(engine.scheduleCatalogRefresh(t + ContentEngine.CATALOG_CHECK_INTERVAL_MS))
    }

    @Test
    fun newerSmallCatalogsUpdateOnAnyNetwork() = runBlocking<Unit> {
        val outlines = install("outlines-xq", mapOf("a.html" to "<p>old</p>"))
        val sermons = install("sermons-index", mapOf("ruth.json" to "{}"), "/study/data/sermons/")
        val plans = install("plans", mapOf("mcheyne.json" to "[]"), "/app/v1/plans/")
        val queued = engine.refreshCatalogs(System.currentTimeMillis()) {
            manifest(
                entry("outlines-xq", "outlines", "1111111111111111", 3_000_000, "auto"),
                entry("sermons-index", "sermons-index", "2222222222222222", 3_030_178, "auto"),
                entry("plans", "plans", plans, 24_007, "bundled"),   // Unchanged: nothing to do.
                entry("lessons-index", "lessons", outlines, 912_270, "bundled", retired = true),
            )
        }
        assertTrue(queued.toString(), "outlines-xq" in queued && "sermons-index" in queued)
        assertFalse("plans" in queued)
        assertFalse("lessons-index" in queued)
        assertNull(queued("plans"))
        for (id in listOf("outlines-xq", "sermons-index")) {
            val w = queued(id)!!
            assertEquals(id, NetworkType.CONNECTED, w.constraints.requiredNetworkType)
            assertFalse(id, "wifi-only" in w.tags)
        }
        assertTrue(sermons.isNotEmpty())
        File(engine.store.root, "outlines-xq").deleteRecursively()
        File(engine.store.root, "sermons-index").deleteRecursively()
        File(engine.store.root, "plans").deleteRecursively()
    }

    @Test
    fun bigReaderPacksAndBiblesWaitForWifi() = runBlocking<Unit> {
        install("bible-xq", mapOf("Gen.json" to "{}"), "/study/xq/")
        install("sermons-by-xq", mapOf("xq-0001.html" to "<p/>"), "/study/sermons/")
        install("outlines-xr", mapOf("a.html" to "<p>old</p>"))
        // Even when the reader allows their own downloads on mobile data.
        engine.setAllowMobileData(true)
        val queued = engine.refreshCatalogs(System.currentTimeMillis()) {
            manifest(
                entry("bible-xq", "bible", "3333333333333333", 4_000_000, "auto"),   // Small, but a Bible.
                entry("sermons-by-xq", "sermons", "4444444444444444", 52_000_000),
                entry("outlines-xr", "outlines", "5555555555555555", 6_700_000, "auto"),   // A catalog over 5 MB.
            )
        }
        assertEquals(setOf("bible-xq", "sermons-by-xq", "outlines-xr"), queued.toSet())
        for (id in listOf("bible-xq", "sermons-by-xq")) {
            val w = queued(id)!!
            assertEquals(id, NetworkType.UNMETERED, w.constraints.requiredNetworkType)
            assertTrue(id, "wifi-only" in w.tags)
        }
        // A large catalog follows the reader's rule (here: mobile data allowed).
        assertEquals(NetworkType.CONNECTED, queued("outlines-xr")!!.constraints.requiredNetworkType)
        // Turning mobile data off again keeps the background updates on Wi‑Fi (and the large catalog moves there too).
        engine.setAllowMobileData(false)
        assertEquals(NetworkType.UNMETERED, queued("bible-xq")!!.constraints.requiredNetworkType)
        assertEquals(NetworkType.UNMETERED, queued("outlines-xr")!!.constraints.requiredNetworkType)
        // A download the reader queued themselves is left as it is.
        wm.cancelAllWork().result.get()
        engine.enqueueInstall("bible-xq", 4_000_000)
        val before = queued("bible-xq")!!.id
        val again = engine.refreshCatalogs(System.currentTimeMillis()) { manifest(entry("bible-xq", "bible", "3333333333333333", 4_000_000)) }
        assertFalse("bible-xq" in again)
        assertEquals(before, queued("bible-xq")!!.id)
        listOf("bible-xq", "sermons-by-xq", "outlines-xr").forEach { File(engine.store.root, it).deleteRecursively() }
    }

    @Test
    fun catalogKinds() {
        assertTrue(ContentEngine.isCatalogPack(entry("ui", "ui", "v", 1_039_127, "bundled")))
        assertTrue(ContentEngine.isCatalogPack(entry("study-core", "study-core", "v", 107_967, "bundled")))
        assertTrue(ContentEngine.isCatalogPack(entry("figures", "figures", "v", 448_098, "bundled")))
        assertTrue(ContentEngine.isCatalogPack(entry("outlines-en", "outlines", "v", 3_397_556, "bundled")))
        assertFalse(ContentEngine.isCatalogPack(entry("bible-kjv", "bible", "v", 4_366_014, "bundled")))
        assertFalse(ContentEngine.isCatalogPack(entry("bios", "bios", "v", 37_277_830, "auto")))
        assertFalse(ContentEngine.isCatalogPack(entry("study-john", "study-book", "v", 900_000)))
        assertTrue(ContentEngine.isCatalogPack(entry("outlines-ta", "outlines", "v", 6_737_315, "auto")))
    }

    @Test
    fun sermonTranslationLanguagesComeFromTheInstalledIndex() {
        val repo = SermonRepository.get(app)
        installTestPack(app, SermonRepository.INDEX, "/study/data/sermons/", mapOf(
            "ruth.json" to "{}",
            "job.json" to "{}",
            "hi.json" to """["spurgeon-0130"]""",
            "es.json" to """["spurgeon-0130","augustine-0006"]""",
            "ar.json" to """["augustine-0006"]""",
        ))
        assertEquals(listOf("ar", "es", "hi"), repo.translationLangs())
        assertEquals(listOf("es", "hi"), repo.translationsOf("spurgeon-0130"))
        assertEquals(listOf("ar", "es"), repo.translationsOf("augustine-0006"))
        assertEquals(setOf("spurgeon-0130", "augustine-0006"), repo.translated("es-MX"))
        // An update of the pack with a new language is picked up (the caches follow ContentEvents).
        installTestPack(app, SermonRepository.INDEX, "/study/data/sermons/", mapOf("ruth.json" to "{}", "sw.json" to """["spurgeon-0130"]"""))
        assertEquals(listOf("sw"), repo.translationLangs())
        assertEquals(listOf("sw"), repo.translationsOf("spurgeon-0130"))
        File(app.filesDir, "content/${SermonRepository.INDEX}").deleteRecursively()
        ContentEvents.packChanged(SermonRepository.INDEX)
    }
}
