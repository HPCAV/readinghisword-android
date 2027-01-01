package com.readinghisword.app.userdata

import android.content.Context
import com.readinghisword.app.userdata.db.Rows
import com.readinghisword.app.userdata.db.SettingEntity
import com.readinghisword.app.userdata.db.UserDataDao
import com.readinghisword.app.userdata.db.UserDataDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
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
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * A bookmark, highlight or note, in the website's own shape (study/pwa.js) so files move freely
 * between the site and the app. Keys: `v:<book-slug>/<c>/<v>` (verse), `l:<lessonId>` (lesson),
 * `o:<lessonId>:<section>` (outline section), `vr:<book-slug>/<c1>:<v1>-<c2>:<v2>` (verse range),
 * `w:<Strong's>` (word).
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
    val id: String = "",
    val createdAt: Long = ts,
    val tags: List<String> = emptyList(),
    /** Set on marks in [UserData.deleted]: when the reader deleted it. */
    val deletedAt: Long? = null,
) {
    val isEmpty: Boolean get() = !bookmarked && highlight.isEmpty() && note.isBlank()
}

data class UserData(
    val marks: Map<String, Mark> = emptyMap(),
    val read: Map<String, String> = emptyMap(),     // lessonId → YYYY-MM-DD
    val plan: JsonElement = JsonNull,
    val lastLesson: String? = null,
    val lastBible: String? = null,                  // "<bookId> <chapter>"
    /** Bible chapters read: "<book-slug>/<chapter>" → YYYY-MM-DD. */
    val chaptersRead: Map<String, String> = emptyMap(),
    /** Recently deleted marks (the last [UserDataStore.RECENTLY_DELETED_DAYS] days), newest first; each can be restored. */
    val deleted: List<Mark> = emptyList(),
)

/**
 * The reader's own data, in userdata.db (Room; docs/kit/05-USER-DATA-AND-SYNC.md). Never sent anywhere;
 * copies leave the device only through Export (or, in Phase 5, the reader's own sync folder).
 *
 * [state] is a view of the database for the UI, kept in memory and written through: every change updates
 * the view and writes the changed rows in one transaction. Deletes are soft (tombstones) so that sync
 * can carry them; deleted marks stay restorable for 30 days.
 */
class UserDataStore(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    dbName: String = UserDataDb.NAME,
    /** True while a sync folder is set: old tombstones then wait for sync's own rule (every device has seen them). */
    private val keepTombstones: () -> Boolean = { false },
) {
    private val dir = File(context.filesDir, "userdata")
    private val legacyFile = File(dir, "userdata.json")
    private val db = UserDataDb.open(context, dbName)
    private val dao: UserDataDao = db.dao()
    private val mutex = Mutex()

    /** This install's random id (for tie-breaks when merging copies from several devices). */
    val deviceId: String

    private val _data: MutableStateFlow<ReaderData>
    private val _state: MutableStateFlow<UserData>
    private val _canUndo = MutableStateFlow(false)
    private var undoSnapshot: ReaderData? = null

    /** All records, tombstones included, as the database holds them. */
    val data: StateFlow<ReaderData>
    val state: StateFlow<UserData>
    /** True right after an import, until Undo is used. */
    val canUndoImport: StateFlow<Boolean> = _canUndo.asStateFlow()

    init {
        val (id, loaded) = runBlocking(Dispatchers.IO) {
            val id = dao.setting(DEVICE_ID)?.let { (runCatching { Json.parseToJsonElement(it) }.getOrNull() as? JsonPrimitive)?.content }
                ?: UUID.randomUUID().toString().also { newId ->
                    val now = clock()
                    dao.upsertSettings(listOf(SettingEntity(DEVICE_ID, UUID.randomUUID().toString(), JsonPrimitive(newId).toString(), now, now, null, newId)))
                }
            var d = Rows.load(dao, ExportFormat.DEVICE_PREFIX)
            d = migrateLegacyFile(d, id)
            val compacted = compact(d, clock(), dropTombstones = !keepTombstones())
            if (compacted != d) dao.apply(Rows.diff(d, compacted))
            id to compacted
        }
        deviceId = id
        _data = MutableStateFlow(loaded)
        _state = MutableStateFlow(view(loaded))
        data = _data.asStateFlow()
        state = _state.asStateFlow()
    }

    // ---------- one-time move from the Phase 1–3 JSON file ----------

    /**
     * Up to version 0.4 the data lived in filesDir/userdata/userdata.json. Its contents are merged into the
     * database (marks and read dates keep their times; this device is their author) and the file is kept,
     * renamed to userdata.before-db.json, as a backup. Safe to repeat if the app dies half-way: the merge
     * of the same file gives the same rows.
     */
    private suspend fun migrateLegacyFile(current: ReaderData, devId: String): ReaderData {
        if (!legacyFile.isFile) return current
        val o = runCatching { ExportFormat.parse(legacyFile.readText()) }.getOrNull()
        if (o == null) {
            legacyFile.renameTo(File(dir, "userdata.unreadable-${clock()}.json"))
            return current
        }
        val decoded = runCatching { ExportFormat.decode(o) }.getOrNull()
        var incoming = decoded?.data ?: ReaderData()
        incoming = incoming.copy(
            marks = incoming.marks.mapValues { it.value.copy(deviceId = devId) },
            read = incoming.read.mapValues { it.value.copy(deviceId = devId) },
            plans = incoming.plans.mapValues { it.value.copy(deviceId = devId) },
        )
        // The file's own save time, so moving the same file twice gives the same rows.
        val opened = (o["exported"] as? JsonPrimitive)?.content?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
            ?: legacyFile.lastModified().takeIf { it > 0 } ?: clock()
        fun hist(target: String) = HistoryRec(target, ExportFormat.nameId("history", target), "", opened, opened, opened, null, devId)
        val history = buildMap {
            (o["lastLesson"] as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() }?.let { put(lessonTarget(it), hist(lessonTarget(it))) }
            (o["lastBible"] as? JsonPrimitive)?.content?.takeIf { it.contains(' ') }?.let {
                val t = bibleTarget(it.substringBefore(' '), it.substringAfter(' ').toIntOrNull() ?: 1)
                put(t, hist(t))
            }
        }
        incoming = incoming.copy(history = history)
        val merged = UserDataMerge.merge(current, incoming).data
        dao.apply(Rows.diff(current, merged))
        legacyFile.renameTo(File(dir, LEGACY_BACKUP))
        return merged
    }

    // ---------- the view the UI reads ----------

    private fun view(d: ReaderData): UserData {
        val now = clock()
        val marks = HashMap<String, Mark>()
        val deleted = ArrayList<Mark>()
        d.marks.values.forEach { r ->
            if (!r.isDeleted) marks[r.key] = markView(r)
            else if (r.hasContent && now - (r.deletedAt ?: 0) < RECENTLY_DELETED_DAYS * DAY) deleted += markView(r)
        }
        val read = HashMap<String, String>()
        val chapters = HashMap<String, String>()
        d.read.values.forEach { r ->
            if (r.isDeleted) return@forEach
            when {
                r.key.startsWith("l:") -> read[r.key.removePrefix("l:")] = r.readOn
                r.key.startsWith("ch:") -> chapters[r.key.removePrefix("ch:")] = r.readOn
            }
        }
        val live = d.history.values.filter { !it.isDeleted }
        val lastLesson = live.filter { it.target.startsWith("lesson/") }.maxByOrNull { it.openedAt }?.target?.removePrefix("lesson/")
        val lastBible = live.filter { it.target.startsWith("read/") }.maxByOrNull { it.openedAt }?.target?.removePrefix("read/")
            ?.split('/')?.takeIf { it.size == 2 }?.joinToString(" ")
        return UserData(
            marks = marks,
            read = read,
            plan = d.currentPlan?.plan ?: JsonNull,
            lastLesson = lastLesson,
            lastBible = lastBible,
            chaptersRead = chapters,
            deleted = deleted.sortedByDescending { it.deletedAt },
        )
    }

    private fun markView(r: MarkRec): Mark {
        val raw = buildJsonObject {
            r.site.forEach { (k, v) -> put(k, v) }
            put("ts", r.updatedAt)
        }
        return markOf(r.key, raw).copy(id = r.id, createdAt = r.createdAt, tags = r.tags, deletedAt = r.deletedAt)
    }

    // ---------- changes ----------

    private suspend fun publishAndWrite(old: ReaderData, new: ReaderData) {
        if (new == old) return
        _data.value = new
        _state.value = view(new)
        withContext(Dispatchers.IO) { dao.apply(Rows.diff(old, new)) }
    }

    private suspend fun change(f: (ReaderData, Long) -> ReaderData) = mutex.withLock {
        val old = _data.value
        publishAndWrite(old, capHistory(f(old, clock())))
    }

    /** Sets or clears a mark's fields; `base` carries the site's descriptive fields (t, label, ref, text…). A mark left empty is deleted (soft). */
    suspend fun setMark(
        key: String,
        base: Map<String, String>,
        bookmarked: Boolean? = null,
        highlight: String? = null,
        note: String? = null,
        tags: List<String>? = null,
    ) = change { d, now ->
        val cur = d.marks[key]
        val live = cur?.takeIf { !it.isDeleted }
        val site = buildJsonObject {
            live?.site?.forEach { (k, v) -> put(k, v) }
            base.forEach { (k, v) -> put(k, v) }
            if (bookmarked != null) put("bm", bookmarked)
            if (highlight != null) put("hl", highlight)
            if (note != null) put("note", note.trim())
        }.let(ExportFormat::sanitize)
        val probe = markOf(key, site)
        val rec = if (probe.isEmpty) {
            // Nothing left: a tombstone that remembers what was there, for Recently deleted.
            if (live == null) return@change d
            live.copy(updatedAt = now, deletedAt = now, deviceId = deviceId)
        } else {
            MarkRec(
                key = key,
                id = live?.id ?: UUID.randomUUID().toString(),
                site = site,
                tags = tags ?: live?.tags ?: emptyList(),
                createdAt = live?.createdAt ?: now,
                updatedAt = now,
                deletedAt = null,
                deviceId = deviceId,
            )
        }
        d.copy(marks = d.marks + (key to rec))
    }

    /** Deletes a mark (soft: it stays in Recently deleted for 30 days). */
    suspend fun deleteMark(key: String) = change { d, now ->
        val m = d.marks[key]?.takeIf { !it.isDeleted } ?: return@change d
        d.copy(marks = d.marks + (key to m.copy(updatedAt = now, deletedAt = now, deviceId = deviceId)))
    }

    /** Brings a deleted mark back as it was. */
    suspend fun restoreMark(key: String) = change { d, now ->
        val m = d.marks[key]?.takeIf { it.isDeleted && it.hasContent } ?: return@change d
        d.copy(marks = d.marks + (key to m.copy(updatedAt = now, deletedAt = null, deviceId = deviceId)))
    }

    /** Deletes a mark for good: its content goes; a bare tombstone stays so other copies learn of the delete. */
    suspend fun purgeMark(key: String) = change { d, now ->
        val m = d.marks[key]?.takeIf { it.isDeleted && it.hasContent } ?: return@change d
        d.copy(marks = d.marks + (key to purged(m, now)))
    }

    /** Empties Recently deleted. */
    suspend fun purgeAllDeleted() = change { d, now ->
        d.copy(marks = d.marks.mapValues { (_, m) -> if (m.isDeleted && m.hasContent) purged(m, now) else m })
    }

    private fun purged(m: MarkRec, now: Long) = m.copy(site = JsonObject(emptyMap()), tags = emptyList(), updatedAt = now, deviceId = deviceId)

    suspend fun setRead(lessonId: String, read: Boolean) = setReadKey(lessonKey(lessonId), read)

    /** A Bible chapter read (`ch:<book-slug>/<c>`). */
    suspend fun setChapterRead(bookSlug: String, chapter: Int, read: Boolean) = setReadKey("ch:$bookSlug/$chapter", read)

    private suspend fun setReadKey(key: String, read: Boolean) = change { d, now ->
        val cur = d.read[key]
        val rec = when {
            read && cur != null && !cur.isDeleted -> return@change d          // keeps the first date
            read -> ReadRec(key, cur?.id ?: UUID.randomUUID().toString(), today(now), cur?.createdAt ?: now, now, null, deviceId)
            cur == null || cur.isDeleted -> return@change d
            else -> cur.copy(updatedAt = now, deletedAt = now, deviceId = deviceId)
        }
        d.copy(read = d.read + (key to rec))
    }

    /**
     * The reading plan, in the website's shape: {series, start, cadence, startDate, remind, created} (other
     * plan types may add `type`), or JsonNull to end it. Changing the plan updates the current one in place.
     */
    suspend fun setPlan(plan: JsonElement) = change { d, now ->
        val cur = d.currentPlan
        when {
            plan !is JsonObject -> if (cur == null) d else d.copy(plans = d.plans + (cur.id to cur.copy(updatedAt = now, deletedAt = now, active = false, deviceId = deviceId)))
            cur != null -> d.copy(plans = d.plans + (cur.id to cur.copy(plan = plan, updatedAt = now, deviceId = deviceId)))
            else -> {
                val id = UUID.randomUUID().toString()
                d.copy(plans = d.plans + (id to PlanRec(id, plan, true, now, now, null, deviceId)))
            }
        }
    }

    suspend fun setLastLesson(id: String, title: String = "") = opened(lessonTarget(id), title)
    suspend fun setLastBible(bookId: String, chapter: Int, title: String = "") = opened(bibleTarget(bookId, chapter), title)

    /** Records that a screen (an app route) was opened, for "continue where you left off". */
    suspend fun opened(target: String, title: String = "") = change { d, now ->
        val cur = d.history[target]
        val rec = HistoryRec(target, cur?.id ?: UUID.randomUUID().toString(), title.ifEmpty { cur?.title.orEmpty() }, now, cur?.createdAt ?: now, now, null, deviceId)
        d.copy(history = d.history + (target to rec))
    }

    suspend fun clearHistory() = change { d, _ -> d.copy(history = emptyMap()) }

    /** A reader setting that travels with exports (not this install's `device.*` ones). */
    fun setting(key: String): JsonElement? = _data.value.settings[key]?.takeIf { !it.isDeleted }?.value

    suspend fun setSetting(key: String, value: JsonElement) {
        require(!key.startsWith(ExportFormat.DEVICE_PREFIX)) { "device settings are not reader data" }
        change { d, now ->
            val cur = d.settings[key]
            d.copy(settings = d.settings + (key to SettingRec(key, cur?.id ?: UUID.randomUUID().toString(), value, cur?.createdAt ?: now, now, null, deviceId)))
        }
    }

    /** Removes everything the reader made from this device (not soft: nothing to restore). Used by tests and a future "Erase my data". */
    suspend fun eraseEverything() = mutex.withLock {
        publishAndWrite(_data.value, ReaderData())
        undoSnapshot = null
        _canUndo.value = false
    }

    // ---------- export ----------

    /** The full export (format 2, a superset of the website's format 1), as pretty-printed JSON. */
    fun exportJson(): String = ExportFormat.toText(ExportFormat.encode(_data.value, deviceId, Instant.ofEpochMilli(clock()).toString()))

    /** [exportJson], wrapped in the passphrase envelope when [passphrase] is given (slow on purpose: call off the main thread). */
    fun exportText(passphrase: String?): String {
        val plain = exportJson()
        return if (passphrase.isNullOrEmpty()) plain else ExportFormat.toText(ExportCrypto.encrypt(plain, passphrase))
    }

    /** The notes as Markdown, for people (readinghisword-notes-<date>.md). */
    fun exportMarkdown(bookOrder: (String) -> Int? = { null }, bookName: (String) -> String? = { null }): String =
        MarkdownExport.render(_data.value, today(clock()), bookOrder, bookName)

    /** The marks the reader picked, as text to share with or paste into another app. */
    fun shareMarkdown(keys: Set<String>, bookOrder: (String) -> Int? = { null }, bookName: (String) -> String? = { null }): String =
        MarkdownExport.renderForSharing(_data.value, keys, bookOrder, bookName)

    // ---------- import ----------

    class PassphraseNeeded : Exception("this file is protected with a passphrase")

    /** True when [text] is a passphrase-protected export. */
    fun isEncrypted(text: String): Boolean = runCatching { ExportCrypto.isEnvelope(ExportFormat.parse(text)) }.getOrDefault(false)

    /**
     * Merges an export into the reader's data (rule: [UserDataMerge]) and keeps a snapshot for [undoImport].
     * Throws [ExportFormat.NotAnExport] for a file that isn't one, [PassphraseNeeded] for a protected file without
     * a passphrase, and [ExportCrypto.WrongPassphrase] when the passphrase doesn't open it. Nothing changes on failure.
     */
    suspend fun importFile(text: String, passphrase: String? = null): UserDataMerge.Summary {
        val decoded = withContext(Dispatchers.Default) {
            var o = ExportFormat.parse(text)
            if (ExportCrypto.isEnvelope(o)) {
                if (passphrase.isNullOrEmpty()) throw PassphraseNeeded()
                o = ExportFormat.parse(ExportCrypto.decrypt(o, passphrase))
            }
            ExportFormat.decode(o)
        }
        return mutex.withLock {
            val before = _data.value
            var incoming = decoded.data
            // The website's rule for its single plan: an imported plan is taken only when there is none.
            if (decoded.legacyPlan && before.currentPlan != null) incoming = incoming.copy(plans = emptyMap())
            val outcome = UserDataMerge.merge(before, incoming)
            publishAndWrite(before, capHistory(outcome.data))
            undoSnapshot = before
            _canUndo.value = true
            outcome.summary
        }
    }

    /**
     * Sync (docs/kit/05): merges what the sync folder holds into the reader's data, then lets [finish] tidy the
     * result (tombstone compaction) before it is written. No Undo snapshot: sync is not an import the reader
     * started. Returns what is now in the database, which is what this device's sync file should carry.
     */
    suspend fun mergeFromSync(incoming: ReaderData, finish: (ReaderData) -> ReaderData = { it }): Pair<ReaderData, UserDataMerge.Summary> =
        mutex.withLock {
            val before = _data.value
            val outcome = UserDataMerge.merge(before, incoming)
            val after = capHistory(finish(outcome.data))
            publishAndWrite(before, after)
            after to outcome.summary
        }

    /** Merges a website or app export (not protected). Returns (added, updated). */
    suspend fun import(text: String): Pair<Int, Int> = importFile(text).let { it.added to it.updated }

    /** Puts everything back as it was before the last import. */
    suspend fun undoImport(): Boolean = mutex.withLock {
        val snap = undoSnapshot ?: return@withLock false
        publishAndWrite(_data.value, snap)
        undoSnapshot = null
        _canUndo.value = false
        true
    }

    fun close() = db.close()

    companion object {
        val COLORS = ExportFormat.COLORS
        const val RECENTLY_DELETED_DAYS = 30
        /** Bare tombstones are dropped after this long (while syncing, only those every device has seen: SyncEngine). */
        const val TOMBSTONE_DAYS = 90
        const val HISTORY_CAP = 500
        const val LEGACY_BACKUP = "userdata.before-db.json"
        private const val DEVICE_ID = "device.id"
        private const val DAY = 86_400_000L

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
        fun chapterKey(bookSlug: String, c: Int) = "ch:$bookSlug/$c"
        fun lessonTarget(id: String) = "lesson/$id"
        fun bibleTarget(bookId: String, chapter: Int) = "read/$bookId/$chapter"

        private fun today(now: Long) = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString()

        /** History keeps the most recent [HISTORY_CAP] screens. */
        internal fun capHistory(d: ReaderData): ReaderData {
            if (d.history.size <= HISTORY_CAP) return d
            val keep = d.history.values.sortedByDescending { it.openedAt }.take(HISTORY_CAP).associateBy { it.target }
            return d.copy(history = keep)
        }

        /**
         * Housekeeping at start: deleted marks older than 30 days lose their content (as if purged); bare
         * tombstones older than 90 days are dropped.
         */
        internal fun compact(d: ReaderData, now: Long, dropTombstones: Boolean = true): ReaderData {
            fun old(r: Versioned, days: Int) = (dropTombstones || days != TOMBSTONE_DAYS) && r.deletedAt != null && now - r.deletedAt!! > days * DAY
            val marks = d.marks.mapNotNull { (k, m) ->
                when {
                    old(m, TOMBSTONE_DAYS) -> null
                    old(m, RECENTLY_DELETED_DAYS) && m.hasContent -> k to m.copy(site = JsonObject(emptyMap()), tags = emptyList(), updatedAt = maxOf(m.updatedAt, m.deletedAt!! + RECENTLY_DELETED_DAYS * DAY))
                    else -> k to m
                }
            }.toMap()
            return d.copy(
                marks = marks,
                read = d.read.filterValues { !old(it, TOMBSTONE_DAYS) },
                plans = d.plans.filterValues { !old(it, TOMBSTONE_DAYS) },
                collections = d.collections.filterValues { !old(it, TOMBSTONE_DAYS) },
                settings = d.settings.filterValues { !old(it, TOMBSTONE_DAYS) },
                history = d.history.filterValues { !old(it, TOMBSTONE_DAYS) },
            ).let(::capHistory)
        }
    }
}
