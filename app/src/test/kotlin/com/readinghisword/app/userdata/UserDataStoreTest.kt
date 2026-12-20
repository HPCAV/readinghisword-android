package com.readinghisword.app.userdata

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class UserDataStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var now = 1_797_000_000_000L
    private val opened = mutableListOf<UserDataStore>()

    private fun store(name: String = "test.db") = UserDataStore(context, clock = { now }, dbName = name).also { opened += it }

    @After
    fun close() = opened.forEach { it.close() }

    private suspend fun UserDataStore.fill() {
        setMark("v:genesis/1/1", mapOf("t" to "verse", "label" to "Genesis 1:1", "href" to "#/genesis/1/1", "text" to "In the beginning", "textId" to "KJV"), highlight = "green", note = "Creator", tags = listOf("creation"))
        now += 1000
        setMark("l:lesson1", mapOf("t" to "lesson", "lesson" to "lesson1", "label" to "Genesis 1"), bookmarked = true)
        now += 1000
        setMark("v:exodus/3/14", mapOf("t" to "verse", "label" to "Exodus 3:14"), note = "I AM")
        now += 1000
        deleteMark("v:exodus/3/14")
        now += 1000
        setRead("lesson1", true)
        setChapterRead("genesis", 1, true)
        setRead("lesson2", true)
        now += 1000
        setRead("lesson2", false)
        setPlan(buildJsonObject { put("series", "genesis"); put("start", "lesson1"); put("cadence", "daily"); put("startDate", "2026-12-14"); put("created", now) })
        setLastLesson("lesson1", "Genesis 1")
        now += 1000
        setLastBible("GEN", 2)
        setSetting("reading.size", JsonPrimitive(120))
    }

    @Test
    fun viewFollowsTheDatabase() = runBlocking {
        val s = store()
        s.fill()
        val u = s.state.value
        assertEquals(setOf("v:genesis/1/1", "l:lesson1"), u.marks.keys)
        assertEquals("green", u.marks.getValue("v:genesis/1/1").highlight)
        assertEquals(listOf("creation"), u.marks.getValue("v:genesis/1/1").tags)
        assertEquals(setOf("lesson1"), u.read.keys)
        assertEquals(setOf("genesis/1"), u.chaptersRead.keys)
        assertEquals("genesis", u.plan.jsonObject["series"]!!.jsonPrimitive.content)
        assertEquals("lesson1", u.lastLesson)
        assertEquals("GEN 2", u.lastBible)
        assertEquals(listOf("v:exodus/3/14"), u.deleted.map { it.key })

        // A second store on the same database sees the same.
        val again = store()
        assertEquals(s.data.value, again.data.value)
        assertEquals(u, again.state.value)
        assertEquals(s.deviceId, again.deviceId)
    }

    @Test
    fun softDeleteRestoreAndPurge() = runBlocking {
        val s = store()
        s.setMark("v:john/3/16", mapOf("t" to "verse", "label" to "John 3:16"), bookmarked = true, note = "For God so loved")
        now += 10
        s.deleteMark("v:john/3/16")
        assertNull(s.state.value.marks["v:john/3/16"])
        assertEquals("For God so loved", s.state.value.deleted.single().note)
        assertTrue(s.data.value.marks.getValue("v:john/3/16").isDeleted)

        now += 10
        s.restoreMark("v:john/3/16")
        assertEquals("For God so loved", s.state.value.marks.getValue("v:john/3/16").note)
        assertTrue(s.state.value.deleted.isEmpty())

        // Clearing the last flag deletes the mark (softly, so it can come back).
        now += 10
        s.setMark("v:john/3/16", emptyMap(), bookmarked = false, note = "")
        assertNull(s.state.value.marks["v:john/3/16"])
        assertEquals("For God so loved", s.state.value.deleted.single().note)

        now += 10
        s.purgeMark("v:john/3/16")
        assertTrue(s.state.value.deleted.isEmpty())
        val t = s.data.value.marks.getValue("v:john/3/16")
        assertTrue("a bare tombstone stays for sync", t.isDeleted && !t.hasContent)

        // After 30 days a deleted mark leaves Recently deleted; after 90 the tombstone goes.
        s.setMark("v:ruth/1/16", mapOf("t" to "verse"), note = "Your people")
        s.deleteMark("v:ruth/1/16")
        now += 31L * 86_400_000
        assertTrue(store().state.value.deleted.isEmpty())
        now += 60L * 86_400_000
        assertNull(store().data.value.marks["v:ruth/1/16"])
    }

    /** Export → wipe → import gives back exactly the same database, on the same device and on a new one. */
    @Test
    fun roundTripReproducesTheDatabaseExactly() = runBlocking {
        val s = store()
        s.fill()
        // A collection (no UI yet) arrives the way it would from another device.
        s.importFile(buildJsonObject {
            put("app", "readinghisword"); put("format", 2); put("marks", JsonObject(emptyMap()))
            put("collections", kotlinx.serialization.json.buildJsonArray {
                add(buildJsonObject {
                    put("id", "c1"); put("name", "Sunday class"); put("items", kotlinx.serialization.json.buildJsonArray { add(JsonPrimitive("l:lesson1")) })
                    put("created", 5); put("ts", 6); put("dev", "other")
                })
            })
        }.toString())
        val before = s.data.value
        assertEquals(1, before.collections.size)
        val file = s.exportJson()

        s.eraseEverything()
        assertEquals(ReaderData(), s.data.value)
        assertTrue(s.state.value.marks.isEmpty())
        s.importFile(file)
        assertEquals(before, s.data.value)
        assertEquals(before, store().data.value)   // what is on disk

        val fresh = store("other-device.db")
        fresh.importFile(file)
        assertEquals(before, fresh.data.value)
    }

    @Test
    fun encryptedExportImports() = runBlocking {
        val s = store()
        s.fill()
        val before = s.data.value
        val text = s.exportText("a long passphrase")
        assertTrue(s.isEncrypted(text))
        assertFalse(text.contains("Creator"))

        val other = store("other.db")
        try {
            other.importFile(text)
            fail("needs a passphrase")
        } catch (_: UserDataStore.PassphraseNeeded) {
        }
        try {
            other.importFile(text, "a wrong passphrase")
            fail("wrong passphrase")
        } catch (_: ExportCrypto.WrongPassphrase) {
        }
        assertEquals("nothing changes on failure", ReaderData(), other.data.value)
        assertFalse(other.canUndoImport.value)
        other.importFile(text, "a long passphrase")
        assertEquals(before, other.data.value)
    }

    @Test
    fun websiteImportSummaryAndUndo() = runBlocking {
        val s = store()
        // The reader already has a newer note on Genesis 1:3 and a plan of their own.
        now = 1_797_000_050_000L
        s.setMark("v:genesis/1/3", mapOf("t" to "verse", "label" to "Genesis 1:3"), note = "My newer note")
        s.setPlan(buildJsonObject { put("series", "ruth") })
        val before = s.data.value

        val fixture = javaClass.getResource("/userdata/website-format1.json")!!.readText()
        val summary = s.importFile(fixture)
        assertEquals(UserDataMerge.Summary(added = 5, updated = 0, deleted = 0, conflicts = 1), summary)
        val u = s.state.value
        assertEquals("My newer note", u.marks.getValue("v:genesis/1/3").note)
        assertEquals("For God so loved", u.marks.getValue("v:john/3/16").note)
        assertEquals("2026-12-14", u.read["1AbCdEfGhIjKlMnOpQrStUvWxYz012345"])
        assertEquals("the website keeps an existing plan", "ruth", u.plan.jsonObject["series"]!!.jsonPrimitive.content)
        assertTrue(s.canUndoImport.value)

        // Importing the same file again changes nothing.
        assertEquals(UserDataMerge.Summary(conflicts = 1), s.importFile(fixture))

        assertTrue(s.undoImport())
        assertFalse(s.canUndoImport.value)
        assertFalse("one Undo per import", s.undoImport())
        // Undo went back to before the last import, which had changed nothing: the first import's marks stay.
        assertNotNull(s.state.value.marks["v:john/3/16"])

        // From the reader's own data, an import and its Undo leave exactly what was there.
        s.eraseEverything()
        s.importFile(ExportFormat.toText(ExportFormat.encode(before, "x", "2026-12-20T00:00:00Z")))
        s.importFile(fixture)
        assertTrue(s.undoImport())
        assertEquals(before, s.data.value)
        assertEquals(before, store().data.value)
    }

    @Test
    fun websiteImportTakesThePlanWhenThereIsNone() = runBlocking {
        val s = store()
        assertEquals(JsonNull, s.state.value.plan)
        s.importFile(javaClass.getResource("/userdata/website-format1.json")!!.readText())
        assertEquals("genesis", s.state.value.plan.jsonObject["series"]!!.jsonPrimitive.content)
        s.setPlan(JsonNull)
        assertEquals(JsonNull, s.state.value.plan)
    }

    @Test
    fun notAnExportChangesNothing() = runBlocking {
        val s = store()
        s.fill()
        val before = s.data.value
        listOf("hello", "{}", "{\"app\":\"readinghisword\"}").forEach { t ->
            try {
                s.importFile(t)
                fail("refused: $t")
            } catch (_: ExportFormat.NotAnExport) {
            }
        }
        assertEquals(before, s.data.value)
    }

    @Test
    fun historyIsCapped() = runBlocking {
        val s = store()
        repeat(UserDataStore.HISTORY_CAP + 20) { i ->
            now += 1
            s.opened("lesson/l$i")
        }
        assertEquals(UserDataStore.HISTORY_CAP, s.data.value.history.size)
        assertEquals("l${UserDataStore.HISTORY_CAP + 19}", s.state.value.lastLesson)
        assertNull(s.data.value.history["lesson/l0"])
        s.clearHistory()
        assertNull(s.state.value.lastLesson)
    }

    /** The Phase 1–3 file moves into the database once, and stays as a backup. */
    @Test
    fun migratesTheOldJsonFile() = runBlocking {
        val dir = File(context.filesDir, "userdata").apply { mkdirs() }
        val old = File(dir, "userdata.json")
        old.writeText(
            """{"app":"readinghisword","format":1,"exported":"2026-12-01T00:00:00Z","license":"x",
               "marks":{"v:john/3/16":{"t":"verse","label":"John 3:16","bm":true,"note":"For God so loved","ts":1796000000000},
                        "l:abc":{"t":"lesson","lesson":"abc","label":"Ruth 1","bm":true,"ts":1796000000001}},
               "read":{"abc":"2026-11-30"},
               "plan":{"series":"ruth","start":"abc","cadence":"weekly","startDate":"2026-11-29","created":1796000000002},
               "lastLesson":"abc","lastBible":"JHN 3"}""",
        )
        val s = store()
        assertFalse(old.exists())
        assertTrue(File(dir, UserDataStore.LEGACY_BACKUP).isFile)
        val u = s.state.value
        assertEquals(setOf("v:john/3/16", "l:abc"), u.marks.keys)
        assertEquals("For God so loved", u.marks.getValue("v:john/3/16").note)
        assertEquals(1796000000000, u.marks.getValue("v:john/3/16").ts)
        assertEquals(mapOf("abc" to "2026-11-30"), u.read)
        assertEquals("ruth", u.plan.jsonObject["series"]!!.jsonPrimitive.content)
        assertEquals("abc", u.lastLesson)
        assertEquals("JHN 3", u.lastBible)
        assertTrue("this device made them", s.data.value.marks.values.all { it.deviceId == s.deviceId })

        // Once only: a second start finds the same data and no file to move.
        val again = store()
        assertEquals(s.data.value, again.data.value)

        // If the app died after writing the database but before renaming the file, moving it again changes nothing.
        File(dir, UserDataStore.LEGACY_BACKUP).copyTo(old)
        assertEquals(s.data.value, store().data.value)
    }

    @Test
    fun unreadableOldFileIsSetAside() {
        val dir = File(context.filesDir, "userdata").apply { mkdirs() }
        File(dir, "userdata.json").writeText("{not json")
        val s = store()
        assertEquals(ReaderData(), s.data.value)
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("userdata.unreadable-") })
    }
}
