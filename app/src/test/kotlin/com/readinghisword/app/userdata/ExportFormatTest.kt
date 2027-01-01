package com.readinghisword.app.userdata

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFormatTest {
    private fun fixture(name: String) = javaClass.getResource("/userdata/$name")!!.readText()

    @Test
    fun websiteFormat1Imports() {
        val d = ExportFormat.decode(ExportFormat.parse(fixture("website-format1.json")))
        assertEquals(1, d.format)
        assertTrue(d.legacyPlan)
        val marks = d.data.marks
        assertEquals(setOf("v:genesis/1/3", "l:1AbCdEfGhIjKlMnOpQrStUvWxYz012345", "o:1AbCdEfGhIjKlMnOpQrStUvWxYz012345:2", "v:john/3/16"), marks.keys)

        val g = marks.getValue("v:genesis/1/3")
        assertEquals(1797000000000, g.updatedAt)
        assertEquals("yellow", g.site["hl"]!!.jsonPrimitive.content)
        assertEquals("KJV", g.site["textId"]!!.jsonPrimitive.content)
        assertNull("ts is the record's time, not a site field", g.site["ts"])
        assertFalse(g.isDeleted)

        // The website importer's rules: unknown colors become yellow, only in-app links, only known fields.
        val o = marks.getValue("o:1AbCdEfGhIjKlMnOpQrStUvWxYz012345:2")
        assertEquals("yellow", o.site["hl"]!!.jsonPrimitive.content)
        assertEquals(2, o.site["sec"]!!.jsonPrimitive.content.toInt())
        val j = marks.getValue("v:john/3/16")
        assertNull(j.site["href"])
        assertNull(j.site["evil"])

        // Read marks: bare lesson ids become l: keys; dates are cut to the day.
        assertEquals("2026-12-14", d.data.read.getValue("l:1AbCdEfGhIjKlMnOpQrStUvWxYz012345").readOn)
        assertEquals("2026-12-15", d.data.read.getValue("l:2ZyXwVuTsRqPoNmLkJiHgFeDcBa987654").readOn)

        val plan = d.data.currentPlan!!
        assertEquals("genesis", plan.series)
        assertEquals("daily", plan.pace)
        assertEquals("2026-12-14", plan.startedOn)
        assertEquals("1AbCdEfGhIjKlMnOpQrStUvWxYz012345", plan.startLessonId)
        assertEquals("series", plan.type)

        // The same file gives the same ids everywhere (so two devices importing it agree).
        val again = ExportFormat.decode(ExportFormat.parse(fixture("website-format1.json")))
        assertEquals(d.data, again.data)
    }

    @Test
    fun notAnExportIsRefused() {
        listOf("", "[]", "{\"app\":\"other\",\"marks\":{}}", "{\"app\":\"readinghisword\"}", "not json").forEach { t ->
            val r = runCatching { ExportFormat.decode(ExportFormat.parse(t)) }
            assertTrue("refused: $t", r.exceptionOrNull() is ExportFormat.NotAnExport)
        }
    }

    @Test
    fun oldMigrateDumpImports() {
        val marks = buildJsonObject { put("v:ruth/1/16", buildJsonObject { put("t", "verse"); put("label", "Ruth 1:16"); put("note", "Your people"); put("ts", 5L) }) }
        val dump = buildJsonObject {
            put("rhw.app.marks", marks.toString())
            put("rhw.app.read", "{\"abc\":\"2025-01-02\"}")
            put("rhw.app.saved", "{}")
        }
        val d = ExportFormat.decode(dump)
        assertEquals(0, d.format)
        assertEquals("Your people", d.data.marks.getValue("v:ruth/1/16").site["note"]!!.jsonPrimitive.content)
        assertEquals("2025-01-02", d.data.read.getValue("l:abc").readOn)
    }

    @Test
    fun format2IsASupersetTheWebsiteCanRead() {
        val data = TestData.sample()
        val o = ExportFormat.encode(data, "dev-a", "2026-12-20T15:04:05Z")
        assertEquals("readinghisword", o["app"]!!.jsonPrimitive.content)
        assertEquals(2, o["format"]!!.jsonPrimitive.content.toInt())
        val marks = o["marks"]!!.jsonObject
        // The website's importer requires `marks` to be an object and reads only its known fields; tombstones are kept apart.
        assertFalse(marks.containsKey("v:exodus/3/14"))
        assertTrue(o["deleted"]!!.jsonObject.containsKey("v:exodus/3/14"))
        val g = marks["v:genesis/1/1"]!!.jsonObject
        assertEquals(data.marks.getValue("v:genesis/1/1").updatedAt, g["ts"]!!.jsonPrimitive.content.toLong())
        assertEquals("green", g["hl"]!!.jsonPrimitive.content)
        // The website keys `read` by bare lesson id; chapters keep their prefix; un-read lessons are left out.
        val read = o["read"]!!.jsonObject
        assertEquals("2026-12-01", read["lesson1"]!!.jsonPrimitive.content)
        assertEquals("2026-12-02", read["ch:genesis/1"]!!.jsonPrimitive.content)
        assertFalse(read.containsKey("lesson2"))
        assertEquals("genesis", o["plan"]!!.jsonObject["series"]!!.jsonPrimitive.content)
        assertTrue(o["plans"] is JsonArray)
        assertFalse("device settings are not exported", o["settings"]!!.jsonObject.keys.any { it.startsWith("device.") })

        // What the website does with it (pwa.js importData): every mark it keeps is a live one, with its fields.
        marks.forEach { (_, v) -> assertTrue(v is JsonObject && (v["ts"] as JsonPrimitive).content.toLong() > 0) }
    }

    @Test
    fun format2RoundTripsExactly() {
        val data = TestData.sample()
        val text = ExportFormat.toText(ExportFormat.encode(data, "dev-a", "2026-12-20T15:04:05Z"))
        val back = ExportFormat.decode(ExportFormat.parse(text))
        assertEquals(2, back.format)
        assertFalse(back.legacyPlan)
        assertEquals(data, back.data)
    }

    @Test
    fun markdownGroupsByBookAndLesson() {
        val md = MarkdownExport.render(
            TestData.sample(), "2026-12-20",
            bookOrder = { listOf("genesis", "exodus", "john").indexOf(it).takeIf { i -> i >= 0 } },
            bookName = { it.replaceFirstChar(Char::uppercase) },
            zone = java.time.ZoneOffset.UTC,
        )
        assertTrue(md, md.startsWith("# Reading His Word"))
        val gen = md.indexOf("### Genesis")
        val john = md.indexOf("### John")
        assertTrue(md, gen in 0 until john)
        assertTrue(md, md.contains("> In the beginning God created the heaven and the earth. (KJV)"))
        assertTrue(md, md.contains("Highlight: green"))
        assertTrue(md, md.contains("## Lessons"))
        assertTrue(md, md.contains("### Genesis 1 — Creation"))
        assertTrue(md, md.contains("#### Section 3"))
        assertFalse("deleted marks are left out", md.contains("I AM"))
    }

    @Test
    fun sharingHoldsOnlyThePickedMarksAndLabelsNotes() {
        val md = MarkdownExport.renderForSharing(
            TestData.sample(), setOf("v:genesis/1/1", "o:lesson1:2", "v:exodus/3/14"),
            bookName = { it.replaceFirstChar(Char::uppercase) }, zone = java.time.ZoneOffset.UTC,
        )
        assertTrue(md, md.contains("#### Genesis 1:1\n\n> In the beginning God created the heaven and the earth. (KJV)"))
        assertTrue(md, md.contains("**My note:** Creator"))
        assertTrue(md, md.contains("> God speaks"))
        assertTrue(md, md.contains("**My note:** Word"))
        assertFalse("not picked", md.contains("John 3:16"))
        assertFalse("deleted marks are left out even if picked", md.contains("I AM"))
    }
}
