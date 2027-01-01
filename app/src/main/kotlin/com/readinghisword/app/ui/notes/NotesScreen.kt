package com.readinghisword.app.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.ui.bible.highlightColor
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.app.ui.theme.isAppInDarkTheme
import com.readinghisword.app.userdata.Mark
import kotlinx.coroutines.launch

private enum class Filter { All, Bookmarks, Highlights, Notes }

/**
 * Bookmarks, highlights and notes on this device; export, import and Recently deleted are in [YourDataScreen].
 * The share button turns the list into a picker: the reader ticks items (the filters and search still work, and
 * ticks are kept while they change), then shares or copies them as text (ShareNotes.kt).
 */
@Composable
fun NotesScreen(onOpen: (Mark) -> Unit, onYourData: () -> Unit = {}) {
    val app = rhwApp()
    val user = userDataState()
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    var query by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<Mark?>(null) }

    val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf(false) }
    var pickedKeys by rememberSaveable { mutableStateOf(listOf<String>()) }
    val picked = pickedKeys.filter { it in user.marks }   // one may have been deleted by a sync meanwhile
    fun stopPicking() { picking = false; pickedKeys = emptyList() }
    BackHandler(enabled = picking) { stopPicking() }

    val items = user.marks.values
        .filter {
            when (filter) {
                Filter.All -> true
                Filter.Bookmarks -> it.bookmarked
                Filter.Highlights -> it.highlight.isNotEmpty()
                Filter.Notes -> it.note.isNotBlank()
            }
        }
        .filter { m -> query.isBlank() || listOf(m.label, m.note, m.text).any { it.contains(query.trim(), ignoreCase = true) } }
        .sortedByDescending { it.ts }

    Column(Modifier.fillMaxSize()) {
        if (picking) {
            RhwTopBar(
                stringResource(R.string.share_notes_title),
                onBack = ::stopPicking,
                subtitle = stringResource(R.string.share_notes_count, picked.size),
            )
            Text(stringResource(R.string.share_notes_p), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
        } else {
            RhwTopBar(stringResource(R.string.site_my_notes), actions = {
                if (user.marks.isNotEmpty()) {
                    IconButton(onClick = { picking = true }) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share_notes_title))
                    }
                }
            })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Filter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = {
                        Text(stringResource(when (f) {
                            Filter.All -> R.string.site_all
                            Filter.Bookmarks -> R.string.site_bookmarks
                            Filter.Highlights -> R.string.site_highlights
                            Filter.Notes -> R.string.site_t_notes
                        }))
                    },
                )
            }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text(stringResource(R.string.site_filter_ph)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (picking) {
            Row(Modifier.padding(horizontal = 8.dp)) {
                TextButton(enabled = items.any { it.key !in picked }, onClick = { pickedKeys = (picked + items.map { it.key }).distinct() }) {
                    Text(stringResource(R.string.share_notes_all))
                }
                TextButton(enabled = picked.isNotEmpty(), onClick = { pickedKeys = emptyList() }) { Text(stringResource(R.string.share_notes_none)) }
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            if (user.marks.isEmpty()) {
                item { Text(stringResource(R.string.site_notes_empty), Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge) }
            } else if (items.isEmpty()) {
                item { Text(stringResource(R.string.site_no_match), Modifier.padding(20.dp)) }
            }
            items(items, key = { it.key }) { m ->
                if (picking) {
                    val on = m.key in picked
                    MarkRow(m, Modifier.toggleable(value = on, role = Role.Checkbox, onValueChange = { pickedKeys = if (it) picked + m.key else picked - m.key })) {
                        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    }
                } else {
                    MarkRow(m, Modifier.clickable { onOpen(m) }) {
                        IconButton(onClick = { confirmDelete = m }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.site_delete)) }
                    }
                }
            }
            if (!picking) item {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.site_backup_h), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium)
                    val n = user.marks.size
                    Text(
                        if (n == 1) stringResource(R.string.site_items_here1, "1") else stringResource(R.string.site_items_here_n, n.toString()),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onYourData) { Text(stringResource(R.string.data_open)) }
                        if (user.deleted.isNotEmpty()) {
                            TextButton(onClick = onYourData) { Text(stringResource(R.string.data_deleted_count, user.deleted.size)) }
                        }
                    }
                }
            }
        }
        if (picking) {
            fun text(): String {
                val books = app.content.books
                return app.userData.shareMarkdown(
                    picked.toSet(),
                    bookOrder = { slug -> books.indexOfFirst { it.slug == slug }.takeIf { it >= 0 } },
                    bookName = { slug -> books.firstOrNull { it.slug == slug }?.name },
                )
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                OutlinedButton(enabled = picked.isNotEmpty(), onClick = { ShareNotes.copy(context, text()) }) { Text(stringResource(R.string.copy)) }
                Button(enabled = picked.isNotEmpty(), onClick = { ShareNotes.share(context, text()) }) { Text(stringResource(R.string.site_share)) }
            }
        }
    }

    confirmDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            text = { Text(stringResource(R.string.site_delete_q)) },
            confirmButton = { TextButton(onClick = { scope.launch { app.userData.deleteMark(m.key) }; confirmDelete = null }) { Text(stringResource(R.string.site_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.site_cancel)) } },
        )
    }
}

@Composable
private fun MarkRow(m: Mark, action: Modifier, trailing: @Composable () -> Unit) {
    val dark = isAppInDarkTheme()
    val bg = highlightColor(m.highlight, dark)
    Row(Modifier.fillMaxWidth().then(action).padding(start = 20.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
        Column(Modifier.weight(1f)) {
            val kind = stringResource(when (m.type) { "verse" -> R.string.site_k_verse; "outline" -> R.string.site_k_outline; else -> R.string.site_k_lesson })
            val flags = listOfNotNull(
                kind,
                stringResource(R.string.site_bookmarked).takeIf { m.bookmarked },
                stringResource(R.string.site_highlighted).takeIf { m.highlight.isNotEmpty() },
            ).joinToString(" · ")
            Text(flags, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(m.label, style = MaterialTheme.typography.titleMedium)
            if (m.text.isNotBlank()) {
                Text(
                    m.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3,
                    modifier = if (bg != null) Modifier.padding(top = 2.dp).background(bg) else Modifier.padding(top = 2.dp),
                )
            }
            if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
        }
        trailing()
    }
    HorizontalDivider()
}
