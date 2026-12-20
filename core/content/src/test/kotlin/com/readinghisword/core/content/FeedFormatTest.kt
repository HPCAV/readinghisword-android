package com.readinghisword.core.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The real feed format (readinghisword.com docs/app-feed.md). The fixtures in `src/test/resources/feed/` were
 * written by the site's own server/app/make-manifest.php (PR 50) from a small docroot: a manifest, its pack
 * lists and two bundles, byte for byte as the server makes them.
 */
class FeedFormatTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun fixture(path: String): File = File(javaClass.classLoader!!.getResource("feed/$path")!!.toURI())
    private val manifest by lazy { PackJson.parseManifest(fixture("manifest.json").readText()) }

    @Test fun parsesTheRealManifest() {
        assertEquals(1, manifest.format)
        assertEquals(1, manifest.minAppVersion)
        assertEquals("https://readinghisword.com", manifest.site)
        val kjv = manifest.pack("bible-kjv")!!
        assertEquals("bible", kjv.kind)
        assertEquals("/study/kjv/", kjv.base)
        assertEquals("bundled", kjv.defaultMode)
        assertEquals("KJV", kjv.bibleId)
        assertEquals("KJV", kjv.short)
        assertEquals(listOf("en"), kjv.defaultFor)
        assertEquals("public-domain", kjv.license)
        assertTrue(kjv.bundle!!.startsWith("bundles/bible-kjv-${kjv.version}"))
        assertEquals(64, kjv.bundleHash!!.length)
        val es = manifest.pack("outlines-es")!!
        assertEquals("outlines", es.kind)
        assertEquals("es", es.lang)
        assertEquals("auto", es.defaultMode)
        assertTrue(es.machineTranslated)
        assertEquals(listOf("lessons-index"), es.requires)
        assertEquals("/study/data/outlines/es/", es.base)
        assertEquals(listOf("es"), manifest.pack("bible-rvr1909")!!.defaultFor)
    }

    @Test fun versionIsTheHashOfTheListAndBase() {
        // Every list the server wrote: its version, the manifest's and ours agree.
        for (p in manifest.packs) {
            val list = PackJson.parsePackList(fixture("packs/${p.id}.json").readText())
            assertEquals(p.id, list.id)
            assertEquals(p.base, list.base)
            assertEquals(p.version, list.version)
            assertEquals(p.id, p.version, list.computedVersion())
        }
        // A pack of the live site (plans), checked with PHP's hash() by hand.
        val plans = listOf(PackFile("mcheyne.json", 24007, "690edb377e2dd8f7afd9aed3c5216b03543b54ff109384408c16f59a920848e2"))
        assertEquals("b4b9a461ef82da44", packVersion(plans, "/study/data/extra/plans/"))
        // The base is part of the version; the order is by path, bytewise (PHP's strcmp), whatever order the list is in.
        val a = PackFile("a.json", 1, "a".repeat(64))
        val b = PackFile("b/c.json", 2, "b".repeat(64))
        assertEquals("e09122d1571191fb", packVersion(listOf(b, a), "/study/x/"))
        assertTrue(packVersion(listOf(a, b), "/study/x/") != packVersion(listOf(a, b), "/study/y/"))
        val upper = PackFile("Z.json", 1, "c".repeat(64))
        val tilde = PackFile("lessons~x.html", 1, "d".repeat(64))
        assertEquals(packVersion(listOf(upper, a, tilde), "/"), packVersion(listOf(tilde, a, upper), "/"))
    }

    @Test fun languagePacksFollowDefaultForAndOutlines() {
        assertEquals(listOf("outlines-es", "bible-rvr1909"), manifest.languagePacks("es", "es", "RVR1909").map { it.id })
        // Portugal reads the Brazilian outlines; its default Bible isn't in this feed.
        assertEquals(listOf("outlines-pt"), manifest.languagePacks("pt-PT", "pt", "ALM1911").map { it.id })
        // English: no translated outlines; the KJV is the default (bundled, so the engine skips it).
        assertEquals(listOf("bible-kjv"), manifest.languagePacks("en", "en", "KJV").map { it.id })
        // Without defaultFor, the ui index's defaultBible finds the pack by bibleId.
        val noDefaultFor = manifest.copy(packs = manifest.packs.map { it.copy(defaultFor = emptyList()) })
        assertEquals(listOf("outlines-es", "bible-rvr1909"), noDefaultFor.languagePacks("es", "es", "RVR1909").map { it.id })
        val retired = manifest.copy(packs = manifest.packs.map { if (it.id == "outlines-es") it.copy(retired = true) else it })
        assertEquals(listOf("bible-rvr1909"), retired.languagePacks("es", "es", null).map { it.id })
    }

    @Test fun importsABundleFromTheFeed() {
        val store = PackStore(tmp.newFolder("content"))
        for (id in listOf("outlines-es", "bible-rvr1909")) {
            val entry = manifest.pack(id)!!
            val zip = fixture(entry.bundle!!)
            assertEquals(entry.bundleBytes, zip.length())
            assertEquals(entry.bundleHash, sha256Hex(zip))
            val r = zip.inputStream().use { RhwPack(store).import(it) }
            assertEquals(listOf(id), r.installed)
            val list = store.installed(id)!!
            assertEquals(entry.version, list.version)
            assertEquals(entry.base, list.base)
            list.files.forEach { f -> assertEquals(f.h, sha256Hex(File(store.packDir(id), f.p))) }
        }
        assertTrue(File(store.packDir("outlines-es"), "lessons~2025-10-12-gen-1.html").readText().contains("Era bueno"))
    }
}
