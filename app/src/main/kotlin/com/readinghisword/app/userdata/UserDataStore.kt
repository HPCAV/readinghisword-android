package com.readinghisword.app.userdata

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.time.LocalDate

/**
 * A bookmark, highlight or note, in the website's own shape (study/pwa.js) so files move freely
 * between the site and the app. Keys: `v:<book-slug>/<c>/<v>` (verse), `l:<lessonId>` (lesson),
 * `o:<lessonId>:<section>` (outline section).
 */
data class Mark(
    val key: String,
    val type: String,          // verse | lesson | outline
    val label: String,
    val bookmarked: Boolean,
    val highlight: String,     // "" or yellow | green | blue | rose
    val note: String,
    val ts: Long,
    val text: String,
    val raw: JsonObject,
) {
    val isEmpty: Boolean get() = !bookmarked && highlight.isEmpty() && note.isBlank()
}

data class UserData(
    val marks: Map<String, Mark> = emptyMap(),
    val read: Map<String, String> = emptyMap(),     // lessonId → YYYY-MM-DD
    val plan: JsonElement = JsonNull,
    val lastLesson: String? = null,
    val lastBible: String? = null,                  // "<bookId> <chapter>"
)

/**
 * The reader's own data. Kept in one JSON file in app-private storage, written atomically.
 * Never sent anywhere; copies leave the device only through Export (or, later, the reader's sync folder).
 * Room (docs/kit/05) replaces this file in Phase 4; the export format stays the same.
 */
class UserDataStore(context: Context) {
    private val file = File(File(context.filesDir, "userdata"), "userdata.json")
    private val json = Json { prettyPrint = false; ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<UserData> = _state.asStateFlow()

    private fun load(): UserData {
        if (!file.isFile) return UserData()
        return try { fromJson(json.parseToJsonElement(file.readText()).jsonObject).first } catch (_: Exception) {
            file.copyTo(File(file.parentFile, "userdata.unreadable-${System.currentTimeMillis()}.json"), overwrite = true)
            UserData()
        }
    }

    private suspend fun save(d: UserData) = withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(toJson(d, internal = true).toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    private suspend fun change(f: (UserData) -> UserData) = mutex.withLock {
        _state.update(f)
        save(_state.value)
    }

    /** Sets or clears a mark's fields; `base` carries the site's descriptive fields (t, label, ref, text…). */
    suspend fun setMark(key: String, base: Map<String, String>, bookmarked: Boolean? = null, highlight: String? = null, note: String? = null) = change { d ->
        val old = d.marks[key]?.raw ?: JsonObject(emptyMap())
        val o = buildJsonObject {
            old.forEach { (k, v) -> put(k, v) }
            base.forEach { (k, v) -> put(k, v) }
            if (bookmarked != null) put("bm", bookmarked)
            if (highlight != null) put("hl", highlight)
            if (note != null) put("note", note.trim())
            put("ts", System.currentTimeMillis())
        }
        val m = markOf(key, o)
        d.copy(marks = if (m.isEmpty) d.marks - key else d.marks + (key to m))
    }

    suspend fun deleteMark(key: String) = change { it.copy(marks = it.marks - key) }

    suspend fun setRead(lessonId: String, read: Boolean) = change { d ->
        d.copy(read = if (read) d.read + (lessonId to LocalDate.now().toString()) else d.read - lessonId)
    }

    /** The reading plan, in the website's shape: {series, start, cadence, startDate, remind, created}, or JsonNull. */
    suspend fun setPlan(plan: JsonElement) = change { it.copy(plan = plan) }

    suspend fun setLastLesson(id: String) = change { it.copy(lastLesson = id) }
    suspend fun setLastBible(bookId: String, chapter: Int) = change { it.copy(lastBible = "$bookId $chapter") }

    /** The website-compatible export file (format 1). */
    fun exportJson(): String = Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), toJson(state.value, internal = false))

    /** Merges a website or app export: newest `ts` wins per mark; read dates are kept where already set. Returns (added, updated). */
    suspend fun import(text: String): Pair<Int, Int> {
        val o = json.parseToJsonElement(text).jsonObject
        require(o["app"]?.jsonPrimitive?.content == "readinghisword" && o["marks"] is JsonObject) { "not an export" }
        val (incoming, _) = fromJson(o)
        var added = 0
        var updated = 0
        change { d ->
            val marks = d.marks.toMutableMap()
            incoming.marks.forEach { (k, m) ->
                val cur = marks[k]
                if (cur == null) { marks[k] = m; added++ } else if (m.ts > cur.ts) { marks[k] = m; updated++ }
            }
            val read = d.read.toMutableMap()
            incoming.read.forEach { (k, v) -> if (k !in read) read[k] = v.take(10) }
            d.copy(marks = marks, read = read, plan = if (d.plan is JsonNull) incoming.plan else d.plan)
        }
        return added to updated
    }

    private fun toJson(d: UserData, internal: Boolean) = buildJsonObject {
        put("app", "readinghisword")
        put("format", 1)
        put("exported", Instant.now().toString())
        put("license", "Your own notes. The app is public domain (CC0).")
        put("marks", JsonObject(d.marks.mapValues { it.value.raw }))
        put("read", JsonObject(d.read.mapValues { JsonPrimitive(it.value) }))
        put("plan", d.plan)
        if (internal) {
            d.lastLesson?.let { put("lastLesson", it) }
            d.lastBible?.let { put("lastBible", it) }
        }
    }

    private fun fromJson(o: JsonObject): Pair<UserData, Unit> {
        val marks = (o["marks"] as? JsonObject).orEmpty().mapNotNull { (k, v) ->
            val mo = v as? JsonObject ?: return@mapNotNull null
            k to markOf(k, sanitize(mo))
        }.toMap()
        val read = (o["read"] as? JsonObject).orEmpty().mapValues { it.value.jsonPrimitive.content.take(10) }
        return UserData(
            marks = marks,
            read = read,
            plan = o["plan"] ?: JsonNull,
            lastLesson = (o["lastLesson"] as? JsonPrimitive)?.content,
            lastBible = (o["lastBible"] as? JsonPrimitive)?.content,
        ) to Unit
    }

    /** Keeps only the site's known fields, as the site's importer does. */
    private fun sanitize(o: JsonObject): JsonObject {
        val keep = setOf("t", "lesson", "sec", "snip", "label", "href", "hl", "note", "bm", "ts", "ref", "text", "textId")
        val m = o.filterKeys { it in keep }.toMutableMap()
        (m["href"] as? JsonPrimitive)?.content?.let { if (!it.startsWith("#/")) m.remove("href") }
        (m["hl"] as? JsonPrimitive)?.content?.let { if (it.isNotEmpty() && it !in COLORS) m["hl"] = JsonPrimitive("yellow") }
        return JsonObject(m)
    }

    companion object {
        val COLORS = listOf("yellow", "green", "blue", "rose")

        fun markOf(key: String, o: JsonObject): Mark {
            fun s(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
            return Mark(
                key = key,
                type = s("t").ifEmpty { if (key.startsWith("v:")) "verse" else if (key.startsWith("o:")) "outline" else "lesson" },
                label = s("label"),
                bookmarked = (o["bm"] as? JsonPrimitive)?.booleanOrNull ?: false,
                highlight = s("hl"),
                note = s("note"),
                ts = (o["ts"] as? JsonPrimitive)?.longOrNull ?: 0L,
                text = s("text"),
                raw = o,
            )
        }

        fun verseKey(bookSlug: String, c: Int, v: Int) = "v:$bookSlug/$c/$v"
        fun lessonKey(id: String) = "l:$id"
    }
}
