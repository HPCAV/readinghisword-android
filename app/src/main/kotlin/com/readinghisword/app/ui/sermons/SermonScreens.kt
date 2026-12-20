package com.readinghisword.app.ui.sermons

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.content.Sermon
import com.readinghisword.app.content.SermonGroups
import com.readinghisword.app.content.SermonHtml
import com.readinghisword.app.content.SermonIndex
import com.readinghisword.app.content.SermonLink
import com.readinghisword.app.content.SermonPacks
import com.readinghisword.app.content.SermonRepository
import com.readinghisword.app.content.SermonSource
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.bible.READING_WIDTH
import com.readinghisword.app.ui.bible.rememberBookNames
import com.readinghisword.app.ui.common.EmptyState
import com.readinghisword.app.ui.common.ReadingSizeButton
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.readingSizePercent
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.core.content.ContentEngine
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.content.ManifestPack
import com.readinghisword.core.ref.RefParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the screens need to open passages, sermons and bios. */
class SermonNav(
    val passage: (bookId: String, chapter: Int, verse: Int) -> Unit,
    val sermon: (id: String, bookId: String?, chapter: Int, lang: String?) -> Unit,
    val bio: (kind: String, id: String, lang: String?) -> Unit,
)

/** Sermons (More › Sermons, docs/kit/06-UI-SPEC.md): books with sermons, preachers, commentators, downloads. */
@Composable
fun SermonsHomeScreen(onBack: () -> Unit, onBook: (String) -> Unit, onPacks: () -> Unit, nav: SermonNav) {
    val context = LocalContext.current
    val app = rhwApp()
    val repo = remember { SermonRepository.get(context) }
    val options = remember { SermonOptions.get(context) }
    val all by options.allLanguages.collectAsState()
    val generation by ContentEvents.generation.collectAsState()
    val lang = remember { Languages.current(context).code }
    val names = rememberBookNames()
    val hasIndex = remember(generation) { repo.hasIndex }
    // Per book: how many sermons this reader sees (reads the whole index once, off the main thread).
    val counts by produceState<List<Pair<String, Int>>?>(null, generation, all) {
        value = withContext(Dispatchers.IO) {
            if (!repo.hasIndex) return@withContext emptyList()
            val tr = repo.translated(lang)
            app.content.books.map { b -> b.id to repo.book(b.slug).values.sumOf { SermonIndex.forReader(it, lang, tr, all).size } }.filter { it.second > 0 }
        }
    }
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.site_sermons), onBack = onBack)
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Text(stringResource(R.string.sermons_intro), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                NavRow(stringResource(R.string.sermons_preachers), stringResource(R.string.sermons_preachers_summary)) { nav.bio("preachers", "index", null) }
                NavRow(stringResource(R.string.site_about_comm), stringResource(R.string.sermons_commentators_summary)) { nav.bio("commentators", "index", null) }
                NavRow(stringResource(R.string.sermons_packs), stringResource(R.string.sermons_packs_summary), onPacks)
                AllLanguagesSwitch(all) { options.setAllLanguages(it) }
            }
            if (!hasIndex) {
                item { PackPrompt(SermonRepository.INDEX, stringResource(R.string.sermons_index_download), message = stringResource(R.string.sermons_index_missing)) }
            }
            items(counts ?: emptyList(), key = { it.first }) { (bookId, n) ->
                NavRow(names[bookId] ?: app.content.book(bookId)?.name ?: bookId, pluralStringResource(R.plurals.sermons_count, n, n)) { onBook(bookId) }
            }
        }
    }
}

/** A book's chapters with sermons, as a grid of chapter numbers with counts. */
@Composable
fun SermonBookScreen(bookId: String, onBack: () -> Unit, onChapter: (Int) -> Unit) {
    val context = LocalContext.current
    val app = rhwApp()
    val repo = remember { SermonRepository.get(context) }
    val all by SermonOptions.get(context).allLanguages.collectAsState()
    val generation by ContentEvents.generation.collectAsState()
    val lang = remember { Languages.current(context).code }
    val book = app.content.book(bookId)
    val name = rememberBookNames()[bookId] ?: book?.name ?: bookId
    val chapters by produceState<List<Pair<Int, Int>>>(emptyList(), bookId, generation, all) {
        value = withContext(Dispatchers.IO) {
            val tr = repo.translated(lang)
            book?.let { b -> repo.book(b.slug).map { (c, l) -> c to SermonIndex.forReader(l, lang, tr, all).size }.filter { it.second > 0 }.sortedBy { it.first } } ?: emptyList()
        }
    }
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(name, onBack = onBack, subtitle = stringResource(R.string.site_sermons))
        LazyVerticalGrid(GridCells.Adaptive(76.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(chapters, key = { it.first }) { (c, n) ->
                val label = pluralStringResource(R.plurals.sermons_count, n, n)
                OutlinedCard(Modifier.clickable { onChapter(c) }.semantics { contentDescription = "$name $c, $label" }) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$c", style = MaterialTheme.typography.titleLarge)
                        Text("$n", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * Sermons on a chapter (the site's Sermons box): those on the chosen [verse] first, then the chapter's others, then
 * letters; only the reader's language unless they ask for all.
 */
@Composable
fun SermonListScreen(bookId: String, chapter: Int, verse: Int, onBack: () -> Unit, nav: SermonNav) {
    val context = LocalContext.current
    val app = rhwApp()
    val repo = remember { SermonRepository.get(context) }
    val options = remember { SermonOptions.get(context) }
    val all by options.allLanguages.collectAsState()
    val generation by ContentEvents.generation.collectAsState()
    val lang = remember { Languages.current(context).code }
    val book = app.content.book(bookId)
    val name = rememberBookNames()[bookId] ?: book?.name ?: bookId
    val chRef = "$name $chapter"
    val hasIndex = remember(generation) { repo.hasIndex }
    data class Loaded(val groups: SermonGroups, val total: Int, val missing: Set<String>, val tr: Set<String>?)
    val loaded by produceState<Loaded?>(null, bookId, chapter, verse, generation, all) {
        value = withContext(Dispatchers.IO) {
            val list = book?.let { repo.chapter(it.slug, chapter) } ?: emptyList()
            val tr = repo.translated(lang)
            val mine = SermonIndex.forReader(list, lang, tr, all)
            val missing = mine.mapNotNull { s ->
                (SermonIndex.source(s, lang, tr) as? SermonSource.Pack)?.takeIf { !repo.has(it.pack) }?.let { s.id }
            }.toSet()
            Loaded(SermonIndex.group(mine, verse), list.size, missing, tr)
        }
    }
    val g = loaded?.groups
    val shownRef = if (g?.anyOnVerse == true) "$name $chapter:$verse" else chRef
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.site_sermons_on, shownRef), onBack = onBack)
        LazyColumn(Modifier.weight(1f).widthIn(max = READING_WIDTH).fillMaxWidth().align(Alignment.CenterHorizontally), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!hasIndex) {
                item { PackPrompt(SermonRepository.INDEX, stringResource(R.string.sermons_index_download), message = stringResource(R.string.sermons_index_missing)) }
                return@LazyColumn
            }
            if (g == null) return@LazyColumn
            if (g.isEmpty) {
                item {
                    val other = (loaded?.total ?: 0) > 0 && !all
                    Text(
                        stringResource(if (other) R.string.sermons_none_lang else R.string.sermons_none, chRef),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            }
            val row: (Sermon) -> Unit = { s -> nav.sermon(s.id, bookId, chapter, null) }
            if (g.onVerse.isNotEmpty()) {
                item { SectionHeading(stringResource(R.string.site_sermons_on, "$name $chapter:$verse")) }
                items(g.onVerse, key = { "v:" + it.id }) { s -> SermonRow(s, lang, loaded!!.tr, s.id in loaded!!.missing) { row(s) } }
            }
            if (g.other.isNotEmpty()) {
                item { SectionHeading(stringResource(if (g.onVerse.isNotEmpty()) R.string.site_sermons_else else R.string.site_sermons_on, chRef)) }
                items(g.other, key = { "o:" + it.id }) { s -> SermonRow(s, lang, loaded!!.tr, s.id in loaded!!.missing) { row(s) } }
            }
            if (g.letters.isNotEmpty()) {
                item { SectionHeading(stringResource(R.string.site_letters_on, shownRef)) }
                items(g.letters, key = { "l:" + it.id }) { s -> SermonRow(s, lang, loaded!!.tr, s.id in loaded!!.missing) { row(s) } }
            }
            item { AllLanguagesSwitch(all) { options.setAllLanguages(it) } }
        }
    }
}

@Composable
private fun SermonRow(s: Sermon, lang: String, tr: Set<String>?, missing: Boolean, onClick: () -> Unit) {
    val resources = LocalResources.current
    val no = s.number { resources.getString(R.string.sermons_no, it) }
    val web = SermonIndex.source(s, lang, tr) is SermonSource.Web
    val detail = listOfNotNull(
        s.ref.takeIf { it.isNotEmpty() },
        s.by,
        no.takeIf { it.isNotEmpty() },
        if (web) "CCEL" else null,
        if (missing) stringResource(R.string.sermons_not_downloaded) else null,
    ).joinToString(" · ")
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(s.title, style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

/**
 * A sermon: the page from its pack (translated when the reader's language has the translation and [lang] doesn't ask
 * otherwise), with scripture links opening the Bible screen; when the pack isn't on the device, what the sermon is and
 * "Download sermons by … (size)"; for the sermons the site reads at CCEL, a link there.
 *
 * [lang]: null for the reader's language, `en` for the original, or a translation's language (`hi`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SermonReaderScreen(id: String, bookId: String?, chapter: Int, lang: String?, onBack: () -> Unit, nav: SermonNav) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = rhwApp()
    val repo = remember { SermonRepository.get(context) }
    val generation by ContentEvents.generation.collectAsState()
    val reader = remember { Languages.current(context) }
    val english = lang == "en"
    val textLang = if (lang != null && lang != "en") lang else reader.code
    val slug = bookId?.let { app.content.book(it)?.slug }
    data class Page(val sermon: Sermon?, val source: SermonSource, val html: String?, val translations: List<String>)
    val page by produceState<Page?>(null, id, lang, generation) {
        value = withContext(Dispatchers.IO) {
            val s = repo.find(id, slug, chapter)
            val tr = repo.translated(textLang)
            val source = if (s != null) SermonIndex.source(s, textLang, tr, english)
            else if (lang != null && lang != "en") SermonSource.Pack("sermons-$lang", "$id.html", lang, translated = true)
            else SermonSource.Pack(SermonPacks.collectionPack(id.substringBeforeLast('-')), "$id.html", "en", translated = false)
            val html = (source as? SermonSource.Pack)?.let { repo.text(it.pack, it.path) }
            Page(s, source, html, repo.translationsOf(id))
        }
    }
    val p = page
    val title = p?.sermon?.title ?: p?.html?.let { SermonHtml.title(it) } ?: ""
    val parser = remember { RefParser(app.refData).apply { setLang("en") } }
    val enBooks = remember { app.refData.booksFor("en") }
    val onLink: (SermonLink) -> Unit = { l ->
        when (l) {
            is SermonLink.Scripture -> SermonHtml.resolve(l, parser, enBooks) { s -> app.content.book(s)?.id }?.let { (b, c, v) -> nav.passage(b, c, v) }
            is SermonLink.Sermon -> nav.sermon(l.id, bookId, 0, l.lang ?: if (english) "en" else null)
            is SermonLink.Bio -> nav.bio(l.kind, l.id, l.lang)
            else -> Unit
        }
    }
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(title, onBack = onBack, subtitle = p?.sermon?.by) { ReadingSizeButton() }
        if (p == null) return@Column
        val s = p.sermon
        val src = p.source
        val translated = src is SermonSource.Pack && src.translated
        // About the preacher, and the other languages of this sermon.
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s != null) AssistChip(onClick = { nav.bio("preachers", s.collection.removeSuffix("-letters"), null) }, label = { Text(stringResource(R.string.site_about_x, s.by)) })
            if (translated) AssistChip(onClick = { nav.sermon(id, bookId, chapter, "en") }, label = { Text(stringResource(R.string.sermons_read_english)) })
            else if (english && s != null && SermonIndex.source(s, textLang, repo.translated(textLang)).let { it is SermonSource.Pack && it.translated }) {
                AssistChip(onClick = { nav.sermon(id, bookId, chapter, null) }, label = { Text(stringResource(R.string.sermons_read_translation)) })
            }
            if (!translated) p.translations.filter { it != SermonIndex.readerLang(reader.code) }.forEach { l ->
                val langName = Languages.all(context).firstOrNull { it.code == l }?.name ?: l
                AssistChip(onClick = { nav.sermon(id, bookId, chapter, l) }, label = { Text(langName) })
            }
        }
        when {
            p.html != null && src is SermonSource.Pack -> {
                val url = SermonHtml.sermonUrl(id, src.lang, src.translated)
                val rtl = SermonHtml.pageRtl(p.html) || (src.translated && Languages.all(context).firstOrNull { it.code == src.lang }?.rtl == true)
                SermonWebView(
                    repo = repo,
                    articleHtml = SermonHtml.article(p.html),
                    pageUrl = url,
                    lang = SermonHtml.pageLang(p.html) ?: src.lang,
                    rtl = rtl,
                    textZoom = readingSizePercent(),
                    onLink = onLink,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
            else -> Column(Modifier.weight(1f).widthIn(max = READING_WIDTH).fillMaxWidth().align(Alignment.CenterHorizontally).padding(top = 8.dp)) {
                if (s != null) {
                    Text(
                        listOfNotNull(s.ref, s.vol.takeIf { it.isNotEmpty() }, s.number { resources.getString(R.string.sermons_no, it) }.takeIf { it.isNotBlank() }).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
                when (src) {
                    is SermonSource.Web -> Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.sermons_ccel_note), style = MaterialTheme.typography.bodyLarge)
                        Button(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url))) } }) {
                            Text(stringResource(R.string.sermons_open_ccel))
                        }
                    }
                    is SermonSource.Pack -> {
                        val label = if (src.translated) {
                            stringResource(R.string.sermons_lang_download, Languages.all(context).firstOrNull { it.code == src.lang }?.name ?: src.lang)
                        } else {
                            stringResource(R.string.sermons_pack_download, s?.by ?: id.substringBeforeLast('-'))
                        }
                        PackPrompt(src.pack, label, message = stringResource(R.string.sermons_not_here))
                    }
                }
            }
        }
    }
}

/**
 * A preacher's or commentator's life from the bios pack (`preachers/[<lang>/]<id>.html`; `index` lists them all), in the
 * reader's language when the site has it, with the portraits; "Download the biographies (size)" when the pack is missing.
 */
@Composable
fun BioScreen(kind: String, id: String, lang: String?, onBack: () -> Unit, nav: SermonNav) {
    val context = LocalContext.current
    val app = rhwApp()
    val repo = remember { SermonRepository.get(context) }
    val generation by ContentEvents.generation.collectAsState()
    val reader = remember { Languages.current(context) }
    val dir = (lang ?: reader.code).lowercase()
    data class Bio(val html: String?, val lang: String?, val has: Boolean)
    val bio by produceState<Bio?>(null, kind, id, dir, generation) {
        value = withContext(Dispatchers.IO) {
            val has = repo.has(SermonRepository.BIOS)
            val local = if (dir != "en") repo.text(SermonRepository.BIOS, "$kind/$dir/$id.html") else null
            if (local != null) Bio(local, dir, has) else Bio(repo.text(SermonRepository.BIOS, "$kind/$id.html"), null, has)
        }
    }
    val parser = remember { RefParser(app.refData).apply { setLang("en") } }
    val enBooks = remember { app.refData.booksFor("en") }
    val b = bio
    val title = b?.html?.let { SermonHtml.title(it) } ?: stringResource(if (kind == "commentators") R.string.site_about_comm else R.string.sermons_preachers)
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(title, onBack = onBack) { ReadingSizeButton() }
        when {
            b == null -> Unit
            b.html != null -> SermonWebView(
                repo = repo,
                articleHtml = SermonHtml.article(b.html),
                pageUrl = SermonHtml.bioUrl(kind, id, b.lang),
                lang = SermonHtml.pageLang(b.html) ?: b.lang ?: "en",
                rtl = SermonHtml.pageRtl(b.html),
                textZoom = readingSizePercent(),
                onLink = { l ->
                    when (l) {
                        is SermonLink.Bio -> nav.bio(l.kind, l.id, l.lang)
                        is SermonLink.Sermon -> nav.sermon(l.id, null, 0, l.lang)
                        is SermonLink.Scripture -> SermonHtml.resolve(l, parser, enBooks) { s -> app.content.book(s)?.id }?.let { (bk, c, v) -> nav.passage(bk, c, v) }
                        else -> Unit
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            !b.has -> PackPrompt(SermonRepository.BIOS, stringResource(R.string.sermons_bios_download))
            else -> EmptyState(stringResource(R.string.sermons_bio_missing))
        }
    }
}

/** Sermon downloads: the feed's sermon packs (lists, each preacher's sermons, translations, bios) with size and state. */
@Composable
fun SermonPacksScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val engine = remember { ContentEngine.get(context) }
    val generation by ContentEvents.generation.collectAsState()
    val work by engine.work.collectAsState(initial = emptyList())
    val packs by produceState<List<Pair<ManifestPack, Boolean>>?>(null, generation) {
        value = withContext(Dispatchers.IO) {
            val m = engine.feed.cached() ?: runCatching { engine.feed.fetch().manifest }.getOrNull()
            m?.let { SermonPacks.listed(it.packs).map { p -> p to (engine.store.current(p.id) != null) } }
                ?.sortedWith(compareBy<Pair<ManifestPack, Boolean>> { packOrder(it.first) }.thenBy { it.first.title.lowercase() })
        }
    }
    fun size(b: Long) = android.text.format.Formatter.formatShortFileSize(context, b)
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.sermons_packs), onBack = onBack)
        val list = packs
        LazyColumn(Modifier.fillMaxSize()) {
            item { Text(stringResource(R.string.sermons_packs_intro), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(20.dp)) }
            if (list == null) return@LazyColumn
            if (list.isEmpty()) item { Text(stringResource(R.string.sermons_packs_none), modifier = Modifier.padding(20.dp)) }
            items(list, key = { it.first.id }) { (p, on) ->
                val w = work.lastOrNull { it.id == p.id }
                val state = when {
                    on -> stringResource(R.string.sermons_installed)
                    w?.state == androidx.work.WorkInfo.State.RUNNING -> stringResource(R.string.pack_downloading, if (w.total > 0) (w.done * 100 / w.total).toInt() else 0)
                    w != null && !w.state.isFinished -> stringResource(R.string.pack_waiting)
                    w?.state == androidx.work.WorkInfo.State.FAILED -> stringResource(R.string.pack_failed)
                    else -> null
                }
                Column(
                    Modifier.fillMaxWidth().clickable(enabled = !on && (w == null || w.state.isFinished)) { engine.enqueueInstall(p.id, p.bytes) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(p.title, style = MaterialTheme.typography.titleMedium)
                    Text(listOfNotNull(size(p.bytes), state ?: stringResource(R.string.pack_download)).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
        }
    }
}

private fun packOrder(p: ManifestPack) = when {
    p.id == SermonRepository.INDEX -> 0
    p.id == SermonRepository.BIOS -> 1
    p.kind == "sermons-lang" -> 3
    else -> 2
}
