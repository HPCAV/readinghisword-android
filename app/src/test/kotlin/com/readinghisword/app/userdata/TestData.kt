package com.readinghisword.app.userdata

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Reader data with every kind of record, live and deleted. */
object TestData {
    fun site(vararg pairs: Pair<String, Any>): JsonObject = buildJsonObject {
        pairs.forEach { (k, v) ->
            when (v) {
                is Boolean -> put(k, v)
                is Number -> put(k, v)
                else -> put(k, v.toString())
            }
        }
    }

    fun sample(): ReaderData {
        val dev = "dev-a"
        val marks = listOf(
            MarkRec("v:genesis/1/1", "11111111-1111-4111-8111-111111111111",
                site("t" to "verse", "ref" to "genesis/1/1", "label" to "Genesis 1:1", "href" to "#/genesis/1/1",
                    "text" to "In the beginning God created the heaven and the earth.", "textId" to "KJV", "hl" to "green", "note" to "Creator", "bm" to true),
                listOf("creation", "teaching"), 1_000, 2_000, null, dev),
            MarkRec("v:john/3/16", "22222222-2222-4222-8222-222222222222",
                site("t" to "verse", "label" to "John 3:16", "bm" to true), emptyList(), 1_500, 1_500, null, "dev-b"),
            MarkRec("v:exodus/3/14", "33333333-3333-4333-8333-333333333333",
                site("t" to "verse", "label" to "Exodus 3:14", "note" to "I AM"), emptyList(), 1_000, 3_000, 3_000, dev),
            MarkRec("l:lesson1", "44444444-4444-4444-8444-444444444444",
                site("t" to "lesson", "lesson" to "lesson1", "label" to "Genesis 1 — Creation", "href" to "#/app/lesson/lesson1", "bm" to true), emptyList(), 900, 900, null, dev),
            MarkRec("o:lesson1:2", "55555555-5555-4555-8555-555555555555",
                site("t" to "outline", "lesson" to "lesson1", "sec" to 2, "snip" to "God speaks", "label" to "Genesis 1 — Creation", "note" to "Word", "hl" to "blue"), emptyList(), 950, 960, null, dev),
            MarkRec("v:ruth/1/1", "66666666-6666-4666-8666-666666666666", JsonObject(emptyMap()), emptyList(), 100, 5_000, 4_000, dev),
        ).associateBy { it.key }
        val read = listOf(
            ReadRec("l:lesson1", "r1", "2026-12-01", 10, 10, null, dev),
            ReadRec("ch:genesis/1", "r2", "2026-12-02", 20, 20, null, dev),
            ReadRec("l:lesson2", "r3", "2026-12-03", 30, 40, 40, dev),
        ).associateBy { it.key }
        val plans = listOf(
            PlanRec("p1", site("series" to "genesis", "start" to "lesson1", "cadence" to "daily", "startDate" to "2026-12-01", "created" to 5), true, 5, 50, null, dev),
            PlanRec("p0", site("series" to "ruth", "cadence" to "weekly"), false, 1, 4, 4, dev),
        ).associateBy { it.id }
        val history = listOf(
            HistoryRec("lesson/lesson1", "h1", "Genesis 1", 70, 60, 70, null, dev),
            HistoryRec("read/GEN/1", "h2", "", 80, 80, 80, null, dev),
        ).associateBy { it.target }
        val collections = listOf(
            CollectionRec("c1", "Sunday class", listOf("v:genesis/1/1", "l:lesson1"), 90, 95, null, dev),
        ).associateBy { it.id }
        val settings = listOf(
            SettingRec("reading.size", "s1", JsonPrimitive(120), 1, 2, null, dev),
        ).associateBy { it.key }
        return ReaderData(marks, read, plans, history, collections, settings)
    }
}
