package com.readinghisword.app.userdata.db

import com.readinghisword.app.userdata.CollectionRec
import com.readinghisword.app.userdata.HistoryRec
import com.readinghisword.app.userdata.MarkRec
import com.readinghisword.app.userdata.PlanRec
import com.readinghisword.app.userdata.ReadRec
import com.readinghisword.app.userdata.ReaderData
import com.readinghisword.app.userdata.SettingRec
import com.readinghisword.app.userdata.pace
import com.readinghisword.app.userdata.series
import com.readinghisword.app.userdata.startLessonId
import com.readinghisword.app.userdata.startedOn
import com.readinghisword.app.userdata.type
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Converting between database rows and [ReaderData] records. */
internal object Rows {
    private val json = Json { ignoreUnknownKeys = true }

    private fun strList(l: List<String>) = JsonArray(l.map { JsonPrimitive(it) }).toString()
    private fun parseList(s: String): List<String> =
        (runCatching { json.parseToJsonElement(s) }.getOrNull() as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    private fun parseObj(s: String): JsonObject = runCatching { json.parseToJsonElement(s) }.getOrNull() as? JsonObject ?: JsonObject(emptyMap())
    private fun parseAny(s: String): JsonElement = runCatching { json.parseToJsonElement(s) }.getOrDefault(JsonNull)

    /** The spec's mark kind, from the key's prefix (the website's `t` says verse / lesson / outline). */
    fun kindOf(key: String): String = when (key.substringBefore(':')) {
        "v", "vr" -> "verse"
        "l" -> "lesson"
        "o" -> "section"
        "w" -> "word"
        "s" -> "sermon"
        else -> "other"
    }

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()

    fun mark(r: MarkRec) = MarkEntity(
        key = r.key, id = r.id, kind = kindOf(r.key),
        bm = (r.site["bm"] as? JsonPrimitive)?.booleanOrNull ?: false,
        hl = r.site.s("hl"), note = r.site.s("note"),
        quote = r.site.s("text").ifEmpty { r.site.s("snip") },
        label = r.site.s("label"), tags = strList(r.tags), site = r.site.toString(),
        createdAt = r.createdAt, updatedAt = r.updatedAt, deletedAt = r.deletedAt, deviceId = r.deviceId,
    )

    fun mark(e: MarkEntity) = MarkRec(e.key, e.id, parseObj(e.site), parseList(e.tags), e.createdAt, e.updatedAt, e.deletedAt, e.deviceId)

    fun read(r: ReadRec) = ReadEntity(r.key, r.id, r.readOn, r.createdAt, r.updatedAt, r.deletedAt, r.deviceId)
    fun read(e: ReadEntity) = ReadRec(e.key, e.id, e.readOn, e.createdAt, e.updatedAt, e.deletedAt, e.deviceId)

    fun plan(r: PlanRec) = PlanEntity(
        id = r.id, type = r.type, series = r.series, startLessonId = r.startLessonId, pace = r.pace, startedOn = r.startedOn,
        active = r.active, json = r.plan.toString(), createdAt = r.createdAt, updatedAt = r.updatedAt, deletedAt = r.deletedAt, deviceId = r.deviceId,
    )
    fun plan(e: PlanEntity) = PlanRec(e.id, parseObj(e.json), e.active, e.createdAt, e.updatedAt, e.deletedAt, e.deviceId)

    fun history(r: HistoryRec) = HistoryEntity(r.target, r.id, r.title, r.openedAt, r.createdAt, r.updatedAt, r.deletedAt, r.deviceId)
    fun history(e: HistoryEntity) = HistoryRec(e.target, e.id, e.title, e.openedAt, e.createdAt, e.updatedAt, e.deletedAt, e.deviceId)

    fun collection(r: CollectionRec) = CollectionEntity(r.id, r.name, strList(r.items), r.createdAt, r.updatedAt, r.deletedAt, r.deviceId)
    fun collection(e: CollectionEntity) = CollectionRec(e.id, e.name, parseList(e.items), e.createdAt, e.updatedAt, e.deletedAt, e.deviceId)

    fun setting(r: SettingRec) = SettingEntity(r.key, r.id, r.value.toString(), r.createdAt, r.updatedAt, r.deletedAt, r.deviceId)
    fun setting(e: SettingEntity) = SettingRec(e.key, e.id, parseAny(e.value), e.createdAt, e.updatedAt, e.deletedAt, e.deviceId)

    /** Everything in the database except this install's own `device.*` settings. */
    suspend fun load(dao: UserDataDao, devicePrefix: String) = ReaderData(
        marks = dao.marks().map(::mark).associateBy { it.key },
        read = dao.reads().map(::read).associateBy { it.key },
        plans = dao.plans().map(::plan).associateBy { it.id },
        history = dao.history().map(::history).associateBy { it.target },
        collections = dao.collections().map(::collection).associateBy { it.id },
        settings = dao.settings().filter { !it.key.startsWith(devicePrefix) }.map(::setting).associateBy { it.key },
    )

    private fun <T> changed(old: Map<String, T>, new: Map<String, T>): Pair<List<T>, List<String>> {
        if (old === new) return emptyList<T>() to emptyList()
        val up = new.filter { (k, v) -> old[k] != v }.values.toList()
        val del = old.keys.filter { it !in new }
        return up to del
    }

    /** The rows to write so the database goes from [old] to [new]. */
    fun diff(old: ReaderData, new: ReaderData): RowChanges {
        val m = changed(old.marks, new.marks)
        val r = changed(old.read, new.read)
        val p = changed(old.plans, new.plans)
        val h = changed(old.history, new.history)
        val c = changed(old.collections, new.collections)
        val s = changed(old.settings, new.settings)
        return RowChanges(
            marks = m.first.map(::mark), reads = r.first.map(::read), plans = p.first.map(::plan),
            history = h.first.map(::history), collections = c.first.map(::collection), settings = s.first.map(::setting),
            deleteMarks = m.second, deleteReads = r.second, deletePlans = p.second,
            deleteHistory = h.second, deleteCollections = c.second, deleteSettings = s.second,
        )
    }
}
