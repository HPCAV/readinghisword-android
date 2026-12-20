package com.readinghisword.app.ui.notes

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.ui.bible.highlightColor
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.app.ui.theme.isAppInDarkTheme
import com.readinghisword.app.userdata.Mark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private enum class Filter { All, Bookmarks, Highlights, Notes }

/** Bookmarks, highlights and notes on this device, with export and import in the website's file format. */
@Composable
fun NotesScreen(onOpen: (Mark) -> Unit) {
    val app = rhwApp()
    val context = LocalContext.current
    val res = LocalResources.current
    val user = userDataState()
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    var query by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<Mark?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(app.userData.exportJson().toByteArray()) } }.isSuccess
            }
            Toast.makeText(context, if (ok) R.string.export_done else R.string.site_err_storage, Toast.LENGTH_SHORT).show()
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val msg = runCatching {
                val text = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                val (added, updated) = app.userData.import(text)
                res.getString(R.string.site_imported, added.toString(), updated.toString())
            }.getOrElse { res.getString(R.string.site_bad_import) }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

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
        RhwTopBar(stringResource(R.string.site_my_notes))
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
        LazyColumn(Modifier.weight(1f)) {
            if (user.marks.isEmpty()) {
                item { Text(stringResource(R.string.site_notes_empty), Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge) }
            } else if (items.isEmpty()) {
                item { Text(stringResource(R.string.site_no_match), Modifier.padding(20.dp)) }
            }
            items(items, key = { it.key }) { m -> MarkRow(m, onClick = { onOpen(m) }, onDelete = { confirmDelete = m }) }
            item {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.site_backup_h), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium)
                    val n = user.marks.size
                    Text(
                        if (n == 1) stringResource(R.string.site_items_here1, "1") else stringResource(R.string.site_items_here_n, n.toString()),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { exporter.launch("reading-his-word-notes-${LocalDate.now()}.json") }) { Text(stringResource(R.string.site_export_btn)) }
                        OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text(stringResource(R.string.site_import_btn)) }
                    }
                }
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
private fun MarkRow(m: Mark, onClick: () -> Unit, onDelete: () -> Unit) {
    val dark = isAppInDarkTheme()
    val bg = highlightColor(m.highlight, dark)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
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
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.site_delete)) }
    }
    HorizontalDivider()
}
