package com.readinghisword.app.plan

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.readinghisword.app.MainActivity
import com.readinghisword.app.R
import com.readinghisword.app.RhwApplication
import com.readinghisword.app.ui.Languages
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/**
 * Reading-plan reminders, the reader's choice of two, neither of which needs a server or a permission beyond
 * notifications:
 *
 * - A local notification at the plan's time (`plan.remind`), off by default. One WorkManager job at a time
 *   (no exact alarms, so it may come a few minutes late); each run posts the notification when there is
 *   something to read and schedules the next. WorkManager keeps the job across reboots. The on/off choice is
 *   this device's own (SharedPreferences), since notification permission is per device.
 * - "Add to calendar": a repeating event through the system calendar app (CalendarContract ACTION_INSERT), as
 *   the website's .ics file does. The calendar app asks the reader to save it; the app reads no calendar.
 */
object PlanReminders {
    private const val PREFS = "plan_reminders"
    private const val ENABLED = "enabled"
    private const val WORK = "plan-reminder"
    const val CHANNEL = "plan_reminders"
    private const val NOTIFICATION_ID = 4

    fun isEnabled(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ENABLED, false)

    fun needsPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    fun setEnabled(context: Context, on: Boolean, plans: Plans) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(ENABLED, on) }
        reschedule(context, plans)
    }

    /** Call after any change to the plans (or their time): schedules the next reminder, or cancels it. */
    fun reschedule(context: Context, plans: Plans, now: LocalDateTime = LocalDateTime.now()) {
        runCatching {
            val wm = WorkManager.getInstance(context)
            val next = if (isEnabled(context)) nextFire(plans, now) else null
            if (next == null) {
                wm.cancelUniqueWork(WORK)
            } else {
                val req = OneTimeWorkRequestBuilder<PlanReminderWorker>()
                    .setInitialDelay(Duration.between(now, next).toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
                    .build()
                wm.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
            }
        }
    }

    /**
     * The next reminder after [now]: every day at the plan's time when M'Cheyne or a daily series plan is running,
     * else once a week (weekly and own-pace plans) on the weekday the series plan started; null with no plan.
     */
    fun nextFire(plans: Plans, now: LocalDateTime): LocalDateTime? {
        if (!plans.any) return null
        val (h, m) = plans.remindTime
        val time = LocalTime.of(h, m)
        val daily = plans.mcheyne != null || plans.series?.cadence == Cadence.Daily
        var day = now.toLocalDate()
        if (!daily) {
            val dow: DayOfWeek = plans.series!!.startDate.dayOfWeek
            day = day.with(TemporalAdjusters.nextOrSame(dow))
            if (!LocalDateTime.of(day, time).isAfter(now)) day = day.plusWeeks(1)
        } else if (!LocalDateTime.of(day, time).isAfter(now)) {
            day = day.plusDays(1)
        }
        return LocalDateTime.of(day, time)
    }

    /** The calendar recurrence (RFC 5545 RRULE), as the website's .ics: daily or weekly, with a count when the plan ends. */
    fun rrule(daily: Boolean, count: Int?): String = "FREQ=" + (if (daily) "DAILY" else "WEEKLY") + (count?.let { ";COUNT=$it" } ?: "")

    /** Opens the system calendar's new-event screen for a repeating 15-minute event; false if no calendar app. */
    fun addToCalendar(context: Context, title: String, description: String, start: LocalDate, plans: Plans, rrule: String): Boolean {
        val (h, m) = plans.remindTime
        val begin = LocalDateTime.of(start, LocalTime.of(h, m)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.Events.DESCRIPTION, description)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 15 * 60_000L)
            .putExtra(CalendarContract.Events.RRULE, rrule)
            .putExtra(CalendarContract.Events.HAS_ALARM, true)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    internal fun notify(context: Context, text: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.plan_reminder_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        if (needsPermission(context)) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_plan)
            .setContentTitle(context.getString(R.string.site_ics_alarm))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        } catch (_: SecurityException) {
            // Permission withdrawn between the check and the post.
        }
    }

    /** What today's reminder says: today's lesson and/or today's M'Cheyne readings; null when nothing is due. */
    internal fun todayText(app: RhwApplication, today: LocalDate): String? {
        val data = app.userData.state.value
        val plans = Plans.parse(data.plan)
        val read = data.read.keys
        val lang = Languages.current(app).code
        val lines = mutableListOf<String>()
        plans.series?.let { p ->
            val series = app.content.series.firstOrNull { it.slug == p.series }
            val st = seriesStatus(app.content.lessonsIn(p.series).map { it.id }, p, read, series?.current ?: false, today)
            st.today?.let { id -> app.content.lesson(id)?.let { lines += it.titleIn(lang) } }
        }
        plans.mcheyne?.let { p ->
            val days = app.content.planFile(Mcheyne.FILE)?.let { Mcheyne.parseDays(it) }.orEmpty()
            val d = days.firstOrNull { it.n == Mcheyne.dayFor(p, today) }
            if (d != null && !Mcheyne.dayDone(d.n, d.readings.size, read)) {
                val names = app.refData.booksFor(lang).associate { it.id to it.name }
                lines += d.readings.mapNotNull { Mcheyne.parseParts(it) }.joinToString(" · ") { Mcheyne.label(it, names) }
            }
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }
}

/** Posts today's plan reminder (when something is due) and schedules the next one. */
class PlanReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as RhwApplication
        if (PlanReminders.isEnabled(app)) {
            runCatching { PlanReminders.todayText(app, LocalDate.now()) }.getOrNull()?.let { PlanReminders.notify(app, it) }
        }
        PlanReminders.reschedule(app, Plans.parse(app.userData.state.value.plan))
        return Result.success()
    }
}
