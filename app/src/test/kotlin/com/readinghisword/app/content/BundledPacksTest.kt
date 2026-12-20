package com.readinghisword.app.content

import com.readinghisword.core.content.PackFile
import com.readinghisword.core.content.packVersion
import com.readinghisword.core.content.sha256Hex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The packs bundled in the APK (tools/fetch-content.mjs) are the feed's packs: same ids, bases, paths and versions
 * (computed as the server does), so the app diffs them against the live feed by hash.
 */
class BundledPacksTest {
    private val root = File("src/main/assets/content")

    @Test fun bundledPacksAreFeedPacks() {
        assumeTrue("bundled content not fetched (run tools/fetch-content.mjs)", File(root, "bundled.json").isFile)
        val index = Json.parseToJsonElement(File(root, "bundled.json").readText()).jsonObject
        val ids = index.getValue("packs").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals(listOf("lessons-index", "outlines-en", "ui", "figures", "plans", "study-core", "bible-kjv", "bible-bsb"), ids)
        for (entry in index.getValue("packs").jsonArray.map { it.jsonObject }) {
            val id = entry.getValue("id").jsonPrimitive.content
            val list = Json.parseToJsonElement(File(root, "$id/pack.json").readText()).jsonObject
            val base = list.getValue("base").jsonPrimitive.content
            val files = list.getValue("files").jsonArray.map {
                val f = it.jsonObject
                PackFile(f.getValue("p").jsonPrimitive.content, f.getValue("b").jsonPrimitive.long, f.getValue("h").jsonPrimitive.content)
            }
            assertEquals(id, list.getValue("id").jsonPrimitive.content)
            assertEquals(entry.getValue("base").jsonPrimitive.content, base)
            val version = list.getValue("version").jsonPrimitive.content
            assertEquals(entry.getValue("version").jsonPrimitive.content, version)
            assertEquals(id, packVersion(files, base), version)
            for (f in files) assertEquals("$id/${f.p}", f.h, sha256Hex(File(root, "$id/${f.p}")))
        }
        assertEquals("/app/v1/lessons/en/", Json.parseToJsonElement(File(root, "outlines-en/pack.json").readText()).jsonObject.getValue("base").jsonPrimitive.content)
    }
}
