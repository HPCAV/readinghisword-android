package com.readinghisword.app.ui

import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import com.readinghisword.app.plan.Cadence
import com.readinghisword.app.plan.Mcheyne
import com.readinghisword.app.plan.Plans
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class PlanTest : UiTestBase() {
    @Test
    fun startASeriesPlanAndSeeTodaysLesson() {
        launch()
        node(str(R.string.site_start_plan)).performClick()
        waitForText(str(R.string.site_plan_intro))
        shot("plan_01_setup")
        // Defaults as on the website: the first series, its first unread lesson, one lesson a week.
        val series = app.content.series.first { app.content.lessonsIn(it.slug).isNotEmpty() }
        val first = app.content.lessonsIn(series.slug).first()
        node(str(R.string.site_start_my_plan)).performScrollTo().performClick()
        waitForText(str(R.string.site_todays_lesson))
        waitForText(first.passage)
        shot("plan_02_today")

        val plan = app.userData.state.value.plan as JsonObject
        assertEquals(series.slug, plan["series"]!!.jsonPrimitive.content)
        assertEquals(first.id, plan["start"]!!.jsonPrimitive.content)
        assertEquals("weekly", plan["cadence"]!!.jsonPrimitive.content)
        assertEquals(LocalDate.now().toString(), plan["startDate"]!!.jsonPrimitive.content)
        assertEquals("06:00", plan["remind"]!!.jsonPrimitive.content)

        // Mark it read: the plan is on schedule, with the next lesson a week out.
        node(str(R.string.site_mark_read)).performScrollTo().performClick()
        waitForText(str(R.string.site_on_schedule))
        assertTrue(first.id in app.userData.state.value.read)

        // Today shows the plan's card.
        back()
        waitForText(str(R.string.site_x_of_yread, 1, app.content.lessonsIn(series.slug).size), substring = true)
        assertEquals(Cadence.Weekly, Plans.parse(app.userData.state.value.plan).series?.cadence)
    }

    @Test
    fun mcheyneShowsTodaysFourReadings() {
        launch()
        node(str(R.string.site_plan_mcheyne)).performClick()
        waitForText(str(R.string.mcheyne_follow_calendar))
        node(str(R.string.site_start_my_plan)).performScrollTo().performClick()
        val day = Mcheyne.calendarDay(LocalDate.now())
        val days = Mcheyne.parseDays(app.content.planFile(Mcheyne.FILE)!!)
        val names = app.refData.booksFor("en").associate { it.id to it.name }
        waitForText(str(R.string.mcheyne_today))
        days.first { it.n == day }.readings.forEach { raw ->
            waitForText(Mcheyne.label(Mcheyne.parseParts(raw)!!, names))
        }
        shot("plan_03_mcheyne")
        // Check the first reading: it's stored under mcheyne:<day>/0.
        val first = Mcheyne.label(Mcheyne.parseParts(days.first { it.n == day }.readings[0])!!, names)
        compose.onAllNodes(descStartsWith(str(R.string.site_read_done) + ": " + first)).onFirst().performClick()
        compose.waitForIdle()
        assertTrue(Mcheyne.key(day, 0) in app.userData.state.value.read)
        back()
        waitForText(str(R.string.site_x_of_yread, 1, 4))
    }
}
