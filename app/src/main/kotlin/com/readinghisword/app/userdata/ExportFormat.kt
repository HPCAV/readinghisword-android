package com.readinghisword.app.userdata

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

/**
 * The export file (docs/export-format.md). Format 2 is a superset of the website's format 1: the fields the
 * website reads (`marks`, `read`, `plan`) keep their format-1 shape, so the website imports an app export
 * as it is, and everything else is in fields the website ignores. Pure: no Android, no clock.
 */
object ExportFormat {
    const val APP = "readinghisword"
    const val FORMAT = 2
    const val LICENSE = "Your own notes. The app is public domain (CC0)."

    /** The website's mark fields (study/pwa.js importData); anything else in a file's mark is dropped. */
    val SITE_FIELDS = listOf("t", "lesson", "sec", "snip", "label", "href", "hl", "note", "bm", "ref", "text", "textId")
    val COLORS = listOf("yellow", "green", "blue", "rose")

    class NotAnExport(msg: String) : IllegalArgumentException(msg)

    /** What a file held: the data, its format (0 for the old migrate.html dump), and whether the plan came the format-1 way. */
    data class Decoded(val data: ReaderData, val format: Int, val legacyPlan: Boolean)

    private val json = Json { ignoreUnknownKeys = true }
    private val pretty = Json { prettyPrint = true }

    fun toText(o: JsonObject): String = pretty.encodeToString(JsonObject.serializer(), o)

    // ---------- writing ----------

    fun encode(d: ReaderData, deviceId: String, exportedIso: String): JsonObject = buildJsonObject {
        put("app", APP)
        put("format", FORMAT)
        put("exported", exportedIso)
        put("device", deviceId)
        put("license", LICENSE)
        val sortedMarks = d.marks.values.sortedBy { it.key }
        put("marks", JsonObject(sortedMarks.filter { !it.isDeleted }.associate { it.key to markJson(it) }))
        put("deleted", JsonObject(sortedMarks.filter { it.isDeleted }.associate { it.key to markJson(it) }))
        val reads = d.read.values.sortedBy { it.key }
        put("read", JsonObject(reads.filter { !it.isDeleted }.associate { siteReadKey(it.key) to JsonPrimitive(it.readOn) }))
        put("readInfo", JsonObject(reads.associate { r ->
            r.key to buildJsonObject {
                put("on", r.readOn)
                meta(r)
            }
        }))
        put("plan", d.currentPlan?.plan ?: JsonNull)
        put("plans", buildJsonArray {
            d.plans.values.sortedBy { it.id }.forEach { p ->
                add(buildJsonObject {
                    put("type", p.type); put("series", p.series); put("startLessonId", p.startLessonId)
                    put("pace", p.pace); put("startedOn", p.startedOn); put("active", p.active)
                    put("plan", p.plan)
                    meta(p)
                })
            }
        })
        put("collections", buildJsonArray {
            d.collections.values.sortedBy { it.id }.forEach { c ->
                add(buildJsonObject {
                    put("name", c.name)
                    put("items", JsonArray(c.items.map { JsonPrimitive(it) }))
                    meta(c)
                })
            }
        })
        put("history", buildJsonArray {
            d.history.values.sortedByDescending { it.openedAt }.forEach { h ->
                add(buildJsonObject {
                    put("target", h.target); put("title", h.title); put("openedAt", h.openedAt)
                    meta(h)
                })
            }
        })
        put("settings", JsonObject(d.settings.toSortedMap().mapValues { (_, s) ->
            buildJsonObject {
                put("value", s.value)
                meta(s)
            }
        }))
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.meta(r: Versioned) {
        put("id", r.id)
        put("created", r.createdAt)
        put("ts", r.updatedAt)
        if (r.deletedAt != null) put("deleted", r.deletedAt)
        put("dev", r.deviceId)
    }

    private fun markJson(m: MarkRec) = buildJsonObject {
        m.site.forEach { (k, v) -> put(k, v) }
        put("ts", m.updatedAt)
        put("id", m.id)
        put("created", m.createdAt)
        if (m.deletedAt != null) put("deleted", m.deletedAt)
        put("dev", m.deviceId)
        put("tags", JsonArray(m.tags.map { JsonPrimitive(it) }))
    }

    /** The website keys its read map by bare lesson id; chapters keep their `ch:` prefix (the website never looks them up). */
    private fun siteReadKey(key: String) = if (key.startsWith("l:")) key.removePrefix("l:") else key

    /** Our read key for a key from a file's `read` map (bare lesson id, `l:<id>` or `ch:<book>/<c>`). */
    fun readKey(fileKey: String) = if (fileKey.startsWith("l:") || fileKey.startsWith("ch:")) fileKey else "l:$fileKey"

    // ---------- reading ----------

    fun parse(text: String): JsonObject =
        runCatching { json.parseToJsonElement(text.removePrefix("\uFEFF")) }.getOrNull() as? JsonObject ?: throw NotAnExport("not JSON")

    /** Reads a plain (not encrypted) export: format 1 from the website, format 2 from the app, or the old migrate.html dump. */
    fun decode(o: JsonObject): Decoded {
        if (o["app"] == null && o.keys.any { it.startsWith("rhw.") }) return decodeMigrateDump(o)
        if (str(o["app"]) != APP || o["marks"] !is JsonObject) throw NotAnExport("not a Reading His Word export")
        val format = (o["format"] as? JsonPrimitive)?.longOrNull?.toInt() ?: 1
        return if (format >= 2) decodeV2(o, format) else decodeV1(o)
    }

    private fun decodeV1(o: JsonObject): Decoded {
        val marks = (o["marks"] as JsonObject).mapNotNull { (k, v) ->
            val mo = v as? JsonObject ?: return@mapNotNull null
            val ts = num(mo["ts"]) ?: 0L
            k to MarkRec(k, nameId("mark", k), sanitize(mo), emptyList(), ts, ts, null, "")
        }.toMap()
        val read = (o["read"] as? JsonObject).orEmpty().mapNotNull { (k, v) ->
            val on = str(v).take(10)
            if (on.isEmpty()) return@mapNotNull null
            val key = readKey(k)
            val t = dayMillis(on)
            key to ReadRec(key, nameId("read", key), on, t, t, null, "")
        }.toMap()
        val plans = (o["plan"] as? JsonObject)?.takeIf { str(it["series"]).isNotEmpty() || str(it["type"]).isNotEmpty() }?.let { p ->
            val t = num(p["created"]) ?: 0L
            val id = nameId("plan", canonicalJson(p))
            mapOf(id to PlanRec(id, p, true, t, t, null, ""))
        }.orEmpty()
        return Decoded(ReaderData(marks = marks, read = read, plans = plans), 1, legacyPlan = true)
    }

    private fun decodeV2(o: JsonObject, format: Int): Decoded {
        fun markRec(k: String, mo: JsonObject, deleted: Boolean): MarkRec {
            val ts = num(mo["ts"]) ?: 0L
            return MarkRec(
                key = k,
                id = str(mo["id"]).ifEmpty { nameId("mark", k) },
                site = sanitize(mo),
                tags = strings(mo["tags"]),
                createdAt = num(mo["created"]) ?: ts,
                updatedAt = ts,
                deletedAt = if (deleted) num(mo["deleted"]) ?: ts else null,
                deviceId = str(mo["dev"]),
            )
        }
        val marks = LinkedHashMap<String, MarkRec>()
        (o["deleted"] as? JsonObject).orEmpty().forEach { (k, v) -> (v as? JsonObject)?.let { marks[k] = markRec(k, it, true) } }
        (o["marks"] as JsonObject).forEach { (k, v) ->
            val m = markRec(k, v as? JsonObject ?: return@forEach, false)
            marks[k] = marks[k]?.let { UserDataMerge.winner(it, m) } ?: m
        }
        val read = LinkedHashMap<String, ReadRec>()
        val info = o["readInfo"] as? JsonObject
        if (info != null) {
            info.forEach { (k, v) ->
                val ro = v as? JsonObject ?: return@forEach
                val key = readKey(k)
                val ts = num(ro["ts"]) ?: 0L
                read[key] = ReadRec(key, str(ro["id"]).ifEmpty { nameId("read", key) }, str(ro["on"]).take(10), num(ro["created"]) ?: ts, ts, num(ro["deleted"]), str(ro["dev"]))
            }
        }
        // Entries only in `read` (a file edited by hand, or written by another tool) count as read on that day.
        (o["read"] as? JsonObject).orEmpty().forEach { (k, v) ->
            val key = readKey(k)
            val on = str(v).take(10)
            if (key !in read && on.isNotEmpty()) read[key] = ReadRec(key, nameId("read", key), on, dayMillis(on), dayMillis(on), null, "")
        }
        val plansArr = o["plans"] as? JsonArray
        val plans: Map<String, PlanRec>
        var legacyPlan = false
        if (plansArr != null) {
            plans = plansArr.mapNotNull { e ->
                val po = e as? JsonObject ?: return@mapNotNull null
                val id = str(po["id"]).ifEmpty { return@mapNotNull null }
                val ts = num(po["ts"]) ?: 0L
                id to PlanRec(
                    id = id,
                    plan = po["plan"] as? JsonObject ?: JsonObject(emptyMap()),
                    active = (po["active"] as? JsonPrimitive)?.booleanOrNull ?: true,
                    createdAt = num(po["created"]) ?: ts, updatedAt = ts, deletedAt = num(po["deleted"]), deviceId = str(po["dev"]),
                )
            }.toMap()
        } else {
            plans = decodeV1(o).data.plans
            legacyPlan = true
        }
        val collections = (o["collections"] as? JsonArray).orEmpty().mapNotNull { e ->
            val co = e as? JsonObject ?: return@mapNotNull null
            val id = str(co["id"]).ifEmpty { return@mapNotNull null }
            val ts = num(co["ts"]) ?: 0L
            id to CollectionRec(id, str(co["name"]), strings(co["items"]), num(co["created"]) ?: ts, ts, num(co["deleted"]), str(co["dev"]))
        }.toMap()
        val history = (o["history"] as? JsonArray).orEmpty().mapNotNull { e ->
            val ho = e as? JsonObject ?: return@mapNotNull null
            val target = str(ho["target"]).ifEmpty { return@mapNotNull null }
            val ts = num(ho["ts"]) ?: 0L
            target to HistoryRec(target, str(ho["id"]).ifEmpty { nameId("history", target) }, str(ho["title"]), num(ho["openedAt"]) ?: ts, num(ho["created"]) ?: ts, ts, num(ho["deleted"]), str(ho["dev"]))
        }.toMap()
        val settings = (o["settings"] as? JsonObject).orEmpty().mapNotNull { (k, v) ->
            if (k.startsWith(DEVICE_PREFIX)) return@mapNotNull null
            val so = v as? JsonObject ?: return@mapNotNull null
            val ts = num(so["ts"]) ?: 0L
            k to SettingRec(k, str(so["id"]).ifEmpty { nameId("setting", k) }, so["value"] ?: JsonNull, num(so["created"]) ?: ts, ts, num(so["deleted"]), str(so["dev"]))
        }.toMap()
        return Decoded(ReaderData(marks, read, plans, history, collections, settings), format, legacyPlan)
    }

    /** The old study.readinghisword.com localStorage, as migrate.html handed it over: {"rhw.app.marks": "<json>", …}. */
    private fun decodeMigrateDump(o: JsonObject): Decoded {
        fun inner(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }
        val v1 = buildJsonObject {
            put("app", APP)
            put("format", 1)
            put("marks", inner("rhw.app.marks") as? JsonObject ?: JsonObject(emptyMap()))
            put("read", inner("rhw.app.read") as? JsonObject ?: JsonObject(emptyMap()))
            put("plan", inner("rhw.app.plan") ?: JsonNull)
        }
        return decodeV1(v1).copy(format = 0)
    }

    /** Keeps only the website's known fields, as the website's importer does (and drops `ts`, which is the record's updatedAt). */
    fun sanitize(o: JsonObject): JsonObject {
        val m = LinkedHashMap<String, JsonElement>()
        SITE_FIELDS.forEach { f -> o[f]?.takeIf { it !is JsonNull }?.let { m[f] = it } }
        (m["href"] as? JsonPrimitive)?.content?.let { if (!it.startsWith("#/")) m.remove("href") }
        (m["hl"] as? JsonPrimitive)?.content?.let { if (it.isNotEmpty() && it !in COLORS) m["hl"] = JsonPrimitive("yellow") }
        return JsonObject(m)
    }

    const val DEVICE_PREFIX = "device."

    /** A stable id for a record that came without one (format 1), so the same file gives the same ids on every device. */
    fun nameId(kind: String, key: String): String = UUID.nameUUIDFromBytes("rhw:$kind:$key".toByteArray()).toString()

    private fun dayMillis(ymd: String): Long =
        runCatching { LocalDate.parse(ymd).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrDefault(0L)

    private fun str(e: JsonElement?): String = (e as? JsonPrimitive)?.takeIf { e !is JsonNull }?.content.orEmpty()
    private fun num(e: JsonElement?): Long? = (e as? JsonPrimitive)?.takeIf { e !is JsonNull }?.let { it.longOrNull ?: it.content.toDoubleOrNull()?.toLong() }
    private fun strings(e: JsonElement?): List<String> = (e as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
}

// ---------- the plan's spec columns, from the website's plan object ----------

private fun JsonObject.s(vararg keys: String): String = keys.firstNotNullOfOrNull { (this[it] as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content } .orEmpty()

/** series / mcheyne / custom (the website's plans are all series plans). */
val PlanRec.type: String get() = plan.s("type").ifEmpty { "series" }
val PlanRec.series: String get() = plan.s("series")
val PlanRec.startLessonId: String get() = plan.s("start", "startLessonId")
val PlanRec.pace: String get() = plan.s("cadence", "pace")
val PlanRec.startedOn: String get() = plan.s("startDate", "startedOn")
