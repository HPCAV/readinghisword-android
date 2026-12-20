package com.readinghisword.app.ui.study.passage

import android.graphics.BitmapFactory
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.readinghisword.app.R
import com.readinghisword.app.content.study.CommItem
import com.readinghisword.app.content.study.DickPick
import com.readinghisword.app.content.study.DickSection
import com.readinghisword.app.content.study.PassageExtras
import com.readinghisword.app.content.study.PassageFiles
import com.readinghisword.app.content.study.PassageRepository
import com.readinghisword.app.content.study.PassageStudy
import com.readinghisword.app.content.study.RefTarget
import com.readinghisword.app.content.study.StudyLinks
import com.readinghisword.app.content.study.StudyRefs
import com.readinghisword.app.ui.bible.READING_WIDTH
import com.readinghisword.app.ui.bible.rememberBookNames
import com.readinghisword.app.ui.common.EmptyState
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.readingSizePercent
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.ref.RefParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The passage tools' tabs, in the order the screen shows them. */
enum class PassageTab(val label: Int) {
    Commentary(R.string.site_commentary),
    CrossRefs(R.string.site_tab_xref),
    Dick(R.string.passage_tab_dick),
    Dictionary(R.string.passage_tab_dict),
    Topics(R.string.passage_tab_topics),
    Pictures(R.string.passage_tab_images),
}

/**
 * Study helps for a passage (docs/kit/06-UI-SPEC.md, Bible): commentaries, cross-references, Dick Clark on this
 * passage, dictionaries, Nave's topics with the harmony of the Gospels, and teaching pictures. [verse] 0 is the
 * whole chapter. Verse links in the notes open the Bible screen ([onPassage]); a missing pack offers its download.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PassageStudyScreen(
    bookId: String,
    chapter: Int,
    verse: Int,
    onBack: () -> Unit,
    onPassage: (String, Int, Int) -> Unit,
    onLesson: (String) -> Unit,
    initialTab: PassageTab = PassageTab.Commentary,
) {
    val app = rhwApp()
    val context = LocalContext.current
    val repo = remember { PassageRepository.get(context, app.content) }
    val book = app.content.book(bookId)
    val names = rememberBookNames()
    val bookName = names[bookId] ?: book?.name ?: bookId
    val generation by ContentEvents.generation.collectAsState()
    var v by rememberSaveable(bookId, chapter) { mutableIntStateOf(verse) }
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var dictOpen by rememberSaveable(bookId, chapter) { mutableStateOf<String?>(null) }   // "slug|src|base"
    var topicOpen by rememberSaveable(bookId, chapter) { mutableStateOf<String?>(null) }
    val parser = remember { RefParser(app.refData).apply { setLang("en") } }
    val enBooks = remember { app.refData.booksFor("en") }
    val go by rememberUpdatedState(onPassage)
    val onLink: (String) -> Unit = { tag ->
        if (tag.startsWith("d:")) {
            val (slug, src) = tag.substring(2).split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            val prev = dictOpen?.split('|')
            val s = src.ifEmpty { prev?.getOrNull(1) ?: PassageExtras.EASTON }
            dictOpen = "$slug|$s|" + (if (s == PassageExtras.EASTON) slug else prev?.getOrNull(2).orEmpty())
            tab = PassageTab.Dictionary
        } else {
            StudyLinks.target(tag) { text ->
                parser.parse(text, enBooks).takeIf { it.ok }?.let { RefTarget(it.id!!, it.c1!!.toInt(), it.v1!!.toInt()) }
            }?.let { t -> go(t.book, t.chapter, t.verse) }
        }
    }
    val slug = book?.slug ?: ""
    val studyCh by produceState<Any?>(LOADING, slug, chapter, generation) {
        value = withContext(Dispatchers.IO) { repo.chapter(slug, chapter) }
    }
    val verseCount = remember(bookId, chapter, studyCh) {
        (studyCh as? com.readinghisword.app.content.study.PassageChapter)?.verses?.maxOfOrNull { it.v }
            ?: app.content.chapter("kjv", bookId, chapter)?.maxOfOrNull { it.first } ?: 0
    }
    val place = if (v > 0) "$bookName $chapter:$v" else "$bookName $chapter"

    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.passage_study_x, place), onBack = onBack)
        if (book == null) {
            EmptyState(stringResource(R.string.chapter_missing))
            return@Column
        }
        // Verse picker: the whole chapter, then each verse.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(selected = v == 0, onClick = { v = 0 }, label = { Text(stringResource(R.string.passage_chapter)) })
            for (n in 1..verseCount) FilterChip(selected = v == n, onClick = { v = n; dictOpen = null; topicOpen = null }, label = { Text("$n") })
        }
        PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 8.dp) {
            PassageTab.entries.forEach { t ->
                Tab(selected = tab == t, onClick = { tab = t }, text = { Text(stringResource(t.label)) })
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .widthIn(max = READING_WIDTH).align(Alignment.CenterHorizontally).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val ch = studyCh as? com.readinghisword.app.content.study.PassageChapter
            when (tab) {
                PassageTab.Commentary, PassageTab.CrossRefs -> when {
                    studyCh === LOADING -> Text(stringResource(R.string.site_loading))
                    ch == null && !repo.hasStudy(slug) -> PackPrompt(
                        repo, PassageFiles.studyPack(slug),
                        stringResource(R.string.passage_needs_study, bookName),
                        { size -> if (size != null) stringResource(R.string.passage_download_study, bookName, size) else stringResource(R.string.passage_download_study_nosize, bookName) },
                    )
                    ch == null -> Text(stringResource(R.string.site_data_err))
                    tab == PassageTab.Commentary -> CommentaryTab(repo, ch, book.testament, bookName, chapter, v, onLink)
                    else -> CrossRefsTab(ch, v, chapter, bookName, names, onPassage)
                }
                PassageTab.Dick -> DickTab(repo, slug, bookName, chapter, v, generation, onLink, onLesson)
                PassageTab.Dictionary -> if (!repo.hasDict()) PackPrompt(
                    repo, PassageFiles.DICT, stringResource(R.string.passage_needs_dict),
                    { size -> if (size != null) stringResource(R.string.passage_download_dict, size) else stringResource(R.string.passage_download_dict_nosize) },
                ) else DictionaryTab(repo, slug, chapter, v, dictOpen, generation, { dictOpen = it }, onLink)
                PassageTab.Topics -> if (!repo.hasTopics()) PackPrompt(
                    repo, PassageFiles.TOPICS, stringResource(R.string.passage_needs_topics),
                    { size -> if (size != null) stringResource(R.string.passage_download_topics, size) else stringResource(R.string.passage_download_topics_nosize) },
                ) else TopicsTab(repo, bookId, slug, chapter, v, topicOpen, generation, names, { topicOpen = it }, onLink)
                PassageTab.Pictures -> if (!repo.hasImages(slug)) PackPrompt(
                    repo, PassageFiles.imagesPack(slug), stringResource(R.string.passage_needs_images, bookName),
                    { size -> if (size != null) stringResource(R.string.passage_download_images, bookName, size) else stringResource(R.string.passage_download_images_nosize, bookName) },
                ) else PicturesTab(repo, slug, chapter, v, generation)
            }
        }
    }
}

private val LOADING = Any()

@Composable
private fun studyText(html: String, onLink: (String) -> Unit): AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    val link by rememberUpdatedState(onLink)
    return remember(html, color) { PassageHtml.annotate(html, color) { link(it) } }
}

@Composable
private fun HtmlBlock(html: String, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
    val scale = readingSizePercent() / 100f
    Text(
        studyText(html, onLink),
        style = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale) },
        modifier = modifier,
    )
}

@Composable
private fun RefHeading(text: String, current: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun License(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A pack that isn't on the device: what it holds, and one action that queues it through the content engine. */
@Composable
fun PackPrompt(repo: PassageRepository, pack: String, why: String, action: @Composable (String?) -> String) {
    val context = LocalContext.current
    val app = rhwApp()
    val size = remember(pack) { repo.files.size(pack)?.let { Formatter.formatShortFileSize(context, it) } }
    val work by app.contentEngine.work.collectAsState(initial = emptyList())
    val w = work.lastOrNull { it.id == pack }
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(why, style = MaterialTheme.typography.bodyLarge)
            when {
                w != null && w.state == WorkInfo.State.RUNNING -> {
                    val pct = if (w.total > 0) (w.done * 100 / w.total).toInt() else 0
                    Text(stringResource(R.string.passage_downloading, pct))
                    LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
                }
                w != null && (w.state == WorkInfo.State.ENQUEUED || w.state == WorkInfo.State.BLOCKED) -> Note(stringResource(R.string.passage_queued))
                else -> {
                    if (w != null && w.state == WorkInfo.State.FAILED) Note(stringResource(R.string.passage_download_failed))
                    Button(onClick = { repo.files.queue(pack) }) { Text(action(size)) }
                }
            }
        }
    }
}

// ---- Commentary ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentaryTab(
    repo: PassageRepository,
    ch: com.readinghisword.app.content.study.PassageChapter,
    testament: String,
    bookName: String,
    chapter: Int,
    v: Int,
    onLink: (String) -> Unit,
) {
    val context = LocalContext.current
    val uiLang = remember { com.readinghisword.app.ui.Languages.current(context).code }
    val here = remember(ch) { PassageStudy.commentariesHere(repo.commentaries, ch, testament, uiLang) }
    if (here.isEmpty()) {
        Note(stringResource(R.string.site_no_comm_for, "$bookName $chapter"))
        return
    }
    var cid by rememberSaveable { mutableStateOf(here.first().id) }
    val info = here.firstOrNull { it.id == cid } ?: here.first()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        here.forEach { c -> FilterChip(selected = c.id == info.id, onClick = { cid = c.id }, label = { Text(c.name) }) }
    }
    var whole by rememberSaveable { mutableStateOf(false) }
    if (v > 0) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !whole, onClick = { whole = false }, label = { Text(stringResource(R.string.passage_this_verse)) })
            FilterChip(selected = whole, onClick = { whole = true }, label = { Text(stringResource(R.string.site_whole_chapter)) })
        }
    }
    if (v > 0 && !whole) {
        val note = remember(ch, info.id, v) { PassageStudy.commFor(ch, info.id, v) }
        if (note == null) {
            Note(stringResource(R.string.site_no_comment_on, info.name, "$bookName $chapter:$v"))
        } else {
            val label = if (note.intro) stringResource(R.string.site_intro_to, "$bookName $chapter")
            else stringResource(R.string.site_on_x, "$bookName " + note.range.replace("-", "–"))
            RefHeading(if (note.covers) label else label + " · " + stringResource(R.string.site_nearest_comm), current = true)
            HtmlBlock(note.html, onLink)
        }
    } else {
        Note(stringResource(R.string.site_comm_on_all, info.name, "$bookName $chapter"))
        val items = remember(ch, info.id) { PassageStudy.commList(ch, info.id) }
        val cur = remember(items, v) { PassageStudy.currentItems(items, chapter, v) }
        if (items.isEmpty()) Note(stringResource(R.string.site_no_notes_here))
        items.forEach { it ->
            val label = when (it.kind) {
                CommItem.Kind.PROLOGUE -> stringResource(R.string.site_intro_to, bookName)
                CommItem.Kind.INTRO -> stringResource(R.string.site_intro_to, "$bookName $chapter")
                CommItem.Kind.VERSE -> stringResource(R.string.site_on_x, "$bookName " + it.range.replace("-", "–"))
            }
            val isCur = it in cur
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (isCur) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface)
                    .padding(if (isCur) 8.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                RefHeading(label, current = isCur)
                HtmlBlock(it.html, onLink)
            }
        }
    }
    if (info.license.isNotEmpty()) License(info.name + " · " + info.license)
}

// ---- Cross-references ----

@Composable
private fun CrossRefsTab(
    ch: com.readinghisword.app.content.study.PassageChapter,
    v: Int,
    chapter: Int,
    bookName: String,
    names: Map<String, String>,
    onPassage: (String, Int, Int) -> Unit,
) {
    if (v <= 0) {
        Note(stringResource(R.string.passage_pick_verse))
        return
    }
    val app = rhwApp()
    val list = remember(ch, v) { PassageStudy.crossRefs(ch.verse(v)) }
    RefHeading(stringResource(R.string.site_xref_for, "$bookName $chapter:$v"))
    if (list.isEmpty()) {
        Note(stringResource(R.string.site_no_xref))
        return
    }
    var shown by rememberSaveable(v) { mutableIntStateOf(30) }
    // Each reference's first verse in the KJV (bundled), read off the main thread, a book at a time.
    val texts by produceState(emptyMap<String, String>(), list, shown) {
        value = withContext(Dispatchers.IO) {
            list.take(shown).mapNotNull { x -> StudyRefs.parseDataR(x.r)?.let { x.r to it } }.sortedBy { it.second.book }.mapNotNull { (r, t) ->
                app.content.chapter("kjv", t.book, t.chapter)?.firstOrNull { it.first == maxOf(t.verse, 1) }?.second?.let { r to it }
            }.toMap()
        }
    }
    list.take(shown).forEach { x ->
        val t = StudyRefs.parseDataR(x.r) ?: return@forEach
        val label = StudyRefs.label(x.r) { id -> names[id] ?: id }
        val text = texts[x.r]
        Surface(
            onClick = { onPassage(t.book, t.chapter, t.verse) },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    if (x.votes > 0) Text(stringResource(R.string.site_n_votes, x.votes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (x.keyword.isNotEmpty()) Text("“${x.keyword}”", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
            }
        }
    }
    if (list.size > shown) TextButton(onClick = { shown += 30 }) { Text(stringResource(R.string.site_show_more, minOf(30, list.size - shown))) }
    License("Treasury of Scripture Knowledge (public domain) · OpenBible.info (CC BY)")
}

// ---- Dick Clark on this passage ----

@Composable
private fun DickTab(
    repo: PassageRepository,
    slug: String,
    bookName: String,
    chapter: Int,
    v: Int,
    generation: Long,
    onLink: (String) -> Unit,
    onLesson: (String) -> Unit,
) {
    val context = LocalContext.current
    val lang = remember { com.readinghisword.app.ui.Languages.current(context).code }
    val data by produceState<com.readinghisword.app.content.study.DickOnChapter?>(null, slug, chapter, generation) {
        value = withContext(Dispatchers.IO) { repo.dickOn(slug, chapter, lang) }
    }
    val d = data
    if (d == null) {
        Text(stringResource(R.string.site_loading))
        return
    }
    if (d.lessons.isEmpty()) {
        Note(stringResource(R.string.site_dick_none_ch))
        return
    }
    var whole by rememberSaveable { mutableStateOf(false) }
    if (v > 0) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !whole, onClick = { whole = false }, label = { Text(stringResource(R.string.passage_this_verse)) })
            FilterChip(selected = whole, onClick = { whole = true }, label = { Text(stringResource(R.string.site_all_his_notes, "$bookName $chapter")) })
        }
    }
    if (v > 0 && !whole) {
        val pick = remember(d, v) { DickClark_pick(d.here, chapter, v) }
        val how = when (pick.how) {
            DickPick.How.NEAREST -> " · " + stringResource(R.string.site_nearest_prec)
            DickPick.How.FIRST -> " · " + stringResource(R.string.site_first_section)
            else -> ""
        }
        Note(stringResource(R.string.site_dick_on, "$bookName $chapter:$v") + how)
        pick.list.forEach { DickSectionView(it, bookName, true, onLink, onLesson) }
    } else {
        Note(stringResource(R.string.site_dick_all, "$bookName $chapter"))
        val cur = remember(d, v) { if (v > 0) DickClark_pick(d.here, chapter, v).list.toSet() else emptySet() }
        d.here.forEach { DickSectionView(it, bookName, it in cur, onLink, onLesson) }
    }
    d.parallel.forEach { (l, secs) ->
        HorizontalDivider()
        val where = secs.map { "${it.ref.book.name} ${it.ref.c1}" }.distinct().joinToString(", ")
        RefHeading(stringResource(R.string.site_from_parallel, where))
        Note(stringResource(R.string.site_lesson_of, fmtDate(l.date), l.passage))
        secs.forEach { DickSectionView(it, it.ref.book.name, false, onLink, onLesson) }
    }
    val tr = (d.here + d.parallel.flatMap { it.second }).any { it.translated }
    License("Dick Clark · " + stringResource(R.string.site_pd_cc0) + if (tr) " · " + stringResource(R.string.site_dick_tr_note) else "")
}

private fun DickClark_pick(all: List<DickSection>, c: Int, v: Int) = com.readinghisword.app.content.study.DickClark.pick(all, c, v)

private fun fmtDate(d: String): String = runCatching { LocalDate.parse(d).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) }.getOrDefault(d)

@Composable
private fun DickSectionView(s: DickSection, bookName: String, current: Boolean, onLink: (String) -> Unit, onLesson: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (current) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface)
            .padding(if (current) 8.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RefHeading(s.ref.label(bookName), current)
        HtmlBlock(s.html, onLink)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.site_from_lesson, fmtDate(s.lesson.date), s.lesson.passage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onLesson(s.lesson.id) }) { Text(stringResource(R.string.passage_open_lesson)) }
        }
    }
}

// ---- Dictionary ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictionaryTab(
    repo: PassageRepository,
    slug: String,
    chapter: Int,
    v: Int,
    open: String?,
    generation: Long,
    setOpen: (String?) -> Unit,
    onLink: (String) -> Unit,
) {
    if (open != null) {
        val (eSlug, src, base) = open.split('|').let { Triple(it[0], it.getOrElse(1) { PassageExtras.EASTON }, it.getOrElse(2) { "" }) }
        val entry by produceState<Any?>(LOADING, open, generation) { value = withContext(Dispatchers.IO) { repo.dictEntry(eSlug, src) } }
        val alts by produceState(emptyMap<String, String>(), base, generation) {
            value = if (base.isEmpty()) emptyMap() else withContext(Dispatchers.IO) { repo.dictAliases(base) }
        }
        TextButton(onClick = { setOpen(null) }) { Text("← " + stringResource(R.string.passage_all_words)) }
        val e = entry as? com.readinghisword.app.content.study.DictEntry
        when {
            entry === LOADING -> Text(stringResource(R.string.site_loading))
            e == null -> Note(stringResource(R.string.site_data_err))
            else -> {
                Text(e.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                val choices = linkedMapOf(PassageExtras.EASTON to base.ifEmpty { null }).apply { putAll(alts) }.filterValues { it != null }
                if (choices.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        choices.forEach { (k, s) ->
                            FilterChip(
                                selected = k == src,
                                onClick = { setOpen("$s|$k|$base") },
                                label = { Text(PassageExtras.DICT_NAMES.getValue(k).substringBefore(" (").replace("’s Bible Dictionary", "").replace("International Standard Bible Encyclopedia", "ISBE")) },
                            )
                        }
                    }
                }
                HtmlBlock(e.html, onLink)
                License((PassageExtras.DICT_NAMES[src] ?: src) + " · " + stringResource(R.string.passage_public_domain))
            }
        }
        return
    }
    if (v <= 0) {
        Note(stringResource(R.string.passage_pick_verse))
        return
    }
    val words by produceState(emptyList<com.readinghisword.app.content.study.DictLink>(), slug, chapter, v, generation) {
        value = withContext(Dispatchers.IO) { repo.dictLinks(slug, chapter, v) }
    }
    if (words.isEmpty()) {
        Note(stringResource(R.string.passage_no_dict_words))
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        words.forEach { w -> AssistChip(onClick = { setOpen("${w.slug}|${PassageExtras.EASTON}|${w.slug}") }, label = { Text(w.word) }) }
    }
}

// ---- Topics and the harmony ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopicsTab(
    repo: PassageRepository,
    bookId: String,
    slug: String,
    chapter: Int,
    v: Int,
    open: String?,
    generation: Long,
    names: Map<String, String>,
    setOpen: (String?) -> Unit,
    onLink: (String) -> Unit,
) {
    if (open != null) {
        val topic by produceState<Any?>(LOADING, open, generation) { value = withContext(Dispatchers.IO) { repo.topic(open) } }
        TextButton(onClick = { setOpen(null) }) { Text("← " + stringResource(R.string.passage_all_topics)) }
        val t = topic as? com.readinghisword.app.content.study.Topic
        when {
            topic === LOADING -> Text(stringResource(R.string.site_loading))
            t == null -> Note(stringResource(R.string.site_data_err))
            else -> {
                Text(t.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                t.items.forEach { it ->
                    val html = buildString {
                        if (it.label.isNotEmpty()) append("<b>").append(escape(it.label)).append("</b> ")
                        append(it.refs.joinToString(", ") { r -> "<a class=\"ref\" data-r=\"${escape(r)}\">${escape(StudyRefs.label(r) { id -> names[id] ?: id })}</a>" })
                    }
                    HtmlBlock(html, onLink, Modifier.padding(start = if (it.sub) 16.dp else 0.dp))
                }
                if (t.see.isNotEmpty()) {
                    Text(stringResource(R.string.site_topic_see), style = MaterialTheme.typography.titleSmall)
                    val seeNames = remember(t) { t.see.map { it to repo.topicName(it) } }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        seeNames.forEach { (s, n) -> AssistChip(onClick = { setOpen(s) }, label = { Text(n) }) }
                    }
                }
                License(stringResource(R.string.passage_nave_license))
            }
        }
        return
    }
    if (v <= 0) {
        Note(stringResource(R.string.passage_pick_verse))
        return
    }
    val topics by produceState(emptyList<Pair<String, String>>(), slug, chapter, v, generation) {
        value = withContext(Dispatchers.IO) { repo.topicsOn(slug, chapter, v) }
    }
    val harmony by produceState<com.readinghisword.app.content.study.HarmonyHit?>(null, bookId, chapter, v, generation) {
        value = withContext(Dispatchers.IO) { repo.harmony(bookId, chapter, v) }
    }
    harmony?.let { h ->
        Text(stringResource(R.string.site_harmony_label), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.passage_harmony_section, h.n, h.title), style = MaterialTheme.typography.bodyLarge)
        if (h.parallels.isNotEmpty()) {
            val html = escape(stringResource(R.string.site_harmony_par)) + " " +
                h.parallels.joinToString("; ") { r -> "<a class=\"ref\" data-r=\"${escape(r)}\">${escape(StudyRefs.label(r) { id -> names[id] ?: id })}</a>" }
            HtmlBlock(html, onLink)
        }
        HorizontalDivider()
    }
    Text(stringResource(R.string.site_topics_label), style = MaterialTheme.typography.titleSmall)
    if (topics.isEmpty()) Note(stringResource(R.string.passage_no_topics))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        topics.forEach { (s, n) -> AssistChip(onClick = { setOpen(s) }, label = { Text(n) }) }
    }
}

private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

// ---- Teaching pictures ----

@Composable
private fun PicturesTab(repo: PassageRepository, slug: String, chapter: Int, v: Int, generation: Long) {
    val list by produceState(emptyList<com.readinghisword.app.content.study.StudyImage>(), slug, chapter, v, generation) {
        value = withContext(Dispatchers.IO) { repo.images(slug, chapter, v) }
    }
    if (list.isEmpty()) {
        Note(stringResource(R.string.passage_no_images))
        return
    }
    list.forEach { img ->
        val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, img.thumb, generation) {
            value = withContext(Dispatchers.IO) {
                repo.imageBytes(slug, img.thumb)?.let { b -> runCatching { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            bmp?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.width(120.dp).height(84.dp).clip(RoundedCornerShape(6.dp))) }
            Text(img.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
    }
}
