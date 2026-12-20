package com.readinghisword.app.ui.today

import android.Manifest
import android.app.TimePickerDialog
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.plan.Mcheyne
import com.readinghisword.app.plan.McheyneDay
import com.readinghisword.app.plan.PlanReminders
import com.readinghisword.app.plan.Plans
import com.readinghisword.app.ui.common.rhwApp
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** A tappable card: small colored eyebrow, title, optional body (Today and the plan screens). */
@Composable
internal fun PlanCard(eyebrow: String, title: String, body: String?, onClick: (() -> Unit)?) {
    val inner: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(eyebrow, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (!body.isNullOrEmpty()) Text(body, style = MaterialTheme.typography.bodyLarge)
        }
    }
    val shape = RoundedCornerShape(12.dp)
    val color = MaterialTheme.colorScheme.surfaceContainer
    if (onClick != null) Surface(onClick = onClick, shape = shape, color = color, modifier = Modifier.fillMaxWidth()) { inner() }
    else Surface(shape = shape, color = color, modifier = Modifier.fillMaxWidth()) { inner() }
}

/** A plain card holding other things (buttons, lists). */
@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

/** "x of y read" with the percentage and a bar. */
@Composable
internal fun ProgressPanel(label: String, read: Int, total: Int) {
    Panel {
        val pct = if (total == 0) 0 else Math.round(read * 100f / total)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("$pct%", style = MaterialTheme.typography.titleMedium)
        }
        val desc = stringResource(R.string.site_plan_progress)
        LinearProgressIndicator(
            progress = { if (total == 0) 0f else read.toFloat() / total },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = desc },
        )
    }
}

/** M'Cheyne's days from the plans pack (bundled; a downloaded update replaces it). */
@Composable
internal fun rememberMcheyneDays(): List<McheyneDay> {
    val app = rhwApp()
    return remember { app.content.planFile(Mcheyne.FILE)?.let { runCatching { Mcheyne.parseDays(it) }.getOrNull() }.orEmpty() }
}


/** The reminder time as the reader's clock shows it (6:00 AM or 06:00). */
@Composable
internal fun reminderTimeText(plans: Plans): String {
    val (h, m) = plans.remindTime
    return LocalTime.of(h, m).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
}

/**
 * Reminders, the reader's choice: a repeating event in the system calendar ([onCalendar] opens it), or a local
 * notification at the plan's time (off until the reader turns it on; Android 13+ asks for permission then).
 */
@Composable
internal fun RemindersPanel(plans: Plans, noSchedule: Boolean, onCalendar: () -> Boolean) {
    val app = rhwApp()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(PlanReminders.isEnabled(context)) }
    var denied by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) {
            enabled = true
            PlanReminders.setEnabled(context, true, plans)
        }
    }
    val time = reminderTimeText(plans)
    val noCalendar = stringResource(R.string.plan_no_calendar)
    Panel {
        SectionTitle(stringResource(R.string.site_reminders))
        Text(stringResource(R.string.site_rem_intro), style = MaterialTheme.typography.bodyMedium)
        if (noSchedule) Text(stringResource(R.string.site_rem_no_schedule), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val changeTime = stringResource(R.string.plan_change_time)
            OutlinedButton(
                onClick = {
                    val (h, m) = plans.remindTime
                    TimePickerDialog(context, { _, nh, nm ->
                        scope.launch {
                            val json = Plans.parse(app.userData.state.value.plan).withRemind(Plans.formatTime(nh, nm))
                            app.userData.setPlan(json)
                            PlanReminders.reschedule(context, Plans.parse(json))
                        }
                    }, h, m, DateFormat.is24HourFormat(context)).show()
                },
                modifier = Modifier.semantics { contentDescription = "$changeTime: $time" },
            ) { Text(stringResource(R.string.site_time) + ": " + time) }
            OutlinedButton(onClick = { if (!onCalendar()) Toast.makeText(context, noCalendar, Toast.LENGTH_LONG).show() }) {
                Text(stringResource(R.string.site_add_cal))
            }
        }
        Row(
            Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) { on ->
                if (on && PlanReminders.needsPermission(context)) {
                    askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    enabled = on
                    denied = false
                    PlanReminders.setEnabled(context, on, plans)
                }
            }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.plan_notify), style = MaterialTheme.typography.bodyLarge)
                val daily = plans.mcheyne != null || plans.series?.cadence == com.readinghisword.app.plan.Cadence.Daily
                val hint = if (daily) stringResource(R.string.plan_notify_daily, time) else stringResource(
                    R.string.plan_notify_weekly,
                    plans.series!!.startDate.dayOfWeek.getDisplayName(TextStyle.FULL, LocalConfiguration.current.locales[0]),
                    time,
                )
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = enabled, onCheckedChange = null)
        }
        if (denied) Text(stringResource(R.string.plan_notify_denied), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** A row with a checkbox at the start that toggles [checked], and a tappable label that opens the item. */
@Composable
internal fun CheckRow(
    checked: Boolean,
    checkLabel: String,
    onCheck: (Boolean) -> Unit,
    onOpen: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(
            checked = checked,
            onCheckedChange = onCheck,
            modifier = Modifier.semantics { contentDescription = checkLabel },
        )
        Column(Modifier.weight(1f).clickable(onClick = onOpen).padding(vertical = 8.dp, horizontal = 4.dp), content = content)
    }
}
