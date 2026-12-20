package com.readinghisword.app.userdata

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/*
 * The reader's data as plain values, with no Android or Room in sight: what the database holds, what an
 * export file carries and what the merge works on. Everything here is immutable, so a snapshot (for Undo)
 * is just a reference.
 */

/** Fields every record has (docs/kit/05): id, createdAt, updatedAt, deletedAt (tombstone) and deviceId. */
interface Versioned {
    val id: String
    val createdAt: Long
    val updatedAt: Long
    val deletedAt: Long?
    val deviceId: String
    val isDeleted: Boolean get() = deletedAt != null

    /** The record's content as a stable string, used only to break exact ties deterministically. */
    fun canonical(): String
}

/**
 * A bookmark, highlight or note. [site] is the website's mark object without `ts` (t, lesson, sec, snip, label,
 * href, hl, note, bm, ref, text, textId); a tombstone keeps it so it can be restored, until purged.
 */
data class MarkRec(
    val key: String,
    override val id: String,
    val site: JsonObject,
    val tags: List<String> = emptyList(),
    override val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
    override val deviceId: String,
) : Versioned {
    override fun canonical() = "$key|$id|${canonicalJson(site)}|$tags|$createdAt|$deletedAt"
    val hasContent: Boolean get() = site.isNotEmpty()
}

/** A read lesson (`l:<docId>`) or chapter (`ch:<book-slug>/<c>`). */
data class ReadRec(
    val key: String,
    override val id: String,
    val readOn: String,
    override val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
    override val deviceId: String,
) : Versioned {
    override fun canonical() = "$key|$id|$readOn|$createdAt|$deletedAt"
}

/** A reading plan: the website's plan object ([plan]) with the spec's columns derived from it. */
data class PlanRec(
    override val id: String,
    val plan: JsonObject,
    val active: Boolean = true,
    override val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
    override val deviceId: String,
) : Versioned {
    override fun canonical() = "$id|${canonicalJson(plan)}|$active|$createdAt|$deletedAt"
}

data class HistoryRec(
    val target: String,
    override val id: String,
    val title: String,
    val openedAt: Long,
    override val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
    override val deviceId: String,
) : Versioned {
    override fun canonical() = "$target|$id|$title|$openedAt|$createdAt|$deletedAt"
}

data class CollectionRec(
    override val id: String,
    val name: String,
    val items: List<String>,
    override val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
    override val deviceId: String,
) : Versioned {
    override fun canonical() = "$id|$name|$items|$createdAt|$deletedAt"
}

data class SettingRec(
    val key: String,
    override val id: String,
    val value: JsonElement,
    override val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
    override val deviceId: String,
) : Versioned {
    override fun canonical() = "$key|$id|${canonicalJson(value)}|$createdAt|$deletedAt"
}

/** Everything the reader made, keyed as in the database. Settings here never include this install's `device.*` keys. */
data class ReaderData(
    val marks: Map<String, MarkRec> = emptyMap(),
    val read: Map<String, ReadRec> = emptyMap(),
    val plans: Map<String, PlanRec> = emptyMap(),
    val history: Map<String, HistoryRec> = emptyMap(),
    val collections: Map<String, CollectionRec> = emptyMap(),
    val settings: Map<String, SettingRec> = emptyMap(),
) {
    /** The plan the reader is following: the most recently changed live, active plan. */
    val currentPlan: PlanRec?
        get() = plans.values.filter { !it.isDeleted && it.active }.maxWithOrNull(compareBy<PlanRec>({ it.updatedAt }, { it.id }))
}

/** JSON with object keys sorted, so equal content gives equal strings. */
internal fun canonicalJson(e: JsonElement): String = when (e) {
    is JsonObject -> e.entries.sortedBy { it.key }.joinToString(",", "{", "}") { "\"${it.key}\":" + canonicalJson(it.value) }
    is kotlinx.serialization.json.JsonArray -> e.joinToString(",", "[", "]") { canonicalJson(it) }
    JsonNull -> "null"
    else -> e.toString()
}
