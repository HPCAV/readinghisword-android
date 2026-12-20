package com.readinghisword.app.plan

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A series plan's pace, as the website names it (`plan.cadence`). */
enum class Cadence(val key: String) {
    Daily("daily"), Weekly("weekly"), Self("self");

    companion object {
        fun of(key: String?): Cadence = entries.firstOrNull { it.key == key } ?: Weekly
    }
}

/** The website's series plan: read [series] from lesson [start] on, at [cadence], from [startDate]. */
data class SeriesPlan(
    val series: String,
    val start: String,
    val cadence: Cadence,
    val startDate: LocalDate,
    val created: Long,
)

/**
 * M'Cheyne's one-year calendar. [calendar]: day 1 is January 1 and the days follow the calendar every year;
 * otherwise day 1 is [startDate].
 */
data class McheynePlan(val startDate: LocalDate, val calendar: Boolean)

/**
 * The reader's plans, kept in UserData.plan in the website's shape so exports move between the app and the site:
 *
 * ```
 * { "series": "<slug>", "start": "<lessonId>", "cadence": "daily|weekly|self", "startDate": "YYYY-MM-DD",
 *   "remind": "06:00", "created": <ms>,                                  ← the site's own plan object
 *   "mcheyne": { "startDate": "YYYY-MM-DD", "calendar": true } }         ← app only; the site ignores it
 * ```
 *
 * With only M'Cheyne running the object has no `series`, and the site's importer (which needs `series`) skips
 * it. Progress in M'Cheyne is kept in UserData.read under [Mcheyne.key] keys (`mcheyne:<day>/<reading>`).
 */
data class Plans(val series: SeriesPlan?, val mcheyne: McheynePlan?, val remind: String, val raw: JsonObject) {
    val any: Boolean get() = series != null || mcheyne != null

    /** The reminder time as (hour, minute); 06:00 when unreadable. */
    val remindTime: Pair<Int, Int>
        get() = parseTime(remind) ?: (6 to 0)

    fun withSeries(p: SeriesPlan?): JsonElement {
        val m = raw.toMutableMap()
        SERIES_KEYS.forEach { m.remove(it) }
        if (p != null) {
            m["series"] = JsonPrimitive(p.series)
            m["start"] = JsonPrimitive(p.start)
            m["cadence"] = JsonPrimitive(p.cadence.key)
            m["startDate"] = JsonPrimitive(p.startDate.toString())
            m["created"] = JsonPrimitive(p.created)
            m["remind"] = JsonPrimitive(remind)
        }
        return finish(m)
    }

    fun withMcheyne(p: McheynePlan?): JsonElement {
        val m = raw.toMutableMap()
        if (p == null) m.remove("mcheyne") else {
            m["mcheyne"] = JsonObject(mapOf("startDate" to JsonPrimitive(p.startDate.toString()), "calendar" to JsonPrimitive(p.calendar)))
            m["remind"] = JsonPrimitive(remind)
        }
        return finish(m)
    }

    fun withRemind(time: String): JsonElement = finish(raw.toMutableMap().apply { put("remind", JsonPrimitive(time)) })

    private fun finish(m: Map<String, JsonElement>): JsonElement =
        if (m["series"] == null && m["mcheyne"] == null) JsonNull else JsonObject(m)

    companion object {
        const val DEFAULT_REMIND = "06:00"
        private val SERIES_KEYS = listOf("series", "start", "cadence", "startDate", "created")

        fun parse(e: JsonElement): Plans {
            val o = e as? JsonObject ?: return Plans(null, null, DEFAULT_REMIND, JsonObject(emptyMap()))
            fun s(obj: JsonObject, k: String) = (obj[k] as? JsonPrimitive)?.contentOrNull
            val series = s(o, "series")?.takeIf { it.isNotEmpty() }?.let { slug ->
                SeriesPlan(
                    series = slug,
                    start = s(o, "start").orEmpty(),
                    cadence = Cadence.of(s(o, "cadence")),
                    startDate = date(s(o, "startDate")) ?: LocalDate.now(),
                    created = (o["created"] as? JsonPrimitive)?.longOrNull ?: 0L,
                )
            }
            val mc = (o["mcheyne"] as? JsonObject)?.let { m ->
                McheynePlan(date(s(m, "startDate")) ?: LocalDate.now(), (m["calendar"] as? JsonPrimitive)?.booleanOrNull ?: false)
            }
            val remind = s(o, "remind")?.takeIf { parseTime(it) != null } ?: DEFAULT_REMIND
            return Plans(series, mc, remind, o)
        }

        fun parseTime(s: String?): Pair<Int, Int>? {
            val p = s?.split(":") ?: return null
            val h = p.getOrNull(0)?.toIntOrNull() ?: return null
            val m = p.getOrNull(1)?.toIntOrNull() ?: 0
            return if (h in 0..23 && m in 0..59) h to m else null
        }

        fun formatTime(h: Int, m: Int) = "%02d:%02d".format(h, m)

        private fun date(s: String?): LocalDate? = try { s?.let { LocalDate.parse(it.take(10)) } } catch (_: Exception) { null }
    }
}

/**
 * Where a series plan stands today, computed as the website's planStatus does (study/pwa.js), so the app and
 * the site agree on "today's lesson", "behind" and "caught up".
 */
data class SeriesStatus(
    /** The plan's lessons: the series from the start lesson to its end, in teaching order. */
    val list: List<String>,
    val read: Int,
    /** How many lessons the schedule has reached by today (all of them at the reader's own pace). */
    val due: Int,
    /** The lesson to read today, or null when the reader is ahead of the schedule, caught up or done. */
    val today: String?,
    /** Unread lessons the schedule has passed, not counting today's. */
    val behind: Int,
    /** The first unread lesson (today's, or the next one when ahead). */
    val next: String?,
    /** When [next] falls due, if the reader is ahead of the schedule. */
    val nextDate: LocalDate?,
    /** Every lesson read and the series is finished. */
    val complete: Boolean,
    /** Every lesson read so far, but the series is still being written. */
    val caughtUp: Boolean,
    private val startDate: LocalDate,
    private val step: Int,
    private val self: Boolean,
) {
    val total: Int get() = list.size
    val percent: Int get() = if (total == 0) 0 else Math.round(read * 100f / total)

    /** The day lesson [i] of [list] is scheduled for (null at the reader's own pace). */
    fun dateFor(i: Int): LocalDate? = if (self) null else startDate.plusDays(i.toLong() * step)
}

fun seriesStatus(seriesLessons: List<String>, plan: SeriesPlan, read: Set<String>, seriesCurrent: Boolean, today: LocalDate): SeriesStatus {
    val startI = seriesLessons.indexOf(plan.start).coerceAtLeast(0)
    val list = seriesLessons.drop(startI)
    val step = if (plan.cadence == Cadence.Weekly) 7 else 1
    val elapsed = ChronoUnit.DAYS.between(plan.startDate, today).coerceAtLeast(0)
    val due = if (plan.cadence == Cadence.Self) list.size else minOf(list.size.toLong(), elapsed / step + 1).toInt()
    val readCount = list.count { it in read }
    val firstUnreadI = list.indexOfFirst { it !in read }
    val firstUnread = list.getOrNull(firstUnreadI)
    val todayLesson = if (firstUnread != null && firstUnreadI < due) firstUnread else null
    // At one's own pace there is no schedule to be behind (the site counts every unread lesson; the app says nothing).
    val behind = if (plan.cadence == Cadence.Self) 0 else ((0 until due).count { list[it] !in read } - 1).coerceAtLeast(0)
    val nextDate = if (firstUnread != null && todayLesson == null) plan.startDate.plusDays(firstUnreadI.toLong() * step) else null
    val all = readCount == list.size
    return SeriesStatus(
        list = list, read = readCount, due = due, today = todayLesson, behind = behind, next = firstUnread, nextDate = nextDate,
        complete = all && !seriesCurrent, caughtUp = all && seriesCurrent,
        startDate = plan.startDate, step = step, self = plan.cadence == Cadence.Self,
    )
}
