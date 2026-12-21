package com.readinghisword.app.ui.notes

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.common.rhwApp
import com.readinghisword.app.userdata.sync.SyncEngine
import java.text.DateFormat
import java.util.Date

private const val MIN_SYNC_PASSPHRASE = 8

/**
 * Settings › Your data › Sync (docs/kit/05): choose a folder in any storage the reader already uses, see when it
 * last synced and any problem in plain words, sync now, protect the files with a passphrase, stop syncing.
 */
@Composable
fun SyncSection() {
    val sync = rhwApp().sync
    val st by sync.status.collectAsState()
    var confirmStop by remember { mutableStateOf(false) }
    var editPass by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) sync.choose(uri)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.sync_h), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.sync_p), style = MaterialTheme.typography.bodyMedium)
        if (!st.on) {
            Button(onClick = { picker.launch(null) }) { Text(stringResource(R.string.sync_choose)) }
        } else {
            Text(
                stringResource(R.string.sync_folder, st.folderName ?: stringResource(R.string.sync_folder_unnamed)),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (st.running) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.padding(end = 10.dp).size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.sync_running), style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                val last = remember(st.lastSuccess) {
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Languages.dateLocale()).format(Date(st.lastSuccess))
                }
                Text(
                    if (st.lastSuccess > 0) stringResource(R.string.sync_last, last) else stringResource(R.string.sync_never),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            st.lastSummary?.let { s ->
                Text(stringResource(R.string.sync_changes, s.added, s.updated, s.deleted), style = MaterialTheme.typography.bodySmall)
            }
            SyncEngine.Problem.entries.filter { it in st.problems }.forEach { p ->
                Text(
                    stringResource(
                        when (p) {
                            SyncEngine.Problem.NO_ACCESS -> R.string.sync_err_access
                            SyncEngine.Problem.UNREACHABLE -> R.string.sync_err_unreachable
                            SyncEngine.Problem.NEED_PASSPHRASE -> R.string.sync_err_need_pass
                            SyncEngine.Problem.WRONG_PASSPHRASE -> R.string.sync_err_wrong_pass
                            SyncEngine.Problem.DAMAGED -> R.string.sync_err_damaged
                        },
                    ),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !st.running, onClick = { sync.syncNow() }) { Text(stringResource(R.string.sync_now)) }
                OutlinedButton(onClick = { picker.launch(st.folder) }) { Text(stringResource(R.string.sync_change)) }
                TextButton(onClick = { confirmStop = true }) { Text(stringResource(R.string.sync_stop)) }
            }
        }
        if (st.hasPassphrase) {
            Text(stringResource(R.string.sync_protected), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { editPass = true }) { Text(stringResource(R.string.sync_change_pass)) }
                TextButton(onClick = { sync.setPassphrase(null) }) { Text(stringResource(R.string.sync_remove_pass)) }
            }
        } else if (st.on) {
            TextButton(onClick = { editPass = true }) { Text(stringResource(R.string.sync_protect)) }
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            text = { Text(stringResource(R.string.sync_stop_q)) },
            confirmButton = { TextButton(onClick = { sync.stop(); confirmStop = false }) { Text(stringResource(R.string.sync_stop)) } },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text(stringResource(R.string.site_cancel)) } },
        )
    }
    if (editPass) {
        var p1 by remember { mutableStateOf("") }
        var p2 by remember { mutableStateOf("") }
        val error = when {
            p1.length < MIN_SYNC_PASSPHRASE -> R.string.data_passphrase_short
            p1 != p2 -> R.string.data_passphrase_mismatch
            else -> null
        }
        AlertDialog(
            onDismissRequest = { editPass = false },
            title = { Text(stringResource(R.string.sync_protect)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sync_protect_p), style = MaterialTheme.typography.bodyMedium)
                    SyncPassField(p1, { p1 = it }, R.string.data_passphrase)
                    SyncPassField(p2, { p2 = it }, R.string.data_passphrase_again)
                    if (error != null && (p1.isNotEmpty() || p2.isNotEmpty())) {
                        Text(stringResource(error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = error == null, onClick = { sync.setPassphrase(p1); editPass = false }) { Text(stringResource(R.string.sync_save_pass)) }
            },
            dismissButton = { TextButton(onClick = { editPass = false }) { Text(stringResource(R.string.site_cancel)) } },
        )
    }
}

@Composable
private fun SyncPassField(value: String, onChange: (String) -> Unit, label: Int) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Text(stringResource(label)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}
