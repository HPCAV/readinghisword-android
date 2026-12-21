package com.readinghisword.core.ref

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Golden test: the website's phon.js answers (tools/make-phon-golden.mjs) for every transliteration in a sample of real
 * study data, in every interface language, must be reproduced exactly by the Kotlin port.
 */
class PhonGoldenTest {
    @Test
    fun matchesPhonJsExactly() {
        val text = javaClass.getResourceAsStream("/phon-golden.json")!!.use { it.readBytes().decodeToString() }
        val root = Json.parseToJsonElement(text).jsonObject
        val langs = root.getValue("langs").jsonArray.map { it.jsonPrimitive.content }
        val rtl = root.getValue("rtl").jsonArray.map { it.jsonPrimitive.content }.toSet()
        val cases = root.getValue("cases").jsonArray.map { c -> c.jsonArray.let { it[0].jsonPrimitive.content to (it[1].jsonPrimitive.int == 1) } }
        val out = root.getValue("out").jsonObject
        val failures = mutableListOf<String>()
        var total = 0
        for (lang in langs) {
            if (Phon.rtl(lang) != (lang in rtl)) failures += "rtl($lang) want ${lang in rtl}"
            val want = out.getValue(lang).jsonArray
            assertEquals(cases.size, want.size, lang)
            cases.forEachIndexed { i, (tr, heb) ->
                total++
                val w = want[i].jsonPrimitive.content
                val got = Phon.conv(tr, heb, lang)
                if (got != w) failures += "[$lang] \"$tr\" heb=$heb: want \"$w\", got \"$got\""
            }
        }
        assertTrue(total > 50_000, "too few golden cases: $total")
        if (failures.isNotEmpty()) fail("${failures.size} of $total golden cases differ:\n" + failures.take(60).joinToString("\n"))
    }

    @Test
    fun documentedBehaviour() {
        assertEquals("bereShit", Phon.conv("bereShit", true, "en"))
        assertEquals("bereShit", Phon.conv("bereShit", true, "bn"))
        assertEquals("bereshít", Phon.conv("bereShit", true, "es"))
        assertEquals("", Phon.conv("", true, "ru"))
        assertEquals("bereShit", Phon.convSafe("bereShit", "H7225", "en"))
        assertTrue(Phon.rtl("ar") && Phon.rtl("ug") && !Phon.rtl("en"))
    }
}
