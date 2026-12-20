package com.readinghisword.app.ui.today

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import android.net.Uri
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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

/** Today: where the reader left off, the newest outline and the series being taught now. */
@Composable
fun TodayScreen(onLesson: (String) -> Unit, onChapter: (String, Int) -> Unit, onSeries: (String) -> Unit) {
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
private fun Card(eyebrow: String, title: String, body: String?, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(eyebrow, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (!body.isNullOrEmpty()) Text(body, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
