package com.readinghisword.app.ui.study.word

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.content.study.IlWord
import com.readinghisword.app.content.study.KjvCount
import com.readinghisword.app.content.study.LxxRendering
import com.readinghisword.app.content.study.StudyChapter
import com.readinghisword.app.content.study.StudyRef
import com.readinghisword.app.content.study.SynonymRef
import com.readinghisword.app.content.study.WordEntry
import com.readinghisword.app.content.study.WordStudy
import com.readinghisword.app.content.study.WordStudyRepository
import com.readinghisword.app.ui.bible.rememberBookNames
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.core.ref.Phon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the word study was opened: a verse ([bookId], [slug], [c], [v]) and a Strong's number, or null to pick a word of the verse. */
data class WordTarget(val bookId: String, val slug: String, val c: Int, val v: Int, val s: String? = null)

private data class Loaded(val done: Boolean, val entry: WordEntry?, val wordsOnDevice: Boolean, val kjv: KjvCount?, val synonyms: List<SynonymRef>, val audio: Boolean)

/**
 * The word study panel (study/app.js renderWord), as a bottom sheet: lemma, pronunciation, transliteration, gloss,
 * Strong's number and counts; tabs Lexicon, Concordance, Etymology & usage, Cross-references. Words linked from the
 * panel (word family, LXX, Strong's links in lexicons) open in place, with a back arrow. References open the chapter.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordStudySheet(target: WordTarget, bookName: String, onDismiss: () -> Unit, onOpenRef: (bookId: String, c: Int, v: Int) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        WordStudyPanel(target, bookName, onClose = onDismiss, onOpenRef = onOpenRef)
    }
}

@Composable
fun WordStudyPanel(target: WordTarget, bookName: String, onClose: () -> Unit, onOpenRef: (bookId: String, c: Int, v: Int) -> Unit) {
    val il = rememberInterlinear(target.slug, target.c)
    var stack by remember(target) { mutableStateOf(listOfNotNull(target.s)) }
    val s = stack.lastOrNull()
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 20.dp)) {
        if (s == null) {
            Text(
                stringResource(R.string.site_word_study) + " · $bookName ${target.c}:${target.v}",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                VersePicker(il, target.v, bookName) { stack = stack + it.s }
            }
        } else {
            WordView(
                s = s,
                target = target,
                chapter = il.chapter,
                bookName = bookName,
                onBack = if (stack.size > 1 || target.s == null) ({ stack = stack.dropLast(1) }) else null,
                onClose = onClose,
                onWord = { if (it != s) stack = stack + it },
                onOpenRef = onOpenRef,
            )
        }
    }
}

@Composable
private fun VersePicker(il: InterlinearState, v: Int, bookName: String, onWord: (IlWord) -> Unit) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    val ed by WordPrefs.get(ctx).edition.collectAsState()
    if (!il.loaded) {
        Text(stringResource(R.string.site_load_word))
        return
    }
    val ch = il.chapter
    if (!il.onDevice || ch == null) {
        MissingPackCard(
            packId = WordStudyRepository.studyPack(il.slug),
            message = stringResource(R.string.words_study_needed, bookName),
            label = { size -> if (size != null) res.getString(R.string.words_download_study, bookName, size) else res.getString(R.string.words_download_study_nosize, bookName) },
        )
        return
    }
    val words = ch.words(v, ed)
    if (words.isEmpty()) {
        Text(stringResource(if (ch.hebrew) R.string.site_il_naheb else R.string.site_il_nagrk))
        return
    }
    Text(stringResource(R.string.words_pick), style = MaterialTheme.typography.bodyMedium)
    InterlinearWords(words, ch.hebrew, selected = null, onWord = onWord)
}

private const val TAB_LEX = 0
private const val TAB_CONC = 1
private const val TAB_ETY = 2
private const val TAB_XREF = 3

@Composable
private fun WordView(
    s: String,
    target: WordTarget,
    chapter: StudyChapter?,
    bookName: String,
    onBack: (() -> Unit)?,
    onClose: () -> Unit,
    onWord: (String) -> Unit,
    onOpenRef: (String, Int, Int) -> Unit,
) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    val repo = remember { WordStudyRepository.get(ctx) }
    val loaded by produceState(Loaded(false, null, false, null, emptyList(), false), s) {
        value = withContext(Dispatchers.IO) {
            Loaded(true, repo.word(s), repo.hasWords(), repo.kjvCount(s), repo.synonyms(s), repo.audioFile(s) != null)
        }
    }
    val token = chapter?.verse(target.v)?.words?.firstOrNull { it.s == s }
    val e = loaded.entry
    val hebrew = s.startsWith("H")
    val lemma = e?.lemma?.ifEmpty { null } ?: token?.lemma?.ifEmpty { null } ?: token?.g ?: s
    val tr = e?.tr.orEmpty()
    val uiLang = rememberUiLang()
    // The transliteration in the reader's own script or spelling (study/app.js phon); the voice still reads `tr`.
    val trShown = remember(tr, s, uiLang) { Phon.convSafe(tr, s, uiLang) }
    val gloss = e?.gloss?.ifEmpty { null } ?: token?.gl.orEmpty()
    val names = rememberBookNames()
    val pron = rememberPronouncer()
    var tab by rememberSaveable { mutableIntStateOf(TAB_LEX) }
    val openRef = { r: String -> StudyRef.parse(r)?.let { onOpenRef(it.book, it.c, it.v) }; Unit }

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
        }
        Text(lemma, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        val hear = stringResource(R.string.site_hear_it)
        IconButton(onClick = { pron.play(repo.audioFile(s), lemma, tr, hebrew) }, modifier = Modifier.semantics { contentDescription = hear }) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
        }
        Box(Modifier.weight(1f))
        TextButton(onClick = onClose) { Text(stringResource(R.string.site_close)) }
    }
    val sub = buildList {
        if (trShown.isNotEmpty()) add(trShown)
        if (gloss.isNotEmpty()) add("“$gloss”")
        add(s)
        val st = e?.stats
        val inBook = st?.inBook(target.bookId) ?: 0
        if ((st?.ot ?: 0) > 0) add(stringResource(R.string.site_x_ot, st!!.ot.toString()) + if (inBook > 0) ", " + stringResource(R.string.site_x_in, inBook.toString(), bookName) else "")
        if ((st?.nt ?: 0) > 0) add(stringResource(R.string.site_x_nt, st!!.nt.toString()) + if (inBook > 0) ", " + stringResource(R.string.site_x_in, inBook.toString(), bookName) else "")
    }
    Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (token != null && token.g != lemma) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.site_in_ref, "$bookName ${target.c}:${target.v}") + ": " + token.g,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f, fill = false),
            )
            val hearForm = stringResource(R.string.site_hear_form)
            IconButton(onClick = { pron.speak(token.g, token.tr, hebrew) }, modifier = Modifier.semantics { contentDescription = hearForm }) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.height(18.dp))
            }
        }
    }
    if (!loaded.done) {
        Text(stringResource(R.string.site_load_word), modifier = Modifier.padding(vertical = 12.dp))
        return
    }
    if (e == null) {
        if (!loaded.wordsOnDevice) {
            MissingPackCard(
                packId = WordStudyRepository.WORDS_PACK,
                message = stringResource(R.string.words_words_needed),
                label = { size -> if (size != null) res.getString(R.string.words_download_words, size) else res.getString(R.string.words_download_words_nosize) },
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            Text(stringResource(R.string.site_word_na, s), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 12.dp))
        }
        return
    }
    PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
        listOf(R.string.site_tab_lex, R.string.site_tab_conc, R.string.site_tab_ety, R.string.site_tab_xref).forEachIndexed { i, label ->
            Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label)) })
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (tab) {
            TAB_LEX -> LexiconTab(e, repo, loaded, onWord, openRef)
            TAB_CONC -> ConcordanceTab(e, target, names, openRef)
            TAB_ETY -> UsageTab(e, loaded.kjv, target.bookId, bookName, names, onWord, openRef)
            else -> XrefTab(e, chapter, target, bookName, lemma, names, openRef)
        }
    }
}

@Composable
private fun SectionHead(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HtmlText(html: String, onWord: (String) -> Unit, openRef: (String) -> Unit) {
    val uri = LocalUriHandler.current
    val color = MaterialTheme.colorScheme.primary
    val text = remember(html, color) {
        LexHtml.toAnnotated(html, color) { url ->
            when {
                url.startsWith(LexHtml.REF) -> openRef(url.removePrefix(LexHtml.REF))
                url.startsWith(LexHtml.WORD) -> url.removePrefix(LexHtml.WORD).takeIf { it.isNotEmpty() }?.let(onWord)
                url.startsWith("https://") -> runCatching { uri.openUri(url) }
            }
        }
    }
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

/** Lexicons in the site's order, Strong's first and open; then synonyms, then the offer of recorded pronunciations. */
@Composable
private fun LexiconTab(e: WordEntry, repo: WordStudyRepository, loaded: Loaded, onWord: (String) -> Unit, openRef: (String) -> Unit) {
    val res = LocalResources.current
    val listed = remember(e.hebrew) { repo.lexicons(e.hebrew) }
    val ids = remember(e, listed) { WordStudy.lexiconOrder(listed.map { it.id }, e.lex.keys) }
    if (ids.isEmpty()) Note(stringResource(R.string.site_no_lex))
    ids.forEachIndexed { i, id ->
        val l = WordStudy.lexiconName(id, listed)
        var open by rememberSaveable(e.s, id) { mutableStateOf(i == 0) }
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name, style = MaterialTheme.typography.titleSmall)
                        if (l.license.isNotEmpty()) Text(l.license, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
                }
                if (open) HtmlText(e.lex.getValue(id), onWord, openRef)
            }
        }
    }
    if (loaded.synonyms.isNotEmpty()) {
        SectionHead(stringResource(R.string.site_syn_head))
        Note(stringResource(R.string.site_syn_note))
        loaded.synonyms.forEach { r ->
            Text(r.title + " · " + (if (r.book == "trench") "Trench" else "Girdlestone"), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (!loaded.audio) {
        MissingPackCard(
            packId = WordStudyRepository.AUDIO_PACK,
            message = stringResource(R.string.words_audio_needed),
            label = { size -> if (size != null) res.getString(R.string.words_download_audio, size) else res.getString(R.string.words_download_audio_nosize) },
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun RefLink(r: String, names: Map<String, String>, openRef: (String) -> Unit, label: String? = null) {
    val ref = StudyRef.parse(r)
    Text(
        label ?: ref?.label(names) ?: r,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clickable(enabled = ref != null) { openRef(r) },
    )
}

@Composable
private fun FilterMenu(label: String, options: List<Pair<String, String>>, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text(label + ": " + (options.firstOrNull { it.first == value }?.second ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, l) -> DropdownMenuItem(text = { Text(l) }, onClick = { onChange(v); open = false }) }
        }
    }
}

/** The site's concordance: filters by book, form and rendering; 100 lines at a time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConcordanceTab(e: WordEntry, target: WordTarget, names: Map<String, String>, openRef: (String) -> Unit) {
    val occ = e.occ
    if (occ.isEmpty()) {
        Note(stringResource(R.string.site_no_conc))
        return
    }
    val books = rhwApp().content.books
    var book by rememberSaveable(e.s) { mutableStateOf("") }
    var form by rememberSaveable(e.s) { mutableStateOf("") }
    var gloss by rememberSaveable(e.s) { mutableStateOf("") }
    var limit by rememberSaveable(e.s) { mutableIntStateOf(100) }
    val counts = remember(occ) {
        fun <K> count(f: (com.readinghisword.app.content.study.Occurrence) -> K) = occ.groupingBy(f).eachCount()
        Triple(count { it.book }, count { it.form }, occ.filter { it.gloss.isNotEmpty() }.groupingBy { it.gloss.lowercase() }.eachCount())
    }
    val order = books.map { it.id }
    val byCount = { m: Map<String, Int> -> m.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterMenu(
            stringResource(R.string.site_book),
            listOf("" to stringResource(R.string.site_all_books, occ.size.toString())) +
                counts.first.keys.sortedBy { order.indexOf(it).let { i -> if (i < 0) 99 else i } }.map { it to "${names[it] ?: it} (${counts.first[it]})" },
            book,
        ) { book = it; limit = 100 }
        FilterMenu(
            stringResource(R.string.site_form),
            listOf("" to stringResource(R.string.site_all_forms)) + byCount(counts.second).map { it to "$it (${counts.second[it]})" },
            form,
        ) { form = it; limit = 100 }
        FilterMenu(
            stringResource(R.string.site_rendering),
            listOf("" to stringResource(R.string.site_all_renderings)) + byCount(counts.third).map { it to "$it (${counts.third[it]})" },
            gloss,
        ) { gloss = it; limit = 100 }
    }
    val rows = occ.filter { (book.isEmpty() || it.book == book) && (form.isEmpty() || it.form == form) && (gloss.isEmpty() || it.gloss.lowercase() == gloss) }
    Note(stringResource(R.string.site_occ_count, rows.size.toString(), occ.size.toString()) + if (rows.size > limit) " " + stringResource(R.string.site_showing_n, limit.toString()) else "")
    val cur = "${target.bookId}.${target.c}.${target.v}"
    rows.take(limit).forEach { o ->
        Row(
            Modifier.fillMaxWidth().background(if (o.ref == cur) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface).padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.width(110.dp)) { RefLink(o.ref, names, openRef) }
            Column(Modifier.weight(1f)) {
                Text(o.form + "  " + o.gloss, style = MaterialTheme.typography.bodyMedium)
                if (o.morph.isNotEmpty()) Text(o.morph, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (rows.size > limit) {
        OutlinedButton(onClick = { limit += 100 }) { Text(stringResource(R.string.site_show_more, minOf(100, rows.size - limit).toString())) }
    }
}

@Composable
private fun Bars(pairs: List<Pair<String, Int>>, label: (String) -> String) {
    val top = (pairs.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    pairs.forEach { (k, n) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label(k), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(130.dp))
            Box(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth((n.toFloat() / top).coerceAtLeast(0.02f)).height(10.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.secondary))
            }
            Text("$n×", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Etymology & usage: word family, KJV renderings and counts, translation statistics, books, forms, Septuagint. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UsageTab(
    e: WordEntry,
    kjv: KjvCount?,
    bookId: String,
    bookName: String,
    names: Map<String, String>,
    onWord: (String) -> Unit,
    openRef: (String) -> Unit,
) {
    SectionHead(stringResource(R.string.site_root_family))
    if (e.family.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            e.family.forEach { f ->
                AssistChip(onClick = { if (f.s.isNotEmpty()) onWord(f.s) }, label = { Text(listOf(f.lemma.ifEmpty { f.s }, f.s, f.gloss).filter { it.isNotEmpty() }.joinToString(" · ")) })
            }
        }
    } else Note(stringResource(R.string.site_no_family))

    SectionHead(stringResource(R.string.site_how_translated))
    if (kjv != null) {
        Text(
            stringResource(R.string.site_kjv_head) + " " + kjv.shown().joinToString(", ") { "${it.first} (${it.second})" } + (if (kjv.more) ", …" else "") +
                " — " + stringResource(R.string.site_kjv_total, kjv.total.toString()) + if (kjv.partial) " " + stringResource(R.string.site_kjv_partial) else "",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    val st = e.stats
    val inBook = st.inBook(bookId)
    if (st.renderings.isNotEmpty()) {
        if (st.ot > 0) Note(stringResource(R.string.site_occ_ot, st.ot.toString()) + (if (inBook > 0) ", " + stringResource(R.string.site_n_in, inBook.toString(), bookName) else "") + ".")
        if (st.nt > 0) Note(stringResource(R.string.site_occ_nt, st.nt.toString()) + (if (inBook > 0) ", " + stringResource(R.string.site_n_in, inBook.toString(), bookName) else "") + ".")
        Bars(st.renderings.take(15)) { "“$it”" }
    } else Note(stringResource(R.string.site_no_stats))
    if (st.byBook.isNotEmpty()) {
        SectionHead(stringResource(R.string.site_where_occurs))
        val order = rhwApp().content.books.map { it.id }
        Bars(st.byBook.sortedBy { order.indexOf(it.first) }.take(40)) { names[it] ?: it }
    }
    if (e.forms.isNotEmpty()) {
        SectionHead(stringResource(R.string.site_forms))
        Text(e.forms.take(60).joinToString("   ") { "${it.first} ${it.second}×" }, style = MaterialTheme.typography.bodyLarge)
    }
    // Septuagint renderings (Dick, Dec 5, 2026): a historical witness, not Scripture.
    when {
        e.lxxr.isNotEmpty() && e.hebrew -> {
            SectionHead(stringResource(R.string.site_lxx_head))
            Note(stringResource(R.string.site_lxx_note))
            LxxList(e.lxxr, names, onWord, openRef)
        }
        e.lxxh.isNotEmpty() && !e.hebrew -> {
            SectionHead(stringResource(R.string.site_lxx_head_g))
            Note(stringResource(R.string.site_lxx_note_g))
            LxxList(e.lxxh, names, onWord, openRef)
        }
        e.lxx.isNotEmpty() -> {
            SectionHead(stringResource(if (e.hebrew) R.string.site_lxx_head else R.string.site_lxx_head_g))
            Note(stringResource(if (e.hebrew) R.string.site_lxx_note_as else R.string.site_lxx_note_asg))
            e.lxx.forEach { g ->
                Text(
                    (if (e.hebrew) "${e.lemma} ↔ ${g.lemma}" else "${g.lemma} ↔ ${e.lemma}") + " · ${g.s}" + if (g.gloss.isNotEmpty()) " · ${g.gloss}" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.clickable(enabled = g.s.isNotEmpty()) { onWord(g.s) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LxxList(rows: List<LxxRendering>, names: Map<String, String>, onWord: (String) -> Unit, openRef: (String) -> Unit) {
    rows.forEach { r ->
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(
                r.word + (if (r.s.isNotEmpty()) " · ${r.s}" else "") + (if (r.gloss.isNotEmpty()) " · ${r.gloss}" else "") + " — ${r.count}×",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (r.s.isNotEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                color = if (r.s.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clickable(enabled = r.s.isNotEmpty()) { onWord(r.s) },
            )
            if (r.refs.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.refs.forEach { RefLink(it, names, openRef) } }
            }
        }
    }
}

/** The verse's cross-references (by source, most votes first), then other verses that use the word. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun XrefTab(
    e: WordEntry,
    chapter: StudyChapter?,
    target: WordTarget,
    bookName: String,
    lemma: String,
    names: Map<String, String>,
    openRef: (String) -> Unit,
) {
    val xr = chapter?.verse(target.v)?.xref.orEmpty()
    SectionHead("${stringResource(R.string.site_tab_xref)} · $bookName ${target.c}:${target.v}")
    if (xr.isNotEmpty()) {
        xr.groupBy { it.src.ifEmpty { "—" }.split('|').joinToString(" & ") }.toSortedMap().forEach { (src, list) ->
            Text(if (src == "TSK") "Treasury of Scripture Knowledge" else src, style = MaterialTheme.typography.labelLarge, fontStyle = FontStyle.Italic)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                list.sortedByDescending { it.votes }.forEach { x -> RefLink(x.r, names, openRef, StudyRef.parse(x.r)?.label(names) ?: x.t) }
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    val cur = "${target.bookId}.${target.c}.${target.v}"
    val refs = remember(e) { (e.sameWordXref + e.occ.map { it.ref }).distinct().filter { it != cur } }
    SectionHead(stringResource(R.string.site_other_verses, lemma))
    if (refs.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { refs.take(40).forEach { RefLink(it, names, openRef) } }
        if (e.occ.isNotEmpty()) Note(stringResource(R.string.site_see_conc, e.occ.size.toString()))
    } else Note(stringResource(R.string.site_no_other))
}
