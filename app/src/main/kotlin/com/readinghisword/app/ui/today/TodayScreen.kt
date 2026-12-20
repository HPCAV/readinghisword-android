package com.readinghisword.app.ui.today

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import android.net.Uri
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.bible.READING_WIDTH
import com.readinghisword.app.ui.bible.rememberBookNames
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.app.ui.lessons.formatDate
import com.readinghisword.app.plan.Mcheyne
import com.readinghisword.app.plan.PlanReminders
import com.readinghisword.app.plan.Plans
import androidx.compose.runtime.LaunchedEffect
import com.readinghisword.app.plan.seriesStatus
import java.time.LocalDate

/**
 * Today: the reading plans (today's lesson, today's M'Cheyne readings, or a way to start one), where the reader
 * left off, the newest outline and the series being taught now. A newer beta, when there is one, comes first.
 */
@Composable
fun TodayScreen(
    onLesson: (String) -> Unit,
    onChapter: (String, Int) -> Unit,
    onSeries: (String) -> Unit,
    onPlan: () -> Unit = {},
    onMcheyne: () -> Unit = {},
) {
    val app = rhwApp()
    val content = app.content
    val user = userDataState()
    val names = rememberBookNames()
    val context = LocalContext.current
    val lang = remember { Languages.current(context).code }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = READING_WIDTH)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.site_brand), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })

        val beta by app.betaUpdates.available.collectAsState()
        beta?.let { u ->
            Card(eyebrow = stringResource(R.string.beta_update_title), title = stringResource(R.string.beta_update_version, u.versionName), body = stringResource(R.string.beta_update_body)) {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.url)))
            }
        }

        PlanCards(onPlan = onPlan, onMcheyne = onMcheyne)

        val last = user.lastLesson?.let { content.lesson(it) }
        val lastBible = user.lastBible?.split(" ")?.takeIf { it.size == 2 }
        if (last != null || lastBible != null) {
            Text(stringResource(R.string.continue_reading), style = MaterialTheme.typography.titleMedium)
            if (last != null) Card(eyebrow = last.seriesTitle, title = last.passageIn(lang), body = last.headingIn(lang)) { onLesson(last.id) }
            if (lastBible != null) {
                val (bookId, c) = lastBible
                Card(eyebrow = stringResource(R.string.bible), title = "${names[bookId] ?: bookId} $c", body = null) { onChapter(bookId, c.toIntOrNull() ?: 1) }
            }
        }

        content.newestLesson()?.let { l ->
            Text(stringResource(R.string.newest_lesson), style = MaterialTheme.typography.titleMedium)
            Card(eyebrow = formatDate(l.date) + " · " + l.seriesTitle, title = l.passageIn(lang), body = l.headingIn(lang)) { onLesson(l.id) }
        }

        content.series.firstOrNull { it.current }?.let { s ->
            Text(stringResource(R.string.current_series), style = MaterialTheme.typography.titleMedium)
            val n = content.lessonsIn(s.slug)
            val read = n.count { it.id in user.read }
            Card(
                eyebrow = stringResource(R.string.site_n_lessons, n.size) + (if (read > 0) " · " + stringResource(R.string.site_n_read, read) else ""),
                title = s.title,
                body = null,
            ) { onSeries(s.slug) }
        }

        Text(stringResource(R.string.site_psalm), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp))
        Text(stringResource(R.string.site_psalm_cite), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Card(eyebrow: String, title: String, body: String?, onClick: () -> Unit) = PlanCard(eyebrow, title, body, onClick)

/** The plan cards: the series plan's lesson for today and M'Cheyne's readings, or invitations to start one. */
@Composable
private fun PlanCards(onPlan: () -> Unit, onMcheyne: () -> Unit) {
    val app = rhwApp()
    val content = app.content
    val user = userDataState()
    val context = LocalContext.current
    val lang = remember { Languages.current(context).code }
    val plans = Plans.parse(user.plan)
    // However the plan changed (here, an import, another screen), the next reminder follows it.
    LaunchedEffect(user.plan) { if (PlanReminders.isEnabled(context)) PlanReminders.reschedule(context, plans) }
    val today = LocalDate.now()
    val sp = plans.series
    val series = sp?.let { p -> content.series.firstOrNull { it.slug == p.series } }
    if (sp != null && series != null) {
        val st = seriesStatus(content.lessonsIn(sp.series).map { it.id }, sp, user.read.keys, series.current, today)
        val t = st.today?.let { content.lesson(it) }
        val next = st.next?.let { content.lesson(it) }
        val title = when {
            t != null -> t.passageIn(lang)
            st.complete -> stringResource(R.string.site_plan_complete)
            st.caughtUp -> stringResource(R.string.site_all_caught_up)
            next != null -> stringResource(R.string.site_next_x, next.passageIn(lang))
            else -> stringResource(R.string.site_on_schedule)
        }
        Card(
            eyebrow = stringResource(if (t != null) R.string.site_todays_lesson else R.string.site_reading_plan),
            title = title,
            body = series.title + " · " + stringResource(R.string.site_x_of_yread, st.read, st.total),
            onClick = onPlan,
        )
    } else {
        Card(eyebrow = stringResource(R.string.site_reading_plan), title = stringResource(R.string.site_start_plan), body = stringResource(R.string.plan_cta_body), onClick = onPlan)
    }
    val mp = plans.mcheyne
    if (mp != null) {
        val days = rememberMcheyneDays()
        val names = rememberBookNames()
        val n = Mcheyne.dayFor(mp, today)
        days.firstOrNull { it.n == n }?.let { d ->
            val done = d.readings.indices.count { Mcheyne.key(d.n, it) in user.read }
            Card(
                eyebrow = stringResource(R.string.site_plan_mcheyne),
                title = d.readings.mapNotNull { Mcheyne.parseParts(it) }.joinToString(" · ") { Mcheyne.label(it, names) },
                body = stringResource(R.string.site_x_of_yread, done, d.readings.size),
                onClick = onMcheyne,
            )
        }
    } else if (sp == null) {
        Card(eyebrow = stringResource(R.string.site_reading_plan), title = stringResource(R.string.site_plan_mcheyne), body = stringResource(R.string.mcheyne_intro), onClick = onMcheyne)
    }
}
