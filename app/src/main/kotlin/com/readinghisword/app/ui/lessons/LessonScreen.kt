package com.readinghisword.app.ui.lessons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.readinghisword.app.R
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.bible.ChapterScreen
import com.readinghisword.app.ui.common.EmptyState
import com.readinghisword.app.ui.common.ReadingSizeButton
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.readingSizePercent
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.shareText
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.app.userdata.UserDataStore
import com.readinghisword.core.ref.ParseResult
import com.readinghisword.core.ref.RefParser
import kotlinx.coroutines.launch

/**
 * Lesson reader: the outline as published, with bookmark, read mark, share and the passage in the Bible.
 * On expanded windows (tablets, Chromebooks: 840dp and wider) the passage sits beside the outline, and verse
 * links and "Study the passage" change that pane instead of leaving the lesson. In another interface language it
 * shows the translated outline (with the site's AI-translation note and the English original a tap away) once that
 * language's outlines are on the device, else the English one.
 */
@Composable
fun LessonScreen(
    id: String,
    onBack: () -> Unit,
    onLesson: (String) -> Unit,
    onPassage: (String, Int, Int) -> Unit,
    onBookPicker: (String) -> Unit = {},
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
    val lang = remember { Languages.current(context) }
    // The translated outline when its pack is on the device (outlines-<lang>), with the English original a tap away.
    val outline = remember(id, lang.code) { content.outline(id, lang.code) }
    var showEnglish by rememberSaveable(id) { mutableStateOf(false) }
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
    val textZoom = readingSizePercent()
    val twoPane = currentWindowAdaptiveInfo().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    // The passage pane's place, "book/chapter/verse"; it starts at the lesson's passage.
    var pane by rememberSaveable(id) { mutableStateOf(passageRef?.let { "${it.id}/${it.c1!!.toInt()}/${it.v1!!.toInt()}" }) }
    val showPassage: (String, Int, Int) -> Unit = if (twoPane) { b, c, v -> pane = "$b/$c/$v" } else onPassage

    val lessonPane: @Composable (Modifier) -> Unit = { paneModifier ->
        Column(paneModifier) {
            RhwTopBar(
                lesson.passageIn(lang.code),
                onBack = onBack,
                subtitle = listOfNotNull(
                    lesson.headingIn(lang.code).takeIf { it.isNotEmpty() },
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
                val shareSubject = stringResource(R.string.site_share_lesson, lesson.title)
                IconButton(onClick = { shareText(context, shareSubject, shareSubject + "\n" + lesson.url) }) {
                    Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.site_share))
                }
                ReadingSizeButton()
            }
            if (outline == null) {
                EmptyState(stringResource(R.string.outline_missing), Modifier.weight(1f))
            } else {
                val english = showEnglish && outline.english != null
                if (outline.translated) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.site_dick_tr_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { showEnglish = !showEnglish }) {
                            Text(stringResource(if (english) R.string.outline_show_translation else R.string.outline_show_original))
                        }
                    }
                }
                OutlineWebView(
                    content = content,
                    articleHtml = if (english) outline.english!! else outline.html,
                    lang = if (english) "en" else outline.lang,
                    rtl = !english && outline.translated && lang.rtl,
                    textZoom = textZoom,
                    onVerseLink = { ref -> parseRef(ref)?.let { showPassage(it.id!!, it.c1!!.toInt(), it.v1!!.toInt()) } },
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
                    TextButton(onClick = { showPassage(passageRef.id!!, passageRef.c1!!.toInt(), passageRef.v1!!.toInt()) }) {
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

    if (!twoPane) {
        lessonPane(Modifier.fillMaxSize())
        return
    }
    val passageTitle = stringResource(R.string.site_passage)
    Row(Modifier.fillMaxSize()) {
        lessonPane(Modifier.weight(1f).fillMaxHeight())
        VerticalDivider()
        val at = pane?.split("/")
        Box(Modifier.weight(1f).fillMaxHeight().semantics { paneTitle = passageTitle }) {
            if (at == null || at.size != 3) {
                EmptyState(stringResource(R.string.passage_pane_empty))
            } else {
                // A fresh reader for each place, so it scrolls to the verse like the Bible screen does.
                key(pane) {
                    ChapterScreen(
                        bookId = at[0],
                        chapter = at[1].toIntOrNull() ?: 1,
                        verse = at[2].toIntOrNull() ?: 0,
                        onBack = null,
                        onChapter = { b, c -> pane = "$b/$c/0" },
                        onBookPicker = onBookPicker,
                    )
                }
            }
        }
    }
}
