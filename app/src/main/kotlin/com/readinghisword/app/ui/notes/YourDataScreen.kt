package com.readinghisword.app.ui.notes

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.ui.common.userDataState
import com.readinghisword.app.userdata.ExportCrypto
import com.readinghisword.app.userdata.Mark
import com.readinghisword.app.userdata.UserDataMerge
import com.readinghisword.app.userdata.UserDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

private const val MIN_PASSPHRASE = 8

/**
 * Settings › Your data (docs/kit/05): export (JSON for machines, optional Markdown for people, optional
 * passphrase), import with a summary and Undo, and Recently deleted. Files go only where the reader picks
 * (the Storage Access Framework); nothing is sent anywhere.
 */
@Composable
fun YourDataScreen(onBack: () -> Unit) {
    val app = rhwApp()
    val store = app.userData
    val context = LocalContext.current
    val res = LocalResources.current
    val user = userDataState()
    val canUndo by store.canUndoImport.collectAsState()
    val scope = rememberCoroutineScope()

    var withMarkdown by rememberSaveable { mutableStateOf(false) }
    var protect by rememberSaveable { mutableStateOf(false) }
    var pass1 by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<Int?>(null) }
    var summary by remember { mutableStateOf<UserDataMerge.Summary?>(null) }
    var pendingImport by remember { mutableStateOf<String?>(null) }   // a protected file waiting for its passphrase
    var importPass by remember { mutableStateOf("") }
    var importPassError by remember { mutableStateOf(false) }
    var confirmPurge by remember { mutableStateOf<Mark?>(null) }
    var confirmPurgeAll by remember { mutableStateOf(false) }

    // Callers may be on a database thread; toasts need the main thread.
    fun toast(msg: String) { android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(context, msg, Toast.LENGTH_LONG).show() } }

    val passError = when {
        !protect -> null
        pass1.length < MIN_PASSPHRASE -> R.string.data_passphrase_short
        pass1 != pass2 -> R.string.data_passphrase_mismatch
        else -> null
    }

    val mdSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) scope.launch {
            val ok = writeTo(context, uri) {
                val books = app.content.books
                store.exportMarkdown(
                    bookOrder = { slug -> books.indexOfFirst { it.slug == slug }.takeIf { it >= 0 } },
                    bookName = { slug -> books.firstOrNull { it.slug == slug }?.name },
                )
            }
            toast(res.getString(if (ok) R.string.export_done else R.string.site_err_storage))
        }
    }
    val jsonSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = R.string.data_exporting
            val passphrase = pass1.takeIf { protect }
            val ok = writeTo(context, uri) { store.exportText(passphrase) }
            busy = null
            if (ok && withMarkdown) {
                toast(res.getString(R.string.data_export_md_next))
                mdSaver.launch("readinghisword-notes-${LocalDate.now()}.md")
            } else {
                toast(res.getString(if (ok) R.string.export_done else R.string.site_err_storage))
            }
        }
    }

    fun runImport(text: String, passphrase: String?) = scope.launch {
        busy = R.string.data_importing
        try {
            summary = store.importFile(text, passphrase)
            pendingImport = null
            importPass = ""
        } catch (_: UserDataStore.PassphraseNeeded) {
            pendingImport = text
        } catch (_: ExportCrypto.WrongPassphrase) {
            pendingImport = text
            importPassError = true
        } catch (_: Exception) {
            pendingImport = null
            toast(res.getString(R.string.site_bad_import))
        } finally {
            busy = null
        }
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
            }
            if (text == null) toast(res.getString(R.string.import_failed)) else runImport(text, null)
        }
    }

    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.data_title), onBack = onBack)
        LazyColumn(Modifier.weight(1f)) {
            // ---- sync (Phase 5): its own item, so the rest of the screen stays as it was ----
            item {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium)
                    SyncSection()
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {

                    // ---- export ----
                    Text(stringResource(R.string.data_export_h), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    Text(stringResource(R.string.data_export_p), style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = withMarkdown, onCheckedChange = { withMarkdown = it })
                        Text(stringResource(R.string.data_export_md), style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.data_export_protect), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = protect, onCheckedChange = { protect = it })
                    }
                    if (protect) {
                        PassField(pass1, { pass1 = it }, R.string.data_passphrase)
                        PassField(pass2, { pass2 = it }, R.string.data_passphrase_again)
                        if (passError != null && (pass1.isNotEmpty() || pass2.isNotEmpty())) {
                            Text(stringResource(passError), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(stringResource(R.string.data_passphrase_warn), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        enabled = busy == null && passError == null,
                        onClick = { jsonSaver.launch("readinghisword-${LocalDate.now()}.json") },
                    ) { Text(stringResource(R.string.data_export_btn)) }

                    // ---- import ----
                    Text(stringResource(R.string.data_import_h), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
                    Text(stringResource(R.string.data_import_p), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(
                        enabled = busy == null,
                        onClick = { opener.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    ) { Text(stringResource(R.string.data_import_btn)) }

                    busy?.let {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.padding(end = 12.dp))
                            Text(stringResource(it))
                        }
                    }
                    summary?.let { s -> ImportSummaryCard(s, canUndo) {
                        scope.launch {
                            if (store.undoImport()) toast(res.getString(R.string.data_undone))
                            summary = null
                        }
                    } }

                    // ---- recently deleted ----
                    Text(stringResource(R.string.data_deleted_h), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
                    Text(
                        stringResource(if (user.deleted.isEmpty()) R.string.data_deleted_empty else R.string.data_deleted_p),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (user.deleted.isNotEmpty()) {
                        TextButton(onClick = { confirmPurgeAll = true }) { Text(stringResource(R.string.data_empty_deleted)) }
                    }
                }
                HorizontalDivider()
            }
            items(user.deleted, key = { "del:" + it.key }) { m ->
                DeletedRow(
                    m,
                    onRestore = { scope.launch { store.restoreMark(m.key); toast(res.getString(R.string.data_restored)) } },
                    onPurge = { confirmPurge = m },
                )
            }
        }
    }

    pendingImport?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingImport = null; importPass = ""; importPassError = false },
            title = { Text(stringResource(R.string.data_import_h)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.data_import_protected))
                    PassField(importPass, { importPass = it; importPassError = false }, R.string.data_passphrase)
                    if (importPassError) Text(stringResource(R.string.data_wrong_passphrase), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = importPass.isNotEmpty() && busy == null, onClick = { runImport(text, importPass) }) { Text(stringResource(R.string.data_open_btn)) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null; importPass = ""; importPassError = false }) { Text(stringResource(R.string.site_cancel)) } },
        )
    }
    confirmPurge?.let { m ->
        AlertDialog(
            onDismissRequest = { confirmPurge = null },
            text = { Text(stringResource(R.string.data_delete_forever_q)) },
            confirmButton = { TextButton(onClick = { scope.launch { store.purgeMark(m.key) }; confirmPurge = null }) { Text(stringResource(R.string.data_delete_forever)) } },
            dismissButton = { TextButton(onClick = { confirmPurge = null }) { Text(stringResource(R.string.site_cancel)) } },
        )
    }
    if (confirmPurgeAll) {
        AlertDialog(
            onDismissRequest = { confirmPurgeAll = false },
            text = { Text(stringResource(R.string.data_empty_deleted_q)) },
            confirmButton = { TextButton(onClick = { scope.launch { store.purgeAllDeleted() }; confirmPurgeAll = false }) { Text(stringResource(R.string.data_delete_forever)) } },
            dismissButton = { TextButton(onClick = { confirmPurgeAll = false }) { Text(stringResource(R.string.site_cancel)) } },
        )
    }
}

@Composable
private fun PassField(value: String, onChange: (String) -> Unit, label: Int) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Text(stringResource(label)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ImportSummaryCard(s: UserDataMerge.Summary, canUndo: Boolean, onUndo: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (!s.changed && s.conflicts == 0) stringResource(R.string.data_import_nothing)
                else stringResource(R.string.data_import_summary, s.added, s.updated, s.deleted, s.conflicts),
                style = MaterialTheme.typography.titleSmall,
            )
            if (s.conflicts > 0) Text(stringResource(R.string.data_import_conflicts_note), style = MaterialTheme.typography.bodySmall)
            if (canUndo) {
                Row {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onUndo) { Text(stringResource(R.string.data_undo)) }
                }
            }
        }
    }
}

@Composable
private fun DeletedRow(m: Mark, onRestore: () -> Unit, onPurge: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)) {
        Text(m.label.ifEmpty { m.key }, style = MaterialTheme.typography.titleMedium)
        if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
        val whenDeleted = remember(m.deletedAt) { DateFormat.getDateInstance(DateFormat.MEDIUM, Languages.dateLocale()).format(Date(m.deletedAt ?: 0L)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.data_deleted_on, whenDeleted), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onRestore) { Text(stringResource(R.string.data_restore)) }
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = onPurge) { Text(stringResource(R.string.data_delete_forever)) }
        }
    }
    HorizontalDivider()
}

/** Writes [text] to a document the reader picked; false if that place couldn't be written. */
private suspend fun writeTo(context: android.content.Context, uri: Uri, text: suspend () -> String): Boolean = withContext(Dispatchers.Default) {
    runCatching {
        val body = text()
        withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(body.toByteArray()) } ?: error("no stream") }
    }.isSuccess
}
