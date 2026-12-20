package com.readinghisword.app.plan

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Plan math as pure functions: the same answers as the website's planStatus (study/pwa.js). */
class PlanStatusTest {
    private val lessons = (1..10).map { "L$it" }
    private val start = LocalDate.of(2026, 12, 1)
    private fun plan(cadence: Cadence, from: String = "L1") = SeriesPlan("s", from, cadence, start, 0)

    @Test
    fun dailyOnTheFirstDayHasTheFirstLesson() {
        val st = seriesStatus(lessons, plan(Cadence.Daily), emptySet(), seriesCurrent = false, today = start)
        assertEquals(10, st.total)
        assertEquals(1, st.due)
        assertEquals("L1", st.today)
        assertEquals(0, st.behind)
        assertEquals(start.plusDays(3), st.dateFor(3))
    }

    @Test
    fun dailyBehindCountsMissedLessonsButNotToday() {
        val st = seriesStatus(lessons, plan(Cadence.Daily), setOf("L1"), false, start.plusDays(4))
        assertEquals(5, st.due)
        assertEquals("L2", st.today)
        assertEquals(3, st.behind)   // L2..L5 unread; today's (L2) isn't counted
        assertEquals(1, st.read)
        assertEquals(10, st.percent)
    }

    @Test
    fun dailyAheadOfScheduleShowsTheNextDate() {
        val st = seriesStatus(lessons, plan(Cadence.Daily), setOf("L1", "L2", "L3"), false, start.plusDays(1))
        assertNull(st.today)
        assertEquals("L4", st.next)
        assertEquals(start.plusDays(3), st.nextDate)
        assertFalse(st.complete)
        assertFalse(st.caughtUp)
    }

    @Test
    fun weeklyStepsSevenDays() {
        val p = plan(Cadence.Weekly)
        assertEquals(1, seriesStatus(lessons, p, emptySet(), false, start.plusDays(6)).due)
        val st = seriesStatus(lessons, p, setOf("L1"), false, start.plusDays(7))
        assertEquals(2, st.due)
        assertEquals("L2", st.today)
        assertEquals(start.plusDays(14), st.dateFor(2))
        // Read this week's lesson: ahead until next week.
        val ahead = seriesStatus(lessons, p, setOf("L1", "L2"), false, start.plusDays(8))
        assertNull(ahead.today)
        assertEquals(start.plusDays(14), ahead.nextDate)
    }

    @Test
    fun selfPaceAlwaysHasTheNextUnreadAndNoDates() {
        val st = seriesStatus(lessons, plan(Cadence.Self), setOf("L1", "L2"), false, start)
        assertEquals(10, st.due)
        assertEquals("L3", st.today)
        assertEquals(0, st.behind)   // no schedule, so never "behind" (the site would say 7)
        assertNull(st.dateFor(4))
    }

    @Test
    fun startLessonCutsTheList() {
        val st = seriesStatus(lessons, plan(Cadence.Daily, from = "L7"), setOf("L1"), false, start)
        assertEquals(listOf("L7", "L8", "L9", "L10"), st.list)
        assertEquals(0, st.read)
        assertEquals("L7", st.today)
    }

    @Test
    fun allReadIsCompleteOrCaughtUp() {
        val read = lessons.toSet()
        val done = seriesStatus(lessons, plan(Cadence.Weekly), read, seriesCurrent = false, today = start.plusDays(100))
        assertTrue(done.complete)
        assertFalse(done.caughtUp)
        assertNull(done.today)
        assertEquals(100, done.percent)
        val current = seriesStatus(lessons, plan(Cadence.Weekly), read, seriesCurrent = true, today = start.plusDays(100))
        assertTrue(current.caughtUp)
        assertFalse(current.complete)
    }

    @Test
    fun beforeTheStartDateNothingIsLate() {
        val st = seriesStatus(lessons, plan(Cadence.Daily), emptySet(), false, start.minusDays(3))
        assertEquals(1, st.due)
        assertEquals(0, st.behind)
    }

    @Test
    fun planObjectKeepsTheWebsiteShape() {
        val site = Json.parseToJsonElement("""{"series":"genesis","start":"gen-1","cadence":"daily","startDate":"2026-12-01","remind":"07:30","created":1764547200000}""")
        val p = Plans.parse(site)
        assertEquals(SeriesPlan("genesis", "gen-1", Cadence.Daily, start, 1764547200000), p.series)
        assertEquals(7 to 30, p.remindTime)
        assertNull(p.mcheyne)

        // Adding M'Cheyne keeps every site field; ending the series keeps M'Cheyne and the time.
        val both = Plans.parse(p.withMcheyne(McheynePlan(start, calendar = true)))
        assertEquals(p.series, both.series)
        assertEquals(McheynePlan(start, true), both.mcheyne)
        val o = both.raw
        listOf("series", "start", "cadence", "startDate", "remind", "created").forEach { assertTrue(it, it in o) }
        val onlyMc = both.withSeries(null) as JsonObject
        assertFalse("series" in onlyMc)
        assertEquals("07:30", onlyMc["remind"]!!.jsonPrimitive.content)
        assertEquals("2026-12-01", onlyMc["mcheyne"]!!.jsonObject["startDate"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, Plans.parse(onlyMc).withMcheyne(null))

        // A new series plan is written as the site writes it.
        val fresh = Plans.parse(JsonNull).withSeries(SeriesPlan("acts", "acts-1", Cadence.Self, start, 5)) as JsonObject
        assertEquals("self", fresh["cadence"]!!.jsonPrimitive.content)
        assertEquals("06:00", fresh["remind"]!!.jsonPrimitive.content)
        assertEquals("2026-12-01", fresh["startDate"]!!.jsonPrimitive.content)
    }

    @Test
    fun readingsParse() {
        assertEquals(PlanReading("Gen", 1, 0, 1, 0), Mcheyne.parseReading("Gen.1"))
        assertEquals(PlanReading("Gen", 9, 0, 10, 0), Mcheyne.parseReading("Gen.9-10"))
        assertEquals(PlanReading("Luk", 1, 1, 1, 38), Mcheyne.parseReading("Luk.1.1-38"))
        assertEquals(PlanReading("Exo", 11, 1, 12, 21), Mcheyne.parseReading("Exo.11.1-12.21"))
        assertEquals("11:1–12:21", Mcheyne.parseReading("Exo.11.1-12.21")!!.label)
        assertEquals("9–10", Mcheyne.parseReading("Gen.9-10")!!.label)
        val jer = Mcheyne.parseParts("Jer.36,Jer.45")!!
        assertEquals(listOf(PlanReading("Jer", 36, 0, 36, 0), PlanReading("Jer", 45, 0, 45, 0)), jer)
        assertEquals("Jeremiah 36, 45", Mcheyne.label(jer, mapOf("Jer" to "Jeremiah")))
        assertEquals("Ruth 1; Mark 2", Mcheyne.label(Mcheyne.parseParts("Rut.1,Mrk.2")!!, mapOf("Rut" to "Ruth", "Mrk" to "Mark")))
        assertNull(Mcheyne.parseParts("Jer.36,x"))
        assertNull(Mcheyne.parseReading("Gen"))
        assertNull(Mcheyne.parseReading("Gen.x"))
    }

    @Test
    fun mcheyneDays() {
        assertEquals(1, Mcheyne.calendarDay(LocalDate.of(2027, 1, 1)))
        assertEquals(59, Mcheyne.calendarDay(LocalDate.of(2028, 2, 29)))   // Feb 29 reads Feb 28
        assertEquals(60, Mcheyne.calendarDay(LocalDate.of(2028, 3, 1)))
        assertEquals(365, Mcheyne.calendarDay(LocalDate.of(2028, 12, 31)))
        val own = McheynePlan(start, calendar = false)
        assertEquals(1, Mcheyne.dayFor(own, start))
        assertEquals(11, Mcheyne.dayFor(own, start.plusDays(10)))
        assertEquals(365, Mcheyne.dayFor(own, start.plusDays(900)))
        assertEquals(Mcheyne.calendarDay(start.plusDays(10)), Mcheyne.dayFor(McheynePlan(start, true), start.plusDays(10)))
    }

    @Test
    fun mcheyneStatus() {
        val days = (1..365).map { McheyneDay(it, "", listOf("Gen.1", "Mat.1", "Ezr.1", "Act.1")) }
        val p = McheynePlan(start, calendar = false)
        val day1 = (0..3).map { Mcheyne.key(1, it) }.toSet()
        val st = Mcheyne.status(p, days, day1 + Mcheyne.key(2, 0), start.plusDays(3))
        assertEquals(4, st.today)
        assertEquals(1, st.doneDays)
        assertEquals(2, st.behind)          // days 2 and 3
        assertEquals(2, st.firstUnfinished)
        assertFalse(st.complete)
        val all = days.flatMap { d -> (0..3).map { Mcheyne.key(d.n, it) } }.toSet()
        assertTrue(Mcheyne.status(p, days, all, start.plusDays(400)).complete)
        // Calendar plans hold the reader only from the day they started.
        val cal = McheynePlan(LocalDate.of(2026, 12, 18), calendar = true)
        val cs = Mcheyne.status(cal, days, emptySet(), LocalDate.of(2026, 12, 20))
        assertEquals(Mcheyne.calendarDay(LocalDate.of(2026, 12, 20)), cs.today)
        assertEquals(2, cs.behind)
        assertEquals("mcheyne:32/0", Mcheyne.key(32, 0))
    }

    @Test
    fun remindersFollowThePace() {
        val now = LocalDateTime.of(2026, 12, 20, 7, 0)   // a Sunday
        assertNull(PlanReminders.nextFire(Plans.parse(JsonNull), now))
        val daily = Plans.parse(Plans.parse(JsonNull).withSeries(SeriesPlan("s", "a", Cadence.Daily, start, 0)))
        assertEquals(LocalDateTime.of(2026, 12, 21, 6, 0), PlanReminders.nextFire(daily, now))
        assertEquals(LocalDateTime.of(2026, 12, 20, 6, 0), PlanReminders.nextFire(daily, now.withHour(5)))
        // Weekly: on the weekday the plan started (Dec 1, 2026 is a Tuesday).
        val weekly = Plans.parse(Plans.parse(JsonNull).withSeries(SeriesPlan("s", "a", Cadence.Weekly, start, 0)))
        assertEquals(LocalDateTime.of(2026, 12, 22, 6, 0), PlanReminders.nextFire(weekly, now))
        // M'Cheyne makes it daily.
        val mc = Plans.parse(weekly.withMcheyne(McheynePlan(start, true)))
        assertEquals(LocalDateTime.of(2026, 12, 21, 6, 0), PlanReminders.nextFire(mc, now))
        assertEquals("FREQ=WEEKLY;COUNT=3", PlanReminders.rrule(false, 3))
        assertEquals("FREQ=DAILY", PlanReminders.rrule(true, null))
    }
}
