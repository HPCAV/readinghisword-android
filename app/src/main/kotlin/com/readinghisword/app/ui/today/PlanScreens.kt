package com.readinghisword.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.content.Lesson
import com.readinghisword.app.plan.Cadence
import com.readinghisword.app.plan.PlanReminders
import com.readinghisword.app.plan.Plans
import com.readinghisword.app.plan.SeriesPlan
import com.readinghisword.app.plan.seriesStatus
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.bible.READING_WIDTH
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.app.ui.lessons.formatDate
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
internal fun ScreenColumn(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = READING_WIDTH)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/**
 * The series reading plan (the website's #/app/today): progress, today's lesson (or caught up / complete / on
 * schedule), every lesson with its date, reminders, change and end. With no plan, the setup form.
 */
@Composable
fun SeriesPlanScreen(
    onBack: () -> Unit,
    onChange: () -> Unit,
    onLesson: (String) -> Unit,
    onPassage: (String, Int, Int) -> Unit,
    onMcheyne: () -> Unit,
) {
    val app = rhwApp()
    val content = app.content
    val user = userDataState()
    val plans = Plans.parse(user.plan)
    val plan = plans.series
    val series = plan?.let { p -> content.series.firstOrNull { it.slug == p.series } }
    if (plan == null || series == null) {
        PlanSetupScreen(preSeries = null, onBack = onBack, onDone = {})
        return
    }
    val context = LocalContext.current
    val lang = remember { Languages.current(context).code }
    val scope = rememberCoroutineScope()
    val lessons = remember(plan.series) { content.lessonsIn(plan.series) }
    val byId = remember(lessons) { lessons.associateBy { it.id } }
    val today = LocalDate.now()
    val st = seriesStatus(lessons.map { it.id }, plan, user.read.keys, series.current, today)
    var confirmEnd by remember { mutableStateOf(false) }
    val pace = stringResource(
        when (plan.cadence) {
            Cadence.Daily -> R.string.site_pace_daily
            Cadence.Weekly -> R.string.site_pace_weekly
            Cadence.Self -> R.string.site_pace_self
        },
    )
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(
            stringResource(R.string.site_reading_plan),
            onBack = onBack,
            subtitle = series.title + " · " + pace + " · " + stringResource(R.string.site_started_x, formatDate(plan.startDate.toString())),
        )
        ScreenColumn {
            ProgressPanel(stringResource(R.string.site_x_of_yread, st.read, st.total), st.read, st.total)

            val todayLesson = st.today?.let { byId[it] }
            when {
                todayLesson != null -> Panel {
                    Text(stringResource(R.string.site_todays_lesson), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(todayLesson.passageIn(lang), style = MaterialTheme.typography.headlineSmall)
                    todayLesson.headingIn(lang).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    if (st.behind > 0) {
                        Text(
                            stringResource(if (st.behind == 1) R.string.site_behind1 else R.string.site_behind_n, st.behind),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { onLesson(todayLesson.id) }) { Text(stringResource(R.string.site_read_outline_btn)) }
                        val ref = remember(todayLesson.id) { passageOf(app, todayLesson) }
                        if (ref != null) OutlinedButton(onClick = { onPassage(ref.first, ref.second, ref.third) }) { Text(stringResource(R.string.site_study_passage)) }
                        OutlinedButton(onClick = { scope.launch { app.userData.setRead(todayLesson.id, true) } }) { Text(stringResource(R.string.site_mark_read)) }
                    }
                }
                st.complete -> Panel {
                    Text(stringResource(R.string.site_plan_complete), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(stringResource(R.string.site_finished_x, series.title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.site_choose_next), style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = onChange) { Text(stringResource(R.string.site_choose_new_plan)) }
                }
                st.caughtUp -> Panel {
                    Text(stringResource(R.string.site_all_caught_up), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(stringResource(R.string.site_read_every), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.site_still_written_long, series.title), style = MaterialTheme.typography.bodyLarge)
                }
                st.next != null -> Panel {
                    val next = byId[st.next]
                    Text(stringResource(R.string.site_on_schedule), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(stringResource(R.string.site_next_x, next?.passageIn(lang).orEmpty()), style = MaterialTheme.typography.headlineSmall)
                    st.nextDate?.let { Text(stringResource(R.string.site_due_x, formatDate(it.toString())), style = MaterialTheme.typography.bodyLarge) }
                    OutlinedButton(onClick = { onLesson(st.next) }) { Text(stringResource(R.string.site_read_ahead)) }
                }
            }

            val calTitle = stringResource(R.string.site_ics_summary)
            RemindersPanel(plans, noSchedule = plan.cadence == Cadence.Self && plans.mcheyne == null) {
                val start = if (st.today != null || st.nextDate == null) today else st.nextDate
                PlanReminders.addToCalendar(
                    context,
                    title = calTitle,
                    description = series.title,
                    start = start,
                    plans = plans,
                    rrule = PlanReminders.rrule(plan.cadence == Cadence.Daily, if (series.current) null else (st.total - st.read).coerceAtLeast(1)),
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = onChange) { Text(stringResource(R.string.site_change_plan)) }
                OutlinedButton(onClick = { confirmEnd = true }) { Text(stringResource(R.string.site_end_plan)) }
            }

            SectionTitle(stringResource(R.string.site_all_in_plan))
            val readLabel = stringResource(R.string.site_read_done)
            Panel {
                st.list.forEachIndexed { i, id ->
                    val l = byId[id] ?: return@forEachIndexed
                    val isRead = id in user.read
                    CheckRow(
                        checked = isRead,
                        checkLabel = readLabel + ": " + l.passageIn(lang),
                        onCheck = { on -> scope.launch { app.userData.setRead(id, on) } },
                        onOpen = { onLesson(id) },
                    ) {
                        Text(
                            l.passageIn(lang),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (id == st.today) FontWeight.Bold else null,
                            color = if (id == st.today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        l.headingIn(lang).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        st.dateFor(i)?.let { Text(formatDate(it.toString()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }

            TextButton(onClick = onMcheyne) { Text(stringResource(R.string.site_plan_mcheyne)) }
            Text(
                stringResource(R.string.site_plan_foot, stringResource(R.string.site_t_notes)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            text = { Text(stringResource(R.string.site_end_plan_q)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEnd = false
                    scope.launch {
                        val json = Plans.parse(app.userData.state.value.plan).withSeries(null)
                        app.userData.setPlan(json)
                        PlanReminders.reschedule(context, Plans.parse(json))
                    }
                }) { Text(stringResource(R.string.site_end_plan)) }
            },
            dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text(stringResource(R.string.site_cancel)) } },
        )
    }
}

/** The lesson's passage (book id, chapter, verse) for "Study the passage", if it parses. */
private fun passageOf(app: com.readinghisword.app.RhwApplication, l: Lesson): Triple<String, Int, Int>? = runCatching {
    val parser = com.readinghisword.core.ref.RefParser(app.refData).apply { setLang("en") }
    val books = app.refData.booksFor("en")
    val r = parser.parse(l.passage, books).takeIf { it.ok }
        ?: l.passage.split(Regex("[;,&]| and ")).firstNotNullOfOrNull { part -> parser.parse(part, books).takeIf { it.ok } }
    r?.let { Triple(it.id!!, it.c1!!.toInt(), it.v1?.toInt() ?: 0) }
}.getOrNull()

/**
 * Start or change the series plan (the website's planSetup): series, first lesson (the first unread one, or the
 * plan's own when the series is unchanged), pace. The plan starts today; the reminder time carries over.
 */
@Composable
fun PlanSetupScreen(preSeries: String?, onBack: () -> Unit, onDone: () -> Unit) {
    val app = rhwApp()
    val content = app.content
    val user = userDataState()
    val plans = Plans.parse(user.plan)
    val old = plans.series
    val context = LocalContext.current
    val lang = remember { Languages.current(context).code }
    val scope = rememberCoroutineScope()
    val allSeries = remember { content.series.filter { content.lessonsIn(it.slug).isNotEmpty() } }
    val initialSeries = preSeries?.takeIf { s -> allSeries.any { it.slug == s } }
        ?: old?.series?.takeIf { s -> allSeries.any { it.slug == s } }
        ?: allSeries.firstOrNull()?.slug
    var seriesSlug by rememberSaveable { mutableStateOf(initialSeries) }
    var startId by rememberSaveable { mutableStateOf<String?>(null) }
    var cadence by rememberSaveable { mutableStateOf(old?.cadence ?: Cadence.Weekly) }
    var pick by remember { mutableStateOf<String?>(null) }   // "series" | "start"
    val lessons = remember(seriesSlug) { seriesSlug?.let { content.lessonsIn(it) }.orEmpty() }
    val defaultStart = if (old != null && old.series == seriesSlug && lessons.any { it.id == old.start }) old.start
    else (lessons.firstOrNull { it.id !in user.read } ?: lessons.firstOrNull())?.id
    val start = lessons.firstOrNull { it.id == startId } ?: lessons.firstOrNull { it.id == defaultStart }
    val series = allSeries.firstOrNull { it.slug == seriesSlug }

    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(if (old != null) R.string.site_change_your_plan else R.string.site_start_plan), onBack = onBack)
        ScreenColumn {
            Text(stringResource(R.string.site_plan_intro), style = MaterialTheme.typography.bodyLarge)
            Panel {
                Text(stringResource(R.string.site_series_lbl), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                OutlinedButton(onClick = { pick = "series" }, modifier = Modifier.fillMaxWidth()) {
                    Text(series?.let { seriesLabel(it.order, it.title, lessonsCount = content.lessonsIn(it.slug).size) }.orEmpty(), modifier = Modifier.fillMaxWidth())
                }
                Text(stringResource(R.string.site_start_with), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                OutlinedButton(onClick = { pick = "start" }, modifier = Modifier.fillMaxWidth()) {
                    Text(start?.let { lessonLabel(it, lang) }.orEmpty(), modifier = Modifier.fillMaxWidth())
                }
            }
            Panel {
                Text(stringResource(R.string.site_pace), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                Column(Modifier.selectableGroup()) {
                    listOf(
                        Triple(Cadence.Daily, R.string.site_daily, R.string.site_pace_daily),
                        Triple(Cadence.Weekly, R.string.site_weekly, R.string.site_pace_weekly),
                        Triple(Cadence.Self, R.string.site_my_pace, R.string.site_pace_self_long),
                    ).forEach { (c, name, hint) ->
                        Row(
                            Modifier.fillMaxWidth().selectable(cadence == c, role = Role.RadioButton) { cadence = c }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = cadence == c, onClick = null)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(stringResource(name), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = series != null && start != null,
                    onClick = {
                        val s = series ?: return@Button
                        val st = start ?: return@Button
                        scope.launch {
                            val p = SeriesPlan(s.slug, st.id, cadence, LocalDate.now(), System.currentTimeMillis())
                            val json = Plans.parse(app.userData.state.value.plan).withSeries(p)
                            app.userData.setPlan(json)
                            PlanReminders.reschedule(context, Plans.parse(json))
                            onDone()
                        }
                    },
                ) { Text(stringResource(if (old != null) R.string.site_save_plan else R.string.site_start_my_plan)) }
                if (old != null) OutlinedButton(onClick = onBack) { Text(stringResource(R.string.site_cancel)) }
            }
        }
    }

    when (pick) {
        "series" -> ChoiceDialog(
            title = stringResource(R.string.plan_choose_series),
            items = allSeries.map { it.slug to seriesLabel(it.order, it.title, content.lessonsIn(it.slug).size) },
            selected = seriesSlug,
            onPick = { seriesSlug = it; startId = null; pick = null },
            onDismiss = { pick = null },
        )
        "start" -> ChoiceDialog(
            title = stringResource(R.string.plan_choose_start),
            items = lessons.map { it.id to lessonLabel(it, lang) },
            selected = start?.id,
            onPick = { startId = it; pick = null },
            onDismiss = { pick = null },
        )
    }
}

private fun seriesLabel(order: Int, title: String, lessonsCount: Int) = (if (order in 1..899) "$order. " else "") + "$title ($lessonsCount)"

private fun lessonLabel(l: Lesson, lang: String) =
    formatDate(l.date) + " · " + l.passageIn(lang) + l.headingIn(lang).let { if (it.isNotEmpty()) " — $it" else "" }

@Composable
private fun ChoiceDialog(title: String, items: List<Pair<String, String>>, selected: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = items.indexOfFirst { it.first == selected }.coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp).selectableGroup(), state = state) {
                items(items, key = { it.first }) { (id, label) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(id == selected, role = Role.RadioButton) { onPick(id) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = id == selected, onClick = null)
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.site_cancel)) } },
    )
}
