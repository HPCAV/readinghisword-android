package com.readinghisword.app.ui.study.word

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.content.study.IlWord
import com.readinghisword.app.content.study.StudyChapter
import com.readinghisword.app.content.study.WordStudyRepository
import com.readinghisword.app.ui.Languages
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.ref.Phon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A chapter's word data: [chapter] null until loaded or when `study-<slug>` isn't on the device ([onDevice] false). */
data class InterlinearState(val slug: String, val c: Int, val loaded: Boolean, val onDevice: Boolean, val chapter: StudyChapter?)

/** Loads the chapter's interlinear words off the main thread; again whenever a pack is installed or removed. */
@Composable
fun rememberInterlinear(slug: String, c: Int): InterlinearState {
    val context = LocalContext.current
    val generation by ContentEvents.generation.collectAsState()
    val state by produceState(InterlinearState(slug, c, false, false, null), slug, c, generation) {
        value = withContext(Dispatchers.IO) {
            val repo = WordStudyRepository.get(context)
            val on = repo.hasStudy(slug)
            InterlinearState(slug, c, true, on, if (on) repo.chapter(slug, c) else null)
        }
    }
    return state
}

/** The site's "Interlinear" checkbox, as a chip beside the Bible versions. */
@Composable
fun InterlinearChip() {
    val prefs = WordPrefs.get(LocalContext.current)
    val on by prefs.interlinear.collectAsState()
    FilterChip(selected = on, onClick = { prefs.setInterlinear(!on) }, label = { Text(stringResource(R.string.site_interlinear)) })
}

/**
 * Above the verses when the interlinear is on: the Greek text choice (SBL, TR, Byz) for the New Testament, or, when the
 * book's study data isn't on the device, the offer to download it (and a way to turn the interlinear off).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InterlinearHeader(state: InterlinearState, bookName: String) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    val prefs = WordPrefs.get(ctx)
    val on by prefs.interlinear.collectAsState()
    if (!on || !state.loaded) return
    val ch = state.chapter
    if (!state.onDevice) {
        MissingPackCard(
            packId = WordStudyRepository.studyPack(state.slug),
            message = stringResource(R.string.words_study_needed, bookName),
            label = { size ->
                if (size != null) res.getString(R.string.words_download_study, bookName, size)
                else res.getString(R.string.words_download_study_nosize, bookName)
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            TextButton(onClick = { prefs.setInterlinear(false) }) { Text(stringResource(R.string.words_hide_interlinear)) }
        }
        return
    }
    if (ch != null && !ch.hebrew && ch.verses.any { v -> v.words.any { it.ed.isNotEmpty() } }) {
        val ed by prefs.edition.collectAsState()
        FlowRow(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.site_greek_text), style = MaterialTheme.typography.labelLarge)
            WordPrefs.EDITIONS.forEach { e ->
                FilterChip(selected = e == ed, onClick = { prefs.setEdition(e) }, label = { Text(e) })
            }
        }
    }
}

/** The interlinear of verse [v] under its text, when the interlinear is on and the chapter's data is loaded. */
@Composable
fun VerseInterlinear(state: InterlinearState, v: Int, onWord: (IlWord) -> Unit) {
    val prefs = WordPrefs.get(LocalContext.current)
    val on by prefs.interlinear.collectAsState()
    val ed by prefs.edition.collectAsState()
    val ch = state.chapter ?: return
    if (!on) return
    val words = ch.words(v, ed)
    if (words.isEmpty()) return
    InterlinearWords(words, ch.hebrew, selected = null, onWord = onWord, modifier = Modifier.padding(top = 6.dp))
}

/**
 * Word blocks as on the site (study/app.js wordCard): the word, its transliteration (in the reader's own script or
 * spelling, [Phon]), gloss, parsing code and Strong's number. Hebrew runs right to left. Tapping a word opens its word study; tapping a parsing code spells it out.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InterlinearWords(words: List<IlWord>, hebrew: Boolean, selected: String?, onWord: (IlWord) -> Unit, modifier: Modifier = Modifier) {
    var parse by remember(words) { mutableStateOf<String?>(null) }
    val lang = rememberUiLang()
    Column(modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalLayoutDirection provides if (hebrew) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                words.forEach { w -> WordBlock(w, lang, w.s.isNotEmpty() && w.s == selected, onWord) { parse = if (parse == it) null else it } }
            }
        }
        parse?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun WordBlock(w: IlWord, lang: String, selected: Boolean, onWord: (IlWord) -> Unit, onParse: (String) -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val wordDesc = stringResource(R.string.site_word_study_x, w.g + if (w.gl.isNotEmpty()) ", ${w.gl}" else "")
    Column(
        Modifier.widthIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            w.g,
            style = MaterialTheme.typography.titleLarge,
            color = if (w.s.isNotEmpty()) MaterialTheme.colorScheme.primary else Color.Unspecified,
            modifier = Modifier.clickable(enabled = w.s.isNotEmpty()) { onWord(w) }.semantics { contentDescription = wordDesc },
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            if (w.tr.isNotEmpty()) {
                val tr = remember(w.tr, w.s, lang) { Phon.convSafe(w.tr, w.s, lang) }
                val dir = if (Phon.rtl(lang)) TextDirection.Rtl else TextDirection.Ltr
                Text(tr, style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic, textDirection = dir))
            }
            Text(w.gl, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (w.m.isNotEmpty()) {
                    val pd = stringResource(R.string.site_parsing_x, w.m + if (w.md.isNotEmpty()) ": ${w.md}" else "")
                    Text(
                        w.m,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.clickable(enabled = w.md.isNotEmpty()) { onParse("${w.m}: ${w.md}") }.semantics { contentDescription = pd },
                    )
                }
                if (w.s.isNotEmpty()) Text(w.s, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The interface language code (en, es, zh-TW…) for the transliteration's script ([Phon]). */
@Composable
internal fun rememberUiLang(): String {
    val context = LocalContext.current
    return remember { Languages.current(context).code }
}
