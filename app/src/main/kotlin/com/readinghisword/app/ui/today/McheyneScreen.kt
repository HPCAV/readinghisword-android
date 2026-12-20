package com.readinghisword.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.plan.Mcheyne
import com.readinghisword.app.plan.McheynePlan
import com.readinghisword.app.plan.PlanReminders
import com.readinghisword.app.plan.Plans
import com.readinghisword.app.ui.bible.rememberBookNames
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.userDataState
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * M'Cheyne's one-year plan: four readings a day (two for the family, two in secret). Each reading opens its
 * chapter in the Bible and has a check box; checks are kept in UserData.read as `mcheyne:<day>/<reading>`.
 */
@Composable
fun McheyneScreen(onBack: () -> Unit, onPassage: (String, Int, Int) -> Unit) {
    val app = rhwApp()
    val user = userDataState()
    val plans = Plans.parse(user.plan)
    val plan = plans.mcheyne
    val days = rememberMcheyneDays()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val checked = user.read.keys
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.site_plan_mcheyne), onBack = onBack)
        if (plan == null) {
            McheyneStart(days.size, today, checked.count { it.startsWith(Mcheyne.KEY_PREFIX) }) { p, keep ->
                scope.launch {
                    if (!keep) checked.filter { it.startsWith(Mcheyne.KEY_PREFIX) }.forEach { app.userData.setRead(it, false) }
                    val json = Plans.parse(app.userData.state.value.plan).withMcheyne(p)
                    app.userData.setPlan(json)
                    PlanReminders.reschedule(context, Plans.parse(json))
                }
            }
            return@Column
        }
        val st = Mcheyne.status(plan, days, checked, today)
        var shown by rememberSaveable(st.today) { mutableIntStateOf(st.today) }
        var confirmEnd by remember { mutableStateOf(false) }
        val names = rememberBookNames()
        ScreenColumn {
            ProgressPanel(stringResource(R.string.site_x_of_yread, st.doneDays, Mcheyne.DAYS), st.doneDays, Mcheyne.DAYS)
            if (st.complete) Text(stringResource(R.string.mcheyne_complete), style = MaterialTheme.typography.titleMedium)
            if (st.behind > 0) {
                Panel {
                    Text(pluralStringResource(R.plurals.mcheyne_behind, st.behind, st.behind), style = MaterialTheme.typography.bodyMedium)
                    st.firstUnfinished?.takeIf { it != shown }?.let { d ->
                        OutlinedButton(onClick = { shown = d }) { Text(stringResource(R.string.mcheyne_go_to_day, d)) }
                    }
                }
            }
            val day = days.firstOrNull { it.n == shown }
            if (day != null) Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { shown = if (shown <= 1) Mcheyne.DAYS else shown - 1 }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.mcheyne_previous_day))
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (shown == st.today) Text(stringResource(R.string.mcheyne_today), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        Text(stringResource(R.string.mcheyne_day, day.n, dayDate(day.date)), style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = { shown = if (shown >= Mcheyne.DAYS) 1 else shown + 1 }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.mcheyne_next_day))
                    }
                }
                val readLabel = stringResource(R.string.site_read_done)
                day.readings.forEachIndexed { i, raw ->
                    val parts = Mcheyne.parseParts(raw) ?: return@forEachIndexed
                    val r = parts.first()
                    val label = Mcheyne.label(parts, names)
                    val key = Mcheyne.key(day.n, i)
                    CheckRow(
                        checked = key in checked,
                        checkLabel = "$readLabel: $label",
                        onCheck = { on -> scope.launch { app.userData.setRead(key, on) } },
                        onOpen = { onPassage(r.book, r.chapter, r.verse) },
                    ) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (shown == st.today && Mcheyne.dayDone(day.n, day.readings.size, checked)) {
                    Text(stringResource(R.string.mcheyne_day_done), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (shown != st.today) TextButton(onClick = { shown = st.today }) { Text(stringResource(R.string.mcheyne_today)) }
            }

            val calTitle = stringResource(R.string.site_plan_mcheyne)
            val calDesc = stringResource(R.string.mcheyne_intro)
            RemindersPanel(plans, noSchedule = false) {
                PlanReminders.addToCalendar(
                    context,
                    title = calTitle,
                    description = calDesc,
                    start = today,
                    plans = plans,
                    rrule = PlanReminders.rrule(daily = true, count = if (plan.calendar) null else Mcheyne.DAYS - st.today + 1),
                )
            }
            OutlinedButton(onClick = { confirmEnd = true }) { Text(stringResource(R.string.site_end_plan)) }
            Text(
                stringResource(R.string.site_plan_foot, stringResource(R.string.site_t_notes)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (confirmEnd) {
            AlertDialog(
                onDismissRequest = { confirmEnd = false },
                text = { Text(stringResource(R.string.mcheyne_end_q)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmEnd = false
                        scope.launch {
                            val json = Plans.parse(app.userData.state.value.plan).withMcheyne(null)
                            app.userData.setPlan(json)
                            PlanReminders.reschedule(context, Plans.parse(json))
                        }
                    }) { Text(stringResource(R.string.site_end_plan)) }
                },
                dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text(stringResource(R.string.site_cancel)) } },
            )
        }
    }
}

/** The plan's printed date ("Jan 1") in the reader's language. */
private fun dayDate(printed: String): String = try {
    val md = java.time.MonthDay.parse(printed, java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.ENGLISH))
    md.atYear(2025).format(java.time.format.DateTimeFormatter.ofPattern("MMMM d", java.util.Locale.getDefault()))
} catch (_: Exception) {
    printed
}

@Composable
private fun McheyneStart(dayCount: Int, today: LocalDate, earlierChecks: Int, onStart: (McheynePlan, Boolean) -> Unit) {
    var calendar by rememberSaveable { mutableStateOf(true) }
    var keep by rememberSaveable { mutableStateOf(true) }
    ScreenColumn {
        Text(stringResource(R.string.mcheyne_intro), style = MaterialTheme.typography.bodyLarge)
        Panel {
            Column(Modifier.selectableGroup()) {
                listOf(
                    true to (stringResource(R.string.mcheyne_follow_calendar) to stringResource(R.string.mcheyne_follow_calendar_hint, Mcheyne.calendarDay(today))),
                    false to (stringResource(R.string.mcheyne_start_today) to stringResource(R.string.mcheyne_start_today_hint)),
                ).forEach { (value, texts) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(calendar == value, role = Role.RadioButton) { calendar = value }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = calendar == value, onClick = null)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(texts.first, style = MaterialTheme.typography.titleMedium)
                            Text(texts.second, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (earlierChecks > 0) {
                Row(
                    Modifier.fillMaxWidth().toggleable(keep, role = Role.Checkbox) { keep = it }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = keep, onCheckedChange = null)
                    Text(stringResource(R.string.mcheyne_keep_checks, earlierChecks), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = dayCount > 0, onClick = { onStart(McheynePlan(today, calendar), keep) }) { Text(stringResource(R.string.site_start_my_plan)) }
        }
    }
}
