package com.readinghisword.app.ui.lessons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.content.Lesson
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.ref.RefParser

/** Lessons tab: the search box, then every series (site order), newest-written series marked. */
@Composable
fun LessonsHomeScreen(onSeries: (String) -> Unit, onLesson: (String) -> Unit, onPassage: (String, Int, Int) -> Unit) {
    val app = rhwApp()
    val content = app.content
    // A lessons-index update (the daily feed check) shows here without leaving the screen.
    val generation by ContentEvents.generation.collectAsState()
    val user = userDataState()
    var query by rememberSaveable { mutableStateOf("") }
    val parser = remember { RefParser(app.refData).apply { setLang("en") } }
    val enBooks = remember { app.refData.booksFor("en") }
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.site_lessons))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.site_close)) }
            },
            placeholder = { Text(stringResource(R.string.site_search_ph)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        val q = query.trim()
        if (q.isEmpty()) {
            val allSeries = remember(generation) { content.series }
            LazyColumn(Modifier.fillMaxSize()) {
                items(allSeries, key = { it.slug }) { s ->
                    val inSeries = remember(s.slug, generation) { content.lessonsIn(s.slug) }
                    val read = inSeries.count { it.id in user.read }
                    Column(
                        Modifier.fillMaxWidth().clickable { onSeries(s.slug) }.padding(horizontal = 20.dp, vertical = 14.dp),
                    ) {
                        Text(s.title, style = MaterialTheme.typography.titleLarge)
                        val n = stringResource(if (inSeries.size == 1) R.string.site_n_lesson else R.string.site_n_lessons, inSeries.size)
                        val extra = buildList {
                            if (read > 0) add(stringResource(R.string.site_n_read, read))
                            if (s.current) add(stringResource(R.string.site_still_written))
                        }
                        Text((listOf(n) + extra).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
            }
        } else {
            val ref = remember(q) { parser.parse(q, enBooks).takeIf { it.ok } }
            val hits = remember(q) {
                val words = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
                content.lessons.filter { l ->
                    val hay = (l.passage + " " + l.heading + " " + l.seriesTitle).lowercase()
                    words.all { it in hay }
                } + (ref?.let { r -> content.lessons.filter { l -> l.passage.startsWith(r.name ?: "\u0000") && !(l.passage + " " + l.heading).lowercase().contains(q.lowercase()) } } ?: emptyList())
            }.distinctBy { it.id }.sortedBy { it.date }
            LazyColumn(Modifier.fillMaxSize()) {
                if (ref != null) {
                    item {
                        Text(
                            stringResource(R.string.open_in_bible, ref.label ?: ""),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().clickable {
                                onPassage(ref.id!!, ref.c1!!.toInt(), (ref.v1 ?: 0L).toInt())
                            }.padding(20.dp),
                        )
                        HorizontalDivider()
                    }
                }
                if (hits.isEmpty() && ref == null) item { Text(stringResource(R.string.site_no_match), Modifier.padding(20.dp)) }
                items(hits, key = { it.id }) { l -> LessonRow(l, read = l.id in user.read, index = null, onClick = { onLesson(l.id) }) }
            }
        }
    }
}

@Composable
fun SeriesScreen(slug: String, onBack: () -> Unit, onLesson: (String) -> Unit, onStartPlan: ((String) -> Unit)? = null) {
    val content = rhwApp().content
    val user = userDataState()
    val generation by ContentEvents.generation.collectAsState()
    val series = content.series.firstOrNull { it.slug == slug }
    val lessons = remember(slug, generation) { content.lessonsIn(slug) }
    val firstUnread = lessons.indexOfFirst { it.id !in user.read }.coerceAtLeast(0)
    val listState = rememberLazyListState()
    LaunchedEffect(slug) { if (firstUnread > 2) listState.scrollToItem(firstUnread - 1) }
    Column(Modifier.fillMaxSize()) {
        val readCount = lessons.count { it.id in user.read }
        RhwTopBar(
            series?.title ?: stringResource(R.string.site_series_not_found),
            onBack = onBack,
            subtitle = stringResource(if (lessons.size == 1) R.string.site_n_lesson else R.string.site_n_lessons, lessons.size) +
                (if (readCount > 0) " · " + stringResource(R.string.site_n_read, readCount) else ""),
        )
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            if (onStartPlan != null && lessons.isNotEmpty()) item(key = "plan") {
                androidx.compose.material3.OutlinedButton(onClick = { onStartPlan(slug) }, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.site_start_plan))
                }
            }
            itemsIndexed(lessons, key = { _, l -> l.id }) { i, l -> LessonRow(l, read = l.id in user.read, index = i + 1, onClick = { onLesson(l.id) }) }
        }
    }
}

@Composable
fun LessonRow(l: Lesson, read: Boolean, index: Int?, onClick: () -> Unit) {
    val readLabel = stringResource(R.string.site_read_done)
    val context = LocalContext.current
    val lang = remember { Languages.current(context).code }
    val passage = l.passageIn(lang)
    val heading = l.headingIn(lang)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { if (read) contentDescription = l.titleIn(lang) + ", " + readLabel },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(passage, style = MaterialTheme.typography.titleMedium)
            if (heading.isNotEmpty()) Text(heading, style = MaterialTheme.typography.bodyLarge)
            Text(
                listOfNotNull(index?.let { "$it" }, formatDate(l.date), l.seriesTitle.takeIf { index == null }).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (read) {
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(22.dp))
        }
    }
    HorizontalDivider()
}

/** "2025-10-12" → the reader's locale's medium date ("Oct 12, 2025"). */
fun formatDate(iso: String): String = try {
    java.time.LocalDate.parse(iso).format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))
} catch (_: Exception) {
    iso
}

@Suppress("unused")
private val spacing = Arrangement.spacedBy(8.dp)
