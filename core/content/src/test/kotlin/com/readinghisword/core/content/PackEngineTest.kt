package com.readinghisword.core.content

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/** A tiny feed server: `/app/v1/manifest.json`, `/app/v1/packs/<id>.json`, `/files/<id>/<path>` with Range support. */
class FakeFeed : Dispatcher() {
    val files = Collections.synchronizedMap(HashMap<String, ByteArray>())   // "<id>/<path>" → bytes served
    val lists = Collections.synchronizedMap(HashMap<String, PackList>())
    var manifestFormat = 1
    var etag = "\"v1\""
    val log: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** Bytes to serve instead of the real ones (to simulate a corrupt file). */
    val corrupt = Collections.synchronizedMap(HashMap<String, ByteArray>())

    fun publish(id: String, version: String, content: Map<String, ByteArray>) {
        content.forEach { (p, b) -> files["$id/$p"] = b }
        lists[id] = PackList(id, version, "/files/$id/", content.map { (p, b) -> PackFile(p, b.size.toLong(), sha(b)) }.sortedBy { it.p })
    }

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        val range = request.headers["Range"]
        log += if (range != null) "$path $range" else path
        return when {
            path == "/app/v1/manifest.json" -> {
                if (request.headers["If-None-Match"] == etag) return MockResponse.Builder().code(304).build()
                val packs = lists.values.joinToString(",") { l ->
                    """{"id":"${l.id}","kind":"bible","title":"T ${l.id}","version":"${l.version}","bytes":${l.bytes},"files":${l.files.size},"list":"packs/${l.id}.json"}"""
                }
                MockResponse.Builder().code(200).addHeader("ETag", etag)
                    .body("""{"format":$manifestFormat,"generated":"x","minAppVersion":1,"packs":[$packs]}""").build()
            }
            path.startsWith("/app/v1/packs/") -> {
                val id = path.removePrefix("/app/v1/packs/").removeSuffix(".json")
                val l = lists[id] ?: return MockResponse.Builder().code(404).build()
                MockResponse.Builder().code(200).body(PackJson.writePackList(l)).build()
            }
            path.startsWith("/files/") -> {
                val key = path.removePrefix("/files/")
                val bytes = corrupt[key] ?: files[key] ?: return MockResponse.Builder().code(404).build()
                if (range != null) {
                    val start = range.removePrefix("bytes=").substringBefore('-').toLong()
                    if (start >= bytes.size) return MockResponse.Builder().code(416).build()
                    MockResponse.Builder().code(206)
                        .addHeader("Content-Range", "bytes $start-${bytes.size - 1}/${bytes.size}")
                        .body(Buffer().write(bytes, start.toInt(), bytes.size - start.toInt())).build()
                } else {
                    MockResponse.Builder().code(200).body(Buffer().write(bytes)).build()
                }
            }
            else -> MockResponse.Builder().code(404).build()
        }
    }

    fun fileRequests() = log.filter { it.startsWith("/files/") }
}

fun sha(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

class PackEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var feed: FakeFeed
    private lateinit var store: PackStore
    private lateinit var http: OkHttpClient
    private lateinit var client: ManifestClient
    private lateinit var installer: PackInstaller
    private lateinit var bundledRoot: File

    @Before fun setUp() {
        feed = FakeFeed()
        server = MockWebServer()
        server.dispatcher = feed
        server.start()
        http = OkHttpClient()
        bundledRoot = tmp.newFolder("assets")
        store = PackStore(tmp.newFolder("content"), DirBundledSource(bundledRoot))
        client = ManifestClient(http, server.url("/app/v1/manifest.json").toString(), store.stateDir, appVersion = 1)
        installer = PackInstaller(store, http)
    }

    @After fun tearDown() {
        server.close()
    }

    private fun bytes(n: Int, seed: Int) = Random(seed).nextBytes(n)

    private fun install(id: String, progress: InstallProgress = { _, _ -> }): InstallResult = runBlocking {
        val m = client.fetch().manifest
        val pack = m.pack(id)!!
        val list = client.fetchPackList(pack)
        installer.install(list, { client.fileUrl(pack, list, it) }, progress)
    }

    private fun assertInstalled(id: String, content: Map<String, ByteArray>, version: String) {
        val inst = store.installed(id)
        assertNotNull("pack $id installed", inst)
        assertEquals(version, inst!!.version)
        val dir = store.packDir(id)
        val onDisk = dir.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).path }.toSet()
        assertEquals(content.keys + PackStore.PACK_JSON, onDisk)
        content.forEach { (p, b) -> assertArrayEquals(p, b, File(dir, p).readBytes()) }
        assertFalse(store.stagingDir(id).exists())
    }

    @Test fun installsAPack() {
        val content = mapOf("Gen.json" to bytes(1000, 1), "sub/Exo.json" to bytes(70_000, 2), "empty.txt" to ByteArray(0))
        feed.publish("bible-test", "v1", content)
        val r = install("bible-test")
        assertEquals(3, r.downloaded)
        assertInstalled("bible-test", content, "v1")
        assertEquals(listOf("bible-test"), store.installedIds())
        // Installing the same version again does nothing.
        feed.log.clear()
        assertTrue(install("bible-test").alreadyInstalled)
        assertTrue(feed.fileRequests().isEmpty())
    }

    @Test fun interruptedInstallResumesWithRangeAndConverges() {
        val big = bytes(900_000, 3)
        val content = mapOf("a.json" to bytes(5_000, 4), "big.bin" to big, "z.json" to bytes(5_000, 5))
        feed.publish("words", "v1", content)
        class Killed : RuntimeException()
        // "Kill" the install once part of big.bin has arrived.
        try {
            install("words") { done, _ -> if (done in 5_001 until 5_000 + big.size) throw Killed() }
            fail("should have been killed")
        } catch (_: Killed) {
        }
        assertNull("partial pack never visible", store.installed("words"))
        assertFalse(store.packDir("words").exists())
        val part = File(store.stagingDir("words"), "big.bin.part")
        assertTrue(part.length() in 1 until big.size)
        val had = part.length()

        feed.log.clear()
        val r = install("words")
        assertInstalled("words", content, "v1")
        // a.json was already staged; big.bin resumed from where it stopped; z.json fetched fresh.
        assertEquals(listOf("/files/words/big.bin bytes=$had-", "/files/words/z.json"), feed.fileRequests())
        assertEquals(2, r.downloaded)
    }

    @Test fun killedDuringSwapRecovers() {
        val v1 = mapOf("a" to bytes(100, 6))
        feed.publish("p", "v1", v1)
        install("p")
        // Simulate a kill between the two renames of an update: old copy moved aside, new staging complete.
        val v2 = mapOf("a" to bytes(100, 7))
        feed.publish("p", "v2", v2)
        val staging = store.stagingDir("p").apply { mkdirs() }
        File(staging, "a").writeBytes(v2.getValue("a"))
        File(staging, PackStore.PACK_JSON).writeText(PackJson.writePackList(feed.lists.getValue("p")))
        store.oldRoot.mkdirs()
        assertTrue(store.packDir("p").renameTo(File(store.oldRoot, "p")))
        store.recoverAll()
        assertInstalled("p", v2, "v2")
        assertFalse(File(store.oldRoot, "p").exists())

        // Kill after "move old aside" with no complete staging: roll back to the old copy.
        File(store.oldRoot.apply { mkdirs() }, "p").also { assertTrue(store.packDir("p").renameTo(it)) }
        store.recoverAll()
        assertInstalled("p", v2, "v2")
    }

    @Test fun hashMismatchIsRejected() {
        val content = mapOf("a.json" to bytes(2_000, 8), "b.json" to bytes(2_000, 9))
        feed.publish("bad", "v1", content)
        feed.corrupt["bad/b.json"] = bytes(2_000, 10)
        try {
            install("bad")
            fail("should reject")
        } catch (e: HashMismatchException) {
            assertEquals("b.json", e.path)
        }
        assertNull(store.installed("bad"))
        assertFalse(store.packDir("bad").exists())
        assertFalse(File(store.stagingDir("bad"), "b.json").exists())
        assertFalse(File(store.stagingDir("bad"), "b.json.part").exists())

        // The server is fixed: the retry downloads only the bad file and installs.
        feed.corrupt.clear()
        feed.log.clear()
        install("bad")
        assertEquals(listOf("/files/bad/b.json"), feed.fileRequests())
        assertInstalled("bad", content, "v1")
    }

    @Test fun updateDownloadsOnlyChangedFiles() {
        val v1 = (1..10).associate { "f$it.json" to bytes(3_000, it) }
        feed.publish("outlines-en", "v1", v1)
        install("outlines-en")
        val v2 = v1.toMutableMap().apply {
            put("f3.json", bytes(3_000, 300))      // changed
            remove("f5.json")                     // removed
            put("new.json", bytes(500, 400))      // added
            put("renamed.json", v1.getValue("f7.json")) // same bytes at a new path: reused, not downloaded
        }
        feed.files.clear()
        feed.publish("outlines-en", "v2", v2)
        feed.log.clear()
        val r = install("outlines-en")
        assertEquals(listOf("/files/outlines-en/f3.json", "/files/outlines-en/new.json"), feed.fileRequests().sorted())
        assertEquals(2, r.downloaded)
        assertEquals(v2.size - 2, r.reused)
        assertInstalled("outlines-en", v2, "v2")
    }

    @Test fun updateOfABundledPackReusesBundledFiles() {
        val v1 = mapOf("Gen.json" to bytes(4_000, 11), "Exo.json" to bytes(4_000, 12))
        val dir = File(bundledRoot, "bible-kjv").apply { mkdirs() }
        v1.forEach { (p, b) -> File(dir, p).writeBytes(b) }
        File(dir, PackStore.PACK_JSON).writeText(
            PackJson.writePackList(PackList("bible-kjv", "b1", null, v1.map { (p, b) -> PackFile(p, b.size.toLong(), sha(b)) })),
        )
        assertEquals("b1", store.current("bible-kjv")!!.version)
        val v2 = v1 + ("Exo.json" to bytes(4_000, 13))
        feed.publish("bible-kjv", "v2", v2)
        install("bible-kjv")
        assertEquals(listOf("/files/bible-kjv/Exo.json"), feed.fileRequests())
        assertInstalled("bible-kjv", v2, "v2")
        // Removing the download shows the bundled copy again.
        store.remove("bible-kjv")
        assertEquals("b1", store.current("bible-kjv")!!.version)
        assertArrayEquals(v1.getValue("Exo.json"), store.open("bible-kjv", "Exo.json")!!.readBytes())
    }

    @Test fun removeDeletesThePackAndPartialDownloads() {
        val content = mapOf("a" to bytes(100, 14))
        feed.publish("gone", "v1", content)
        install("gone")
        File(store.stagingDir("gone").apply { mkdirs() }, "x.part").writeBytes(bytes(10, 15))
        val gen = ContentEvents.generation.value
        store.remove("gone")
        assertNull(store.installed("gone"))
        assertFalse(store.packDir("gone").exists())
        assertFalse(store.stagingDir("gone").exists())
        assertTrue(store.installedIds().isEmpty())
        assertTrue(ContentEvents.generation.value > gen)
    }

    @Test fun manifestUsesETagAndRefusesNewerFormat() = runBlocking {
        feed.publish("a", "v1", mapOf("x" to bytes(10, 16)))
        val first = client.fetch()
        assertFalse(first.notModified)
        assertEquals(listOf("a"), first.manifest.packs.map { it.id })
        val second = client.fetch()
        assertTrue(second.notModified)
        assertEquals(first.manifest, second.manifest)
        assertEquals(first.manifest, client.cached())

        feed.etag = "\"v2\""
        feed.manifestFormat = 2
        try {
            client.fetch()
            fail("format 2 must be refused")
        } catch (_: UnsupportedManifestException) {
        }
        // The last good manifest is kept.
        assertEquals(first.manifest, client.cached())
    }

    @Test fun fileUrlsResolveAgainstBase() {
        val c = ManifestClient(http, "https://readinghisword.com/app/v1/manifest.json", store.stateDir)
        val pack = PackJson.parseManifest("""{"format":1,"packs":[{"id":"bible-kjv","version":"1","list":"packs/bible-kjv.json"}]}""").packs.single()
        assertEquals("https://readinghisword.com/app/v1/packs/bible-kjv.json", c.listUrl(pack).toString())
        val list = PackList("bible-kjv", "1", "/study/kjv/", emptyList())
        assertEquals("https://readinghisword.com/study/kjv/Gen.json", c.fileUrl(pack, list, PackFile("Gen.json", 1, "0".repeat(64))).toString())
        assertEquals(
            "https://readinghisword.com/study/kjv/a%20b/c%23d.json",
            c.fileUrl(pack, list, PackFile("a b/c#d.json", 1, "0".repeat(64))).toString(),
        )
    }

    @Test fun unsafePathsAreRejected() {
        for (p in listOf("../x", "/etc/passwd", "a/../../b", "pack.json", "a//b")) {
            try {
                PackJson.parsePackList("""{"id":"x","version":"1","files":[{"p":"$p","b":1,"h":"${"0".repeat(64)}"}]}""")
                fail("accepted $p")
            } catch (_: InvalidPackException) {
            }
        }
    }

    @Test fun rhwpackExportImportRoundTrip() {
        val content = mapOf("Gen.json" to bytes(5_000, 17), "dir/b.svg" to bytes(300, 18))
        feed.publish("bible-x", "v1", content)
        install("bible-x")
        val out = ByteArrayOutputStream()
        RhwPack(store).export(listOf("bible-x"), out)

        val other = PackStore(tmp.newFolder("other"))
        val r = RhwPack(other).import(ByteArrayInputStream(out.toByteArray()))
        assertEquals(listOf("bible-x"), r.installed)
        assertEquals("v1", other.installed("bible-x")!!.version)
        content.forEach { (p, b) -> assertArrayEquals(b, File(other.packDir("bible-x"), p).readBytes()) }
        // Same version again: left alone.
        assertEquals(listOf("bible-x"), RhwPack(other).import(ByteArrayInputStream(out.toByteArray())).unchanged)
        assertFalse(File(other.root, ".import").exists())
    }

    @Test fun rhwpackWithSeveralPacksRoundTrips() {
        val x = mapOf("Gen.json" to bytes(4_000, 21), "img/a.png" to bytes(700, 22))
        val y = mapOf("Exo.json" to bytes(3_000, 23))
        val z = mapOf("z.json" to bytes(100, 24))
        feed.publish("bible-x", "v1", x)
        feed.publish("bible-y", "v2", y)
        feed.publish("notes-z", "v3", z)
        install("bible-x")
        install("bible-y")
        install("notes-z")
        val out = ByteArrayOutputStream()
        RhwPack(store).export(listOf("bible-x", "bible-y", "bible-x"), out)   // a repeated id is written once

        val other = PackStore(tmp.newFolder("several"))
        val r = RhwPack(other).import(ByteArrayInputStream(out.toByteArray()))
        assertEquals(listOf("bible-x", "bible-y"), r.installed.sorted())
        assertEquals("v1", other.installed("bible-x")!!.version)
        assertEquals("v2", other.installed("bible-y")!!.version)
        assertNull(other.installed("notes-z"))
        x.forEach { (p, b) -> assertArrayEquals(b, File(other.packDir("bible-x"), p).readBytes()) }
        y.forEach { (p, b) -> assertArrayEquals(b, File(other.packDir("bible-y"), p).readBytes()) }
        // And that device can pass them on in turn.
        val again = ByteArrayOutputStream()
        RhwPack(other).export(listOf("bible-x", "bible-y"), again)
        val third = PackStore(tmp.newFolder("third"))
        assertEquals(listOf("bible-x", "bible-y"), RhwPack(third).import(ByteArrayInputStream(again.toByteArray())).installed.sorted())
    }

    @Test fun rhwpackExportHasTheFeedLayout() {
        val content = mapOf("Gen.json" to bytes(50, 21), "x/y.svg" to bytes(20, 22))
        feed.publish("bible-y", "v1", content)
        install("bible-y")
        val out = ByteArrayOutputStream()
        RhwPack(store).export(listOf("bible-y"), out)
        val names = mutableListOf<String>()
        java.util.zip.ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                names += e.name
                if (e.name == "rhwpack.json") {
                    val entries = PackJson.parseRhwPackInfo(z.readBytes().decodeToString())
                    assertEquals(listOf("bible-y"), entries.map { it.id })
                    assertEquals("v1", entries.single().version)
                }
                if (e.name == "packs/bible-y.json") assertEquals(store.installed("bible-y"), PackJson.parsePackList(z.readBytes().decodeToString()))
            }
        }
        assertEquals(listOf("rhwpack.json", "packs/bible-y.json", "bible-y/Gen.json", "bible-y/x/y.svg"), names)
    }

    private fun zip(vararg entries: Pair<String, ByteArray>) = ByteArrayOutputStream().also { bo ->
        ZipOutputStream(bo).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    @Test fun rhwpackImportRejectsTamperedFiles() {
        val good = bytes(100, 19)
        val list = PackList("tampered", "v1", null, listOf(PackFile("a", 100, sha(good))))
        val zipped = zip("packs/tampered.json" to PackJson.writePackList(list).toByteArray(), "tampered/a" to bytes(100, 20))
        try {
            RhwPack(store).import(ByteArrayInputStream(zipped))
            fail("tampered file accepted")
        } catch (_: HashMismatchException) {
        }
        assertNull(store.installed("tampered"))
        assertFalse(File(store.root, ".import").exists())

        for (bad in listOf(
            zip("tampered/../../evil" to byteArrayOf(1)),                                     // zip slip
            zip("tampered/a" to good),                                                        // files without a list
            zip("packs/tampered.json" to PackJson.writePackList(list).toByteArray()),         // a list without its files
            zip("packs/x/y.json" to byteArrayOf(1)),
        )) {
            try {
                RhwPack(store).import(ByteArrayInputStream(bad))
                fail("bad file accepted")
            } catch (_: InvalidPackException) {
            }
        }
        val newer = zip(
            "rhwpack.json" to """{"format":2,"app":"readinghisword","packs":[]}""".toByteArray(),
            "packs/tampered.json" to PackJson.writePackList(list).toByteArray(),
            "tampered/a" to good,
        )
        try {
            RhwPack(store).import(ByteArrayInputStream(newer))
            fail("newer format accepted")
        } catch (_: UnsupportedManifestException) {
        }
        assertNull(store.installed("tampered"))
    }
}
