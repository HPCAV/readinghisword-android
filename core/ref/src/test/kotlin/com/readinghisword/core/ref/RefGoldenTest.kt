package com.readinghisword.core.ref

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Golden test: the website's ref.js answers (tools/make-ref-golden.mjs) for every input, in every
 * interface language, must be reproduced exactly by the Kotlin port.
 */
class RefGoldenTest {
    private val data = RefData.fromResource()
    private val parser = RefParser(data)

    @Test
    fun matchesRefJsExactly() {
        val text = javaClass.getResourceAsStream("/ref-golden.json")!!.use { it.readBytes().decodeToString() }
        val cases = Json.parseToJsonElement(text).jsonArray
        val failures = mutableListOf<String>()
        val booksByLang = HashMap<String, List<Book>>()
        for (c in cases) {
            val o = c.jsonObject
            val lang = o.getValue("lang").jsonPrimitive.content
            val input = o.getValue("in").jsonPrimitive.content
            val books = booksByLang.getOrPut(lang) { data.booksFor(lang) }
            parser.setLang(lang)
            parser.setPsalm(data.psalmFor(lang))
            val got = parser.parse(input, books)
            val diff = compare(o.getValue("out").jsonObject, got)
            if (diff != null) failures += "[$lang] \"$input\": $diff"
            o["sug"]?.let { sug ->
                val want = sug.jsonArray.map { it.jsonPrimitive.content }
                val have = parser.suggest(input, books, 8).map { it.id }
                if (want != have) failures += "[$lang] suggest \"$input\": want $want, got $have"
            }
        }
        if (failures.isNotEmpty()) {
            fail("${failures.size} of ${cases.size} golden cases differ:\n" + failures.take(60).joinToString("\n"))
        }
    }

    private fun compare(want: JsonObject, got: ParseResult): String? {
        val have: Map<String, Any?> = mapOf(
            "ok" to got.ok, "id" to got.id, "slug" to got.slug, "name" to got.name, "mode" to got.mode,
            "c1" to got.c1, "v1" to got.v1, "c2" to got.c2, "v2" to got.v2, "label" to got.label, "hash" to got.hash,
            "msg" to got.msg, "options" to got.options, "suggest" to got.suggest,
        )
        val diffs = mutableListOf<String>()
        for ((k, v) in have) {
            val w = want[k]?.let(::plain)
            if (w != v) diffs += "$k want=$w got=$v"
        }
        val extra = want.keys - have.keys
        if (extra.isNotEmpty()) diffs += "unported keys $extra"
        return if (diffs.isEmpty()) null else diffs.joinToString("; ")
    }

    private fun plain(e: JsonElement): Any? = when (e) {
        is JsonNull -> null
        is JsonPrimitive -> if (e.isString) e.content else e.booleanOrNull ?: e.longOrNull ?: e.content
        is JsonArray -> e.map { plain(it) }
        is JsonObject -> e.toString()
    }

    @Test
    fun documentedExamples() {
        val en = data.booksFor("en")
        parser.setLang("en"); parser.setPsalm("Psalm")
        assertEquals("1 John 3:16–18", parser.parse("1 Jn 3:16-18", en).label)
        val bad = parser.parse("John 22", en)
        assertEquals("John has 21 chapters.", bad.msg)
        assertEquals("John 21", bad.suggest)
        assertEquals("#/genesis/41/37-999", parser.parse("Gen 41:37-", en).hash)
    }
}
