package com.readinghisword.app.ui.lessons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.ui.common.EmptyState
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.shareText
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.app.userdata.UserDataStore
import com.readinghisword.core.ref.ParseResult
import com.readinghisword.core.ref.RefParser
import kotlinx.coroutines.launch

/** Lesson reader: the outline as published, with bookmark, read mark, share and the passage in the Bible. */
@Composable
fun LessonScreen(
    id: String,
    onBack: () -> Unit,
    onLesson: (String) -> Unit,
    onPassage: (String, Int, Int) -> Unit,
) {
    val app = rhwApp()
    val context = LocalContext.current
    val resources = LocalResources.current
    val content = app.content
    val user = userDataState()
    val scope = rememberCoroutineScope()
    val lesson = content.lesson(id)
    if (lesson == null) {
        Column(Modifier.fillMaxSize()) {
            RhwTopBar(stringResource(R.string.site_lesson_not_found), onBack = onBack)
            EmptyState(stringResource(R.string.outline_missing))
        }
        return
    }
    LaunchedEffect(id) { app.userData.setLastLesson(id) }
    val html = remember(id) { content.outlineHtml(id) }
    val inSeries = remember(lesson.seriesSlug) { content.lessonsIn(lesson.seriesSlug) }
    val pos = inSeries.indexOfFirst { it.id == id }
    val parser = remember { RefParser(app.refData).apply { setLang("en") } }
    val enBooks = remember { app.refData.booksFor("en") }
    fun parseRef(text: String): ParseResult? {
        parser.parse(text, enBooks).takeIf { it.ok }?.let { return it }
        return text.split(Regex("[;,&]| and ")).firstNotNullOfOrNull { part -> parser.parse(part, enBooks).takeIf { it.ok } }
    }
    val passageRef = remember(lesson.passage) { parseRef(lesson.passage) }
    val key = UserDataStore.lessonKey(id)
    val mark = user.marks[key]
    val isRead = id in user.read

    Column(Modifier.fillMaxSize()) {
        RhwTopBar(
            lesson.passage,
            onBack = onBack,
            subtitle = listOfNotNull(
                lesson.heading.takeIf { it.isNotEmpty() },
                if (pos >= 0) stringResource(R.string.lesson_n_of, pos + 1, inSeries.size) else null,
            ).joinToString(" · "),
        ) {
            val bm = mark?.bookmarked == true
            IconButton(onClick = {
                scope.launch {
                    app.userData.setMark(
                        key,
                        mapOf("t" to "lesson", "lesson" to id, "label" to lesson.title, "href" to "#/app/lesson/$id"),
                        bookmarked = !bm,
                    )
                }
            }) {
                Icon(
                    if (bm) Icons.Filled.Star else Icons.Outlined.Star,
                    contentDescription = stringResource(if (bm) R.string.site_bookmarked else R.string.site_bookmark),
                    tint = if (bm) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = { scope.launch { app.userData.setRead(id, !isRead) } }) {
                Icon(
                    if (isRead) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                    contentDescription = stringResource(if (isRead) R.string.mark_unread else R.string.site_mark_read),
                    tint = if (isRead) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                )
            }
            val shareSubject = resources.getString(R.string.site_share_lesson, lesson.title)
            IconButton(onClick = { shareText(context, shareSubject, shareSubject + "\n" + lesson.url) }) {
                Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.site_share))
            }
        }
        if (html == null) {
            EmptyState(stringResource(R.string.outline_missing), Modifier.weight(1f))
        } else {
            OutlineWebView(
                content = content,
                articleHtml = html,
                lang = "en",
                rtl = false,
                textZoom = 100,
                onVerseLink = { ref -> parseRef(ref)?.let { onPassage(it.id!!, it.c1!!.toInt(), it.v1!!.toInt()) } },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val prev = inSeries.getOrNull(pos - 1)
            val next = inSeries.getOrNull(pos + 1)
            TextButton(onClick = { prev?.let { onLesson(it.id) } }, enabled = prev != null) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                Text(stringResource(R.string.site_prev))
            }
            if (passageRef != null) {
                TextButton(onClick = { onPassage(passageRef.id!!, passageRef.c1!!.toInt(), passageRef.v1!!.toInt()) }) {
                    Text(stringResource(R.string.site_study_passage))
                }
            }
            TextButton(onClick = { next?.let { onLesson(it.id) } }, enabled = next != null) {
                Text(stringResource(R.string.site_next))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
        }
    }
}
