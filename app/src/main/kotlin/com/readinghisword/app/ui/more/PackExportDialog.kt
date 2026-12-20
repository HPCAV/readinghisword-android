package com.readinghisword.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R

/**
 * "Save packs to one file": the reader picks packs on this device for one `.rhwpack` (the feed's bundle layout,
 * docs/app-feed.md on the website), which another device imports offline from Downloads › Import a pack file.
 * [packs] are (id, name); all are ticked to start with.
 */
@Composable
fun PackExportDialog(packs: List<Pair<String, String>>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(packs.map { it.first }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pack_export_many)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.pack_export_many_p), style = MaterialTheme.typography.bodyMedium)
                packs.forEach { (id, name) ->
                    val on = id in chosen
                    Row(
                        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Checkbox, onValueChange = { v ->
                            chosen = if (v) packs.map { it.first }.filter { it in chosen || it == id } else chosen - id
                        }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = { onSave(chosen) }) { Text(stringResource(R.string.pack_export_many_btn)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.site_cancel)) } },
    )
}
