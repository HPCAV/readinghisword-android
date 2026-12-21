package com.readinghisword.app.ui.bible

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.readinghisword.app.R
import com.readinghisword.app.content.BibleBook
import com.readinghisword.app.content.BibleInfo
import com.readinghisword.app.settings.MAX_BIBLE_VERSIONS
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.common.EmptyState
import com.readinghisword.app.ui.common.ReadingSizeButton
import com.readinghisword.app.ui.common.readingSizePercent
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.shareText
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.app.ui.study.word.InterlinearChip
import com.readinghisword.app.ui.study.word.InterlinearHeader
import com.readinghisword.app.ui.study.word.VerseInterlinear
import com.readinghisword.app.ui.study.word.WordStudySheet
import com.readinghisword.app.ui.study.word.WordTarget
import com.readinghisword.app.ui.study.word.rememberInterlinear
import com.readinghisword.app.ui.theme.isAppInDarkTheme
import com.readinghisword.app.userdata.UserDataStore
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.ref.RefParser
import kotlinx.coroutines.launch

/** The widest a column of reading text gets (tablets, Chromebooks). */
val READING_WIDTH = 760.dp

/** Highlight colors from the site (study-pwa.css .mk-*), with darker equivalents for dark mode. */
fun highlightColor(name: String, dark: Boolean): Color? = when (name) {
    "yellow" -> if (dark) Color(0xFF5C4F1A) else Color(0xFFF8E7A6)
    "green" -> if (dark) Color(0xFF2F4A24) else Color(0xFFD8EBC6)
    "blue" -> if (dark) Color(0xFF233D57) else Color(0xFFD3E3F3)
    "rose" -> if (dark) Color(0xFF55292E) else Color(0xFFF4D4D4)
    else -> null
}

@Composable
private fun colorLabel(name: String) = stringResource(
    when (name) {
        "yellow" -> R.string.site_col_yellow
        "green" -> R.string.site_col_green
        "blue" -> R.string.site_col_blue
        "rose" -> R.string.site_col_rose
        else -> R.string.no_highlight
    },
)

/** Localized book name for the interface language (the site's book names in every interface language). */
@Composable
fun rememberBookNames(): Map<String, String> {
    val app = rhwApp()
    val context = LocalContext.current
    return remember { app.refData.booksFor(Languages.current(context).code).associate { it.id to it.name } }
}

/** Bible tab: passage box, then the books of the Old and New Testaments. */
@Composable
fun BibleHomeScreen(onBook: (String) -> Unit, onPassage: (String, Int, Int) -> Unit) {
    val app = rhwApp()
    val context = LocalContext.current
    val names = rememberBookNames()
    val books = app.content.books
    val lang = remember { Languages.current(context) }
    val parser = remember { RefParser(app.refData).apply { setLang(lang.code); setPsalm(app.refData.psalmFor(lang.code)) } }
    val localBooks = remember { app.refData.booksFor(lang.code) }
    var text by rememberSaveable { mutableStateOf("") }
    val result = remember(text) { if (text.isBlank()) null else parser.parse(text, localBooks) }
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.bible))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text(stringResource(R.string.site_ref_ph)) },
            label = { Text(stringResource(R.string.site_passage)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (result != null) {
            if (result.ok) {
                TextButton(
                    onClick = { onPassage(result.id!!, result.c1!!.toInt(), result.v1!!.toInt()) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text(result.label.orEmpty(), style = MaterialTheme.typography.titleMedium) }
            } else {
                Text(
                    listOfNotNull(result.msg, result.options?.joinToString(", ")).joinToString(" "),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((t, label) in listOf("ot" to R.string.old_testament, "nt" to R.string.new_testament)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(label),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
                    )
                }
                items(books.filter { it.testament == t }, key = { it.id }) { b ->
                    BookTile(names[b.id] ?: b.name) { onBook(b.id) }
                }
            }
        }
    }
}

@Composable
private fun BookTile(name: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun ChapterGridScreen(bookId: String, onBack: () -> Unit, onChapter: (Int) -> Unit) {
    val book = rhwApp().content.book(bookId)
    val names = rememberBookNames()
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(names[bookId] ?: book?.name ?: bookId, onBack = onBack)
        if (book == null) return@Column
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 56.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items((1..book.chapters).toList()) { c ->
                Surface(
                    onClick = { onChapter(c) },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.height(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("$c", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

/**
 * The versions to show: the reader's choice, less any no longer on the device; until they choose (or if none of
 * theirs is left), their language's default Bible when it's on the device, else the KJV.
 */
fun chosenVersions(stored: List<String>, available: List<BibleInfo>, languageDefault: String?): List<String> {
    val dirs = available.map { it.dir }.toSet()
    stored.filter { it in dirs }.takeIf { it.isNotEmpty() }?.let { return it.take(MAX_BIBLE_VERSIONS) }
    return listOfNotNull(languageDefault?.takeIf { it in dirs } ?: "kjv")
}

/**
 * One chapter in the reader's versions. Tap a verse for bookmark, highlight, note, copy and share.
 * Also the passage pane beside a lesson on tablets ([onBack] null there). ←/→ on a keyboard: previous/next chapter.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChapterScreen(
    bookId: String,
    chapter: Int,
    verse: Int,
    onBack: (() -> Unit)?,
    onChapter: (String, Int) -> Unit,
    onBookPicker: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSermons: ((bookId: String, chapter: Int, verse: Int) -> Unit)? = null,
    onStudy: ((Int) -> Unit)? = null,
) {
    val app = rhwApp()
    val context = LocalContext.current
    val resources = LocalResources.current
    val content = app.content
    val book: BibleBook? = content.book(bookId)
    val names = rememberBookNames()
    val user = userDataState()
    val scope = rememberCoroutineScope()
    val stored by app.settings.bibleVersions.collectAsState(initial = emptyList())
    val generation by ContentEvents.generation.collectAsState()
    // Every Bible on the device: the bundled KJV and BSB and any the reader downloaded (Downloads, or their language's default).
    val available = remember(generation) { content.availableBibles() }
    val chosen = remember(stored, available) { chosenVersions(stored, available, content.languageDefaultBible(Languages.current(context).code)) }
    val texts = remember(bookId, chapter, chosen, generation) { chosen.mapNotNull { d -> content.chapter(d, bookId, chapter)?.let { d to it.toMap() } } }
    // Verse numbers follow the first version that has the chapter (all are aligned to KJV numbering).
    val verses = remember(texts) { texts.firstOrNull()?.second?.let { m -> m.keys.sorted().map { it to m.getValue(it) } } }
    val abbr = { d: String -> content.bibleInfo(d).short }
    val bookName = names[bookId] ?: book?.name ?: bookId
    val enName = book?.name ?: bookId
    val listState = rememberLazyListState()
    LaunchedEffect(bookId, chapter, verse) {
        app.userData.setLastBible(bookId, chapter)
        // +2: the "Chapter n" heading and the interlinear header are the list's first items.
        if (verse > 1 && verses != null) listState.scrollToItem(verses.indexOfFirst { it.first == verse }.coerceAtLeast(0) + 2)
    }
    var selected by remember(bookId, chapter, verse) { mutableStateOf(if (verse > 0) verse else 0) }
    var sheetFor by remember { mutableStateOf<Int?>(null) }
    // Word study (ui/study/word): the interlinear under each verse and the word panel.
    val interlinear = book?.let { rememberInterlinear(it.slug, chapter) }
    var wordAt by remember { mutableStateOf<WordTarget?>(null) }
    val dark = isAppInDarkTheme()
    val scale = readingSizePercent() / 100f
    val hasPrev = chapter > 1
    val hasNext = book != null && chapter < book.chapters
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Verse text runs in its Bible's direction, not the interface's: English under an Arabic interface stays left to right.
    val verseDir = remember(chosen, generation) {
        // Uyghur comes in Arabic and Latin script, so it (and anything unknown) goes by its text.
        val dirs = chosen.map { val l = content.bibleInfo(it).lang.substringBefore('-').lowercase(); if (l == "ug" || l.isEmpty()) null else l in RTL_BIBLE_LANGS }
        when {
            dirs.isEmpty() || dirs.any { it == null } -> TextDirection.Content
            dirs.all { it == true } -> TextDirection.Rtl
            dirs.all { it == false } -> TextDirection.Ltr
            else -> TextDirection.Content
        }
    }
    val keys = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { keys.requestFocus() } }

    Column(
        modifier.fillMaxSize()
            // Keyboards on tablets and Chromebooks: ←/→ go to the previous/next chapter (mirrored in RTL like the arrows).
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || e.isAltPressed || e.isCtrlPressed || e.isMetaPressed || e.isShiftPressed) return@onPreviewKeyEvent false
                val step = when (e.key) {
                    Key.DirectionLeft -> if (rtl) 1 else -1
                    Key.DirectionRight -> if (rtl) -1 else 1
                    else -> 0
                }
                when {
                    step < 0 && hasPrev -> { onChapter(bookId, chapter - 1); true }
                    step > 0 && hasNext -> { onChapter(bookId, chapter + 1); true }
                    else -> false
                }
            }
            .focusRequester(keys)
            .focusable(),
    ) {
        RhwTopBar("$bookName $chapter", onBack = onBack, subtitle = chosen.joinToString(" · ") { abbr(it) }) {
            ReadingSizeButton()
            // Passage study tools (commentaries, cross-references, Dick Clark on this passage…): ui/study/passage.
            if (onStudy != null) {
                IconButton(onClick = { onStudy(0) }) {
                    Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.site_study_helps))
                }
            }
            IconButton(onClick = { onChapter(bookId, chapter - 1) }, enabled = hasPrev) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.site_prev_ch))
            }
            IconButton(onClick = { onChapter(bookId, chapter + 1) }, enabled = hasNext) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.site_next_ch))
            }
        }
        // 1 to 4 versions side by side, as on the site: the chosen ones first, in their order, then the rest on the device.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val ordered = chosen.mapNotNull { d -> available.firstOrNull { it.dir == d } } + available.filter { it.dir !in chosen }
            ordered.forEach { ver ->
                val on = ver.dir in chosen
                FilterChip(
                    selected = on,
                    enabled = on || chosen.size < MAX_BIBLE_VERSIONS,
                    onClick = {
                        val next = if (on) chosen - ver.dir else chosen + ver.dir
                        if (next.isNotEmpty()) scope.launch { app.settings.setBibleVersions(next) }
                    },
                    label = { Text(ver.short) },
                    modifier = Modifier.semantics { contentDescription = ver.name },
                )
            }
            InterlinearChip()
        }
        if (book == null || verses == null) {
            EmptyState(stringResource(R.string.chapter_missing))
            return@Column
        }
        // On tablets and Chromebooks keep lines to a readable length.
        LazyColumn(Modifier.weight(1f).widthIn(max = READING_WIDTH).fillMaxWidth().align(Alignment.CenterHorizontally), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
            item {
                Text(
                    stringResource(R.string.chapter_n, chapter),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp).clickable { onBookPicker(bookId) }.semantics { heading() },
                )
            }
            item(key = "interlinear") { if (interlinear != null) InterlinearHeader(interlinear, bookName) }
            itemsIndexed(verses, key = { _, v -> v.first }) { _, (v, t) ->
                val key = UserDataStore.verseKey(book.slug, chapter, v)
                val m = user.marks[key]
                val bg = m?.highlight?.let { highlightColor(it, dark) }
                val isSel = selected == v
                val bookmarkedLabel = stringResource(R.string.site_bookmarked)
                val highlightedLabel = stringResource(R.string.site_highlighted)
                val noteLabel = stringResource(R.string.site_note)
                val desc = buildString {
                    append("$v. ")
                    append(texts.joinToString(" ") { (d, m) -> (if (texts.size > 1) abbr(d) + ": " else "") + (m[v] ?: "") })
                    if (m?.bookmarked == true) append(". ").append(bookmarkedLabel)
                    if (!m?.highlight.isNullOrEmpty()) append(". ").append(highlightedLabel)
                    if (!m?.note.isNullOrBlank()) append(". ").append(noteLabel).append(": ").append(m!!.note)
                }
                Column(
                    Modifier.fillMaxWidth()
                        .background(bg ?: if (isSel) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
                        .clickable { selected = v; sheetFor = v }
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .semantics(mergeDescendants = true) { contentDescription = desc },
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp * scale)) { append("$v ") }
                                if (texts.size == 1) append(t)
                                else texts.forEachIndexed { i, (d, m) ->
                                    if (i > 0) append("\n")
                                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp * scale, fontWeight = FontWeight.SemiBold)) { append(abbr(d) + "  ") }
                                    append(m[v] ?: "—")
                                }
                            },
                            style = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * scale, lineHeight = 28.sp * scale, textDirection = verseDir) },
                            modifier = Modifier.weight(1f),
                        )
                        if (m?.bookmarked == true) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                        }
                        if (!m?.note.isNullOrBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Filled.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (!m?.note.isNullOrBlank()) {
                        Text(m!!.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, start = 16.dp))
                    }
                    if (interlinear != null) VerseInterlinear(interlinear, v) { w -> wordAt = WordTarget(book.id, book.slug, chapter, v, w.s) }
                }
            }
            // A version that isn't public domain (CC BY-SA and the like) carries its notice wherever its text is shown.
            val notices = texts.map { content.bibleInfo(it.first) }.filter { !it.publicDomain && it.notice.isNotEmpty() }
            if (notices.isNotEmpty()) {
                item(key = "notices") {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        notices.forEach { b ->
                            Text(b.notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            // Sermons on this chapter (ui/sermons).
            if (onSermons != null) {
                item(key = "sermons") {
                    TextButton(onClick = { onSermons(bookId, chapter, 0) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(R.string.site_sermons_on, "$bookName $chapter"))
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    OutlinedButton(onClick = { onChapter(bookId, chapter - 1) }, enabled = chapter > 1) { Text(stringResource(R.string.site_prev_ch)) }
                    OutlinedButton(onClick = { onChapter(bookId, chapter + 1) }, enabled = chapter < book.chapters) { Text(stringResource(R.string.site_next_ch)) }
                }
            }
        }
    }

    val v = sheetFor
    if (v != null && book != null && verses != null) {
        val textId = abbr(texts.first().first)
        val text = verses.firstOrNull { it.first == v }?.second.orEmpty()
        val key = UserDataStore.verseKey(book.slug, chapter, v)
        val m = user.marks[key]
        val label = "$enName $chapter:$v"
        val base = mapOf(
            "t" to "verse", "ref" to "${book.slug}/$chapter/$v", "label" to label,
            "href" to "#/${book.slug}/$chapter/$v", "text" to text, "textId" to textId,
        )
        var note by remember(key) { mutableStateOf(m?.note.orEmpty()) }
        ModalBottomSheet(onDismissRequest = { sheetFor = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("$bookName $chapter:$v", style = MaterialTheme.typography.titleLarge)
                texts.forEach { (d, m) ->
                    Text(
                        (if (texts.size > 1) abbr(d) + "  " else "") + (m[v] ?: ""),
                        style = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale) },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val bm = m?.bookmarked == true
                    FilterChip(
                        selected = bm,
                        onClick = { scope.launch { app.userData.setMark(key, base, bookmarked = !bm) } },
                        label = { Text(stringResource(if (bm) R.string.site_bookmarked else R.string.site_bookmark)) },
                        leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                    TextButton(onClick = { copyText(context, "$label ($textId) $text") }) { Text(stringResource(R.string.copy)) }
                    TextButton(onClick = {
                        shareText(context, label, "“$text” — $label ($textId)\nhttps://readinghisword.com/study/#/${book.slug}/$chapter/$v")
                    }) { Text(stringResource(R.string.site_share)) }
                    if (onSermons != null) {
                        TextButton(onClick = { sheetFor = null; onSermons(bookId, chapter, v) }) { Text(stringResource(R.string.site_sermons)) }
                    }
                    TextButton(onClick = { sheetFor = null; wordAt = WordTarget(book.id, book.slug, chapter, v) }) { Text(stringResource(R.string.site_word_study)) }
                    if (onStudy != null) TextButton(onClick = { sheetFor = null; onStudy(v) }) { Text(stringResource(R.string.site_study_helps)) }
                }
                Text(stringResource(R.string.site_highlight), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    (listOf("") + UserDataStore.COLORS).forEach { c ->
                        val on = (m?.highlight ?: "") == c
                        val swatch = highlightColor(c, dark) ?: MaterialTheme.colorScheme.surface
                        val cl = colorLabel(c)
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(swatch)
                                .then(if (c.isEmpty()) Modifier.background(MaterialTheme.colorScheme.surfaceVariant) else Modifier)
                                .clickable { scope.launch { app.userData.setMark(key, base, highlight = c) } }
                                .semantics { contentDescription = cl + if (on) ", ✓" else "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) Icon(Icons.Filled.Check, contentDescription = null)
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.site_note)) },
                    placeholder = { Text(stringResource(R.string.site_note_ph)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { app.userData.setMark(key, base, note = note); sheetFor = null } }) { Text(stringResource(R.string.site_save)) }
                    TextButton(onClick = { sheetFor = null }) { Text(stringResource(R.string.site_close)) }
                }
            }
        }
    }
    wordAt?.let { t ->
        WordStudySheet(t, bookName, onDismiss = { wordAt = null }, onOpenRef = { b, c, _ -> wordAt = null; onChapter(b, c) })
    }
}

private fun copyText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("verse", text))
    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}

@Suppress("unused")
private val divider = @Composable { HorizontalDivider() }

/** Languages (ISO 639) whose Bibles are written right to left. */
private val RTL_BIBLE_LANGS = setOf("ar", "arb", "he", "heb", "hbo", "fa", "pes", "ur", "urd", "yi", "ps", "sd", "dv", "ckb", "syc", "arc")
