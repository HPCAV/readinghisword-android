package com.readinghisword.app.plan

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit

/** One day of the M'Cheyne calendar: day [n] (1–365), its calendar date as printed ("Jan 1"), and its readings ("Gen.1"). */
data class McheyneDay(val n: Int, val date: String, val readings: List<String>)

/**
 * A reading from the plans pack: book id (the app's ids, as in study-core/meta.json and RefData: "Gen", "Mat",
 * "Jhn"…), first chapter and verse (verse 0 = the whole chapter), last chapter and verse.
 * Forms: `Gen.1`, `Gen.9-10`, `Luk.1.1-38`, `Exo.11.1-12.21`.
 */
data class PlanReading(val book: String, val chapter: Int, val verse: Int, val endChapter: Int, val endVerse: Int) {
    /** "1", "9–10", "1:1–38", "11:1–12:21": the part after the book name. */
    val label: String
        get() = when {
            verse == 0 && endChapter == chapter -> "$chapter"
            verse == 0 -> "$chapter–$endChapter"
            endChapter == chapter -> "$chapter:$verse–$endVerse"
            else -> "$chapter:$verse–$endChapter:$endVerse"
        }
}

data class McheyneStatus(
    /** The day the calendar has reached today, 1–365. */
    val today: Int,
    /** Days whose readings are all checked. */
    val doneDays: Int,
    /** Unfinished days before [today] since the reader started. */
    val behind: Int,
    /** The first unfinished day since the reader started (null when none). */
    val firstUnfinished: Int?,
    val complete: Boolean,
) {
    val percent: Int get() = Math.round(doneDays * 100f / Mcheyne.DAYS)
}

object Mcheyne {
    const val DAYS = 365
    const val FILE = "mcheyne.json"

    /**
     * The key of reading [i] (0–3) of day [day] (1–365) in UserData.read (value: the date it was checked), as
     * lesson ids are kept. Example: `mcheyne:32/0` is the first reading of day 32 (Feb 1).
     */
    fun key(day: Int, i: Int) = "mcheyne:$day/$i"
    const val KEY_PREFIX = "mcheyne:"

    fun parseDays(text: String): List<McheyneDay> {
        val days = Json.parseToJsonElement(text).jsonObject["days"] as? JsonArray ?: return emptyList()
        return days.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val n = (o["n"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            McheyneDay(n, (o["d"] as? JsonPrimitive)?.contentOrNull.orEmpty(), (o["r"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty())
        }.sortedBy { it.n }
    }

    /**
     * A day's reading: usually one passage, sometimes several joined by commas (day 220: `Jer.36,Jer.45`).
     * Null if any part doesn't parse.
     */
    fun parseParts(s: String): List<PlanReading>? =
        s.split(',').map { parseReading(it.trim()) ?: return null }.takeIf { it.isNotEmpty() }

    /** "Jeremiah 36, 45" or "Luke 1:1–38" with the reader's book [names] (by book id). */
    fun label(parts: List<PlanReading>, names: Map<String, String>): String = buildString {
        parts.forEachIndexed { i, r ->
            if (i > 0 && parts[i - 1].book == r.book) append(", ").append(r.label)
            else {
                if (i > 0) append("; ")
                append(names[r.book] ?: r.book).append(' ').append(r.label)
            }
        }
    }

    fun parseReading(s: String): PlanReading? {
        val dot = s.indexOf('.')
        if (dot <= 0) return null
        val book = s.substring(0, dot)
        val range = s.substring(dot + 1).split('-')
        if (range.size > 2) return null
        fun cv(p: String): Pair<Int, Int>? {
            val parts = p.split('.')
            val c = parts[0].toIntOrNull() ?: return null
            val v = if (parts.size > 1) parts[1].toIntOrNull() ?: return null else 0
            return if (parts.size > 2) null else c to v
        }
        val (c, v) = cv(range[0]) ?: return null
        if (range.size == 1) return if (v == 0) PlanReading(book, c, 0, c, 0) else PlanReading(book, c, v, c, v)
        val end = range[1]
        return if (v == 0) {
            // Gen.9-10: chapters
            val ec = end.toIntOrNull() ?: return null
            PlanReading(book, c, 0, ec, 0)
        } else if ('.' in end) {
            val (ec, ev) = cv(end) ?: return null
            PlanReading(book, c, v, ec, ev)
        } else {
            PlanReading(book, c, v, c, end.toIntOrNull() ?: return null)
        }
    }

    /** The calendar's day for [date] (Feb 29 reads Feb 28's day), 1–365. */
    fun calendarDay(date: LocalDate): Int {
        val md = MonthDay.from(date)
        val safe = if (md.monthValue == 2 && md.dayOfMonth == 29) MonthDay.of(2, 28) else md
        return safe.atYear(2025).dayOfYear
    }

    /** The plan's day for [today]: by the calendar, or counted from the start date (1 on the start day, at most 365). */
    fun dayFor(plan: McheynePlan, today: LocalDate): Int =
        if (plan.calendar) calendarDay(today)
        else (ChronoUnit.DAYS.between(plan.startDate, today) + 1).coerceIn(1, DAYS.toLong()).toInt()

    /** The first day the reader is held to: 1, or (calendar plans started this year) the start date's day. */
    fun firstDay(plan: McheynePlan, today: LocalDate): Int =
        if (plan.calendar && plan.startDate.year == today.year && !plan.startDate.isAfter(today)) calendarDay(plan.startDate) else 1

    fun dayDone(day: Int, readings: Int, read: Set<String>): Boolean = (0 until readings).all { key(day, it) in read }

    fun status(plan: McheynePlan, days: List<McheyneDay>, read: Set<String>, today: LocalDate): McheyneStatus {
        val t = dayFor(plan, today)
        val first = firstDay(plan, today)
        val done = days.map { d -> d.n to dayDone(d.n, d.readings.size, read) }.toMap()
        val doneDays = done.count { it.value }
        val behind = (first until t).count { done[it] == false }
        val firstUnfinished = (first..DAYS).firstOrNull { done[it] == false } ?: (1 until first).firstOrNull { done[it] == false }
        return McheyneStatus(t, doneDays, behind, firstUnfinished, complete = days.isNotEmpty() && doneDays == days.size)
    }
}
