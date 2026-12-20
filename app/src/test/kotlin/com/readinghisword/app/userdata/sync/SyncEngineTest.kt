package com.readinghisword.app.userdata.sync

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.userdata.ExportCrypto
import com.readinghisword.app.userdata.ExportFormat
import com.readinghisword.app.userdata.ReaderData
import com.readinghisword.app.userdata.UserDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Devices syncing through a shared folder (docs/kit/05): each device is its own userdata.db; the folder is a
 * plain directory behind [SyncFolder], the interface the SAF folder implements too.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SyncEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var now = 1_797_000_000_000L
    private val opened = mutableListOf<UserDataStore>()
    private var dbCount = 0

    private fun device(name: String = "dev${dbCount++}.db", keepTombstones: Boolean = true) =
        UserDataStore(context, clock = { now }, dbName = name, keepTombstones = { keepTombstones }).also { opened += it }

    @After
    fun close() = opened.forEach { it.close() }

    private fun verse(label: String) = mapOf("t" to "verse", "label" to label)

    private suspend fun UserDataStore.sync(folder: SyncFolder, pass: String? = null, last: String? = null) =
        SyncEngine(this, { now }).sync(folder, pass, last)

    /** Three devices with overlapping, conflicting and deleted records. */
    private suspend fun edits(a: UserDataStore, b: UserDataStore, c: UserDataStore) {
        a.setMark("v:genesis/1/1", verse("Genesis 1:1"), highlight = "green", note = "from A")
        b.setMark("v:john/3/16", verse("John 3:16"), bookmarked = true)
        c.setMark("v:ruth/1/16", verse("Ruth 1:16"), note = "whither thou goest")
        a.setRead("lesson1", true)
        now += 1_000
        b.setMark("v:genesis/1/1", verse("Genesis 1:1"), highlight = "blue", note = "from B, later")   // B's edit is newer
        c.setRead("lesson2", true)
        a.setPlan(buildJsonObject { put("series", "genesis"); put("start", "lesson1"); put("cadence", "daily"); put("startDate", "2026-12-14") })
        now += 1_000
        c.setMark("v:john/3/16", verse("John 3:16"), note = "C's own copy")
        c.deleteMark("v:john/3/16")                                                                   // C's delete is newest
        b.setSetting("reading.size", JsonPrimitive(130))
        a.setLastLesson("lesson1", "Genesis 1")
        now += 1_000
    }

    private fun permutations(xs: List<Int>): List<List<Int>> =
        if (xs.size <= 1) listOf(xs) else xs.flatMap { x -> permutations(xs - x).map { listOf(x) + it } }

    @Test
    fun threeDevicesConvergeInAnyOrder() = runBlocking {
        val results = permutations(listOf(0, 1, 2)).map { order ->
            val folder = FileSyncFolder(tmp.newFolder())
            val devs = listOf(device(), device(), device())
            edits(devs[0], devs[1], devs[2])
            // Two rounds in this order are always enough: the last device of round 1 has everything.
            repeat(2) { order.forEach { i -> assertTrue(devs[i].sync(folder).ok); now += 10 } }
            val first = devs[0].data.value
            devs.forEach { assertEquals("devices differ after order $order", first, it.data.value) }
            // Exactly one file per device, and nothing half-written left behind.
            assertEquals(devs.map { SyncEngine.fileName(it.deviceId) }.sorted(), folder.list())
            // A third round changes nothing anywhere.
            devs.forEach { assertFalse(it.sync(folder).summary.changed) }
            first
        }
        val r = results.first()
        // The outcome is the merge rule's, whatever the order: B's later edit wins, C's delete wins, all else kept.
        assertEquals("blue", r.marks.getValue("v:genesis/1/1").site["hl"].let { (it as JsonPrimitive).content })
        assertTrue(r.marks.getValue("v:john/3/16").isDeleted)
        assertFalse(r.marks.getValue("v:ruth/1/16").isDeleted)
        assertEquals(setOf("l:lesson1", "l:lesson2"), r.read.keys)
        assertEquals(1, r.plans.size)
        assertEquals(JsonPrimitive(130), r.settings.getValue("reading.size").value)
        assertTrue(r.history.keys.contains(UserDataStore.lessonTarget("lesson1")))
        // Each order's devices hold the same records (ids, deviceIds and times differ between runs, so compare shape).
        results.forEach { assertEquals(r.marks.mapValues { it.value.isDeleted }, it.marks.mapValues { m -> m.value.isDeleted }) }
    }

    @Test
    fun ownFileIsWrittenOnlyWhenSomethingChanged() = runBlocking {
        val folder = FileSyncFolder(tmp.newFolder())
        val a = device()
        a.setMark("v:genesis/1/1", verse("Genesis 1:1"), bookmarked = true)
        val first = a.sync(folder)
        assertTrue(first.wrote)
        now += 60_000
        val second = a.sync(folder, last = first.written)
        assertTrue(second.ok)
        assertFalse(second.wrote)
        a.setRead("lesson1", true)
        assertTrue(a.sync(folder, last = second.written).wrote)
        // A new passphrase rewrites the file even with the same data.
        assertTrue(a.sync(folder, pass = "a long passphrase", last = second.written).wrote)
    }

    @Test
    fun interruptedWriteLeavesTheFolderAndDatabaseWhole() = runBlocking {
        val dir = tmp.newFolder()
        val good = FileSyncFolder(dir)
        val a = device("a.db")
        val b = device("b.db")
        a.setMark("v:genesis/1/1", verse("Genesis 1:1"), note = "first")
        b.setMark("v:john/1/1", verse("John 1:1"), note = "in the beginning was the Word")
        assertTrue(a.sync(good).ok)
        assertTrue(b.sync(good).ok)
        val ownName = SyncEngine.fileName(a.deviceId)
        val before = dir.listFiles()!!.associate { it.name to it.readBytes() }

        // The connection drops half-way through writing A's file.
        now += 1_000
        a.setMark("v:genesis/1/1", verse("Genesis 1:1"), note = "second")
        val failing = FileSyncFolder(dir) { out -> FailAfter(out, 40) }
        val r = a.sync(failing)
        assertFalse(r.ok)
        assertEquals(setOf(SyncEngine.Problem.UNREACHABLE), r.problems)
        // Every file in the folder is exactly as before: A's old file whole, B's untouched, no partial file left.
        assertEquals(before.keys, dir.listFiles()!!.map { it.name }.toSet())
        before.forEach { (name, bytes) -> assertTrue("$name changed", bytes.contentEquals(File(dir, name).readBytes())) }
        // A's database is whole and has both A's edit and what it read from B.
        val reopened = device("a.db")
        assertEquals(a.data.value, reopened.data.value)
        assertEquals("second", (reopened.data.value.marks.getValue("v:genesis/1/1").site["note"] as JsonPrimitive).content)
        assertNotNull(reopened.data.value.marks["v:john/1/1"])

        // A temporary file left by a process killed mid-write is ignored, and the next sync succeeds.
        File(dir, SyncEngine.tempName(ownName)).writeText("{\"app\":\"readinghisword\",\"marks\":{")
        assertTrue(a.sync(good).ok)
        assertTrue(b.sync(good).ok)
        assertEquals("second", (b.data.value.marks.getValue("v:genesis/1/1").site["note"] as JsonPrimitive).content)
    }

    @Test
    fun unreachableFolderChangesNothing() = runBlocking {
        val a = device()
        a.setMark("v:genesis/1/1", verse("Genesis 1:1"), bookmarked = true)
        val before = a.data.value
        val gone = FileSyncFolder(File(tmp.root, "not-there"))
        val r = a.sync(gone)
        assertFalse(r.ok)
        assertEquals(setOf(SyncEngine.Problem.UNREACHABLE), r.problems)
        assertEquals(before, a.data.value)

        val noAccess = object : SyncFolder {
            override fun list(): List<String> = throw SecurityException("permission revoked")
            override fun read(name: String): String? = null
            override fun writeAtomically(name: String, text: String) = Unit
            override fun delete(name: String) = Unit
        }
        assertEquals(setOf(SyncEngine.Problem.NO_ACCESS), a.sync(noAccess).problems)
    }

    @Test
    fun damagedFileIsSkippedAndTheRestSyncs() = runBlocking {
        val dir = tmp.newFolder()
        val folder = FileSyncFolder(dir)
        val b = device()
        b.setMark("v:john/1/1", verse("John 1:1"), bookmarked = true)
        assertTrue(b.sync(folder).ok)
        File(dir, "rhw-sync-broken.json").writeText("{\"app\":\"readinghisword\",\"marks\":{\"v:x")
        File(dir, "notes.txt").writeText("not ours")
        val a = device()
        val r = a.sync(folder)
        assertTrue(r.ok)
        assertEquals(setOf(SyncEngine.Problem.DAMAGED), r.problems)
        assertNotNull(a.data.value.marks["v:john/1/1"])
        assertEquals("not ours", File(dir, "notes.txt").readText())
    }

    @Test
    fun encryptedSyncFiles() = runBlocking {
        val dir = tmp.newFolder()
        val folder = FileSyncFolder(dir)
        val pass = "seek ye first the kingdom"
        val a = device()
        val b = device()
        a.setMark("v:matthew/6/33", verse("Matthew 6:33"), note = "a private note")
        b.setMark("v:psalms/23/1", verse("Psalm 23:1"), bookmarked = true)
        assertTrue(a.sync(folder, pass).ok)
        assertTrue(b.sync(folder, pass).ok)
        assertTrue(a.sync(folder, pass).ok)
        assertEquals(a.data.value, b.data.value)
        // The files are envelopes: nothing readable without the passphrase.
        dir.listFiles()!!.forEach { f ->
            val text = f.readText()
            assertFalse(text.contains("private note"))
            assertTrue(ExportCrypto.isEnvelope(ExportFormat.parse(text)))
        }

        // A device with another passphrase: told so, keeps its own data, brings in nothing, still writes its file.
        val c = device()
        c.setMark("v:ruth/1/16", verse("Ruth 1:16"), bookmarked = true)
        val wrong = c.sync(folder, "another passphrase")
        assertTrue(wrong.ok)
        assertEquals(setOf(SyncEngine.Problem.WRONG_PASSPHRASE), wrong.problems)
        assertNull(c.data.value.marks["v:matthew/6/33"])
        assertNotNull(c.data.value.marks["v:ruth/1/16"])
        // ... and A, with the right one, now meets C's file it can't open.
        assertEquals(setOf(SyncEngine.Problem.WRONG_PASSPHRASE), a.sync(folder, pass).problems)

        // A device with no passphrase at all is asked for it.
        val d = device()
        assertEquals(setOf(SyncEngine.Problem.NEED_PASSPHRASE), d.sync(folder).problems)

        // C fixes its passphrase: everything converges.
        File(dir, SyncEngine.fileName(d.deviceId)).delete()
        assertTrue(c.sync(folder, pass).problems.isEmpty())
        assertTrue(a.sync(folder, pass).problems.isEmpty())
        assertTrue(b.sync(folder, pass).problems.isEmpty())
        assertTrue(c.sync(folder, pass).problems.isEmpty())
        assertEquals(a.data.value, c.data.value)
        assertEquals(a.data.value, b.data.value)
    }

    @Test
    fun oldTombstonesGoOnlyWhenEveryDeviceHasSeenTheDelete() = runBlocking {
        val dir = tmp.newFolder()
        val folder = FileSyncFolder(dir)
        val a = device()
        val b = device()
        a.setMark("v:genesis/1/1", verse("Genesis 1:1"), note = "soon gone")
        assertTrue(a.sync(folder).ok)
        assertTrue(b.sync(folder).ok)       // B has the live mark in its file
        now += 1_000
        a.deleteMark("v:genesis/1/1")
        a.purgeMark("v:genesis/1/1")
        assertTrue(a.sync(folder).ok)
        now += 91L * 86_400_000L

        // B's file still holds the live mark: A must keep the tombstone, or the mark would come back.
        assertTrue(a.sync(folder).ok)
        assertTrue(a.data.value.marks.getValue("v:genesis/1/1").isDeleted)

        // B syncs and learns of the delete; now every file has the tombstone, so it can go.
        assertTrue(b.sync(folder).ok)
        assertTrue(b.data.value.marks.getValue("v:genesis/1/1").isDeleted)
        assertTrue(a.sync(folder).ok)
        assertNull(a.data.value.marks["v:genesis/1/1"])
        assertTrue(b.sync(folder).ok)
        assertNull(b.data.value.marks["v:genesis/1/1"])
        assertTrue(a.sync(folder).ok)
        assertNull(a.data.value.marks["v:genesis/1/1"])
        // Gone from both files too.
        dir.listFiles()!!.forEach { assertFalse(it.readText().contains("v:genesis/1/1")) }
    }

    @Test
    fun storeKeepsOldTombstonesWhileSyncing() = runBlocking {
        val a = device("keep.db", keepTombstones = true)
        a.setMark("v:genesis/1/1", verse("Genesis 1:1"), bookmarked = true)
        a.deleteMark("v:genesis/1/1")
        a.close()
        now += 100L * 86_400_000L
        val again = device("keep.db", keepTombstones = true)
        val m = again.data.value.marks.getValue("v:genesis/1/1")
        assertTrue(m.isDeleted)
        assertFalse(m.hasContent)          // content still goes after 30 days, as without sync
        again.close()
        assertNull(device("keep.db", keepTombstones = false).data.value.marks["v:genesis/1/1"])
    }

    @Test
    fun managerSyncsAndStops() = runBlocking {
        val dir = tmp.newFolder()
        val a = device()
        a.setMark("v:genesis/1/1", verse("Genesis 1:1"), bookmarked = true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val m = SyncManager(context, { a }, scope, { now }) { FileSyncFolder(dir) }
            assertFalse(m.status.value.on)
            m.choose(Uri.fromFile(dir))
            m.runSync()
            val st = m.status.value
            assertTrue(st.on)
            assertEquals(now, st.lastSuccess)
            assertTrue(st.problems.isEmpty())
            assertTrue(File(dir, SyncEngine.fileName(a.deviceId)).isFile)
            assertTrue(SyncManager.isOn(context))

            m.stop()
            assertFalse(m.status.value.on)
            assertFalse(SyncManager.isOn(context))
            assertTrue("files stay where they are", File(dir, SyncEngine.fileName(a.deviceId)).isFile)
            assertNull(m.runSync())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun emptyDataRoundTripsThroughTheFolder() = runBlocking {
        val folder = FileSyncFolder(tmp.newFolder())
        val a = device()
        assertTrue(a.sync(folder).ok)
        assertEquals(ReaderData(), device().also { it.sync(folder) }.data.value)
    }

    /** An output stream that fails after [limit] bytes, like a connection dropping mid-upload. */
    private class FailAfter(out: OutputStream, private val limit: Int) : FilterOutputStream(out) {
        private var n = 0
        override fun write(b: Int) {
            if (n++ >= limit) throw IOException("connection lost")
            out.write(b)
        }
        override fun write(b: ByteArray, off: Int, len: Int) {
            for (i in off until off + len) write(b[i].toInt())
        }
    }
}
