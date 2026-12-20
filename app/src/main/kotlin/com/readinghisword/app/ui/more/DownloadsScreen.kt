package com.readinghisword.app.ui.more

import android.content.res.Resources
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.readinghisword.app.R
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.core.content.ContentEngine
import com.readinghisword.core.content.ContentEvents
import com.readinghisword.core.content.ManifestPack
import com.readinghisword.core.content.PackStatus
import com.readinghisword.core.content.PackWork
import com.readinghisword.core.content.UnsupportedManifestException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Names for the bundled packs, shown before the feed's manifest (which has titles for every pack) is known. */
private fun packName(resources: Resources, id: String, feedTitle: String): String = when (id) {
    "bible-kjv" -> resources.getString(R.string.kjv_name)
    "bible-bsb" -> resources.getString(R.string.pack_name_bible_bsb)
    "outlines-en" -> resources.getString(R.string.pack_name_outlines_en)
    "lessons-index" -> resources.getString(R.string.pack_name_lessons_index)
    "figures" -> resources.getString(R.string.pack_name_figures)
    "study-core" -> resources.getString(R.string.pack_name_study_core)
    "ui" -> resources.getString(R.string.pack_name_ui)
    "plans" -> resources.getString(R.string.pack_name_plans)
    else -> feedTitle
}

/**
 * Downloads & storage (docs/kit/02-ARCHITECTURE.md, "Offline model"): space used and free, packs on the
 * device with version and size, the mobile-data switch, check for updates, remove, and .rhwpack transfer.
 */
@Composable
fun DownloadsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val engine = remember { ContentEngine.get(context) }
    val scope = rememberCoroutineScope()
    val generation by ContentEvents.generation.collectAsState()
    val allowMobile by engine.allowMobileData.collectAsState()
    val work by engine.work.collectAsState(initial = emptyList())

    var refresh by remember { mutableStateOf(0) }
    var packs by remember { mutableStateOf<List<PackStatus>>(emptyList()) }
    var available by remember { mutableStateOf<List<ManifestPack>>(emptyList()) }
    var used by remember { mutableStateOf(0L) }
    var free by remember { mutableStateOf(0L) }
    var checking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf<PackStatus?>(null) }
    var exportIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var chooseExport by remember { mutableStateOf(false) }

    val finishedWork = work.count { it.state == WorkInfo.State.SUCCEEDED }
    LaunchedEffect(generation, refresh, finishedWork) {
        withContext(Dispatchers.IO) {
            val statuses = engine.statuses()
            val onDevice = statuses.map { it.id }.toSet()
            packs = statuses
            available = engine.feed.cached()?.packs?.filter { !it.retired && it.id !in onDevice } ?: emptyList()
            used = engine.store.usedBytes()
            free = engine.store.freeBytes()
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val ids = exportIds
        if (uri != null && ids.isNotEmpty()) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { engine.rhwPack.export(ids, it) } }.isSuccess
            }
            Toast.makeText(context, if (ok) R.string.export_done else R.string.site_err_storage, Toast.LENGTH_SHORT).show()
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val r = context.contentResolver.openInputStream(uri)!!.use { engine.rhwPack.import(it) }
                    if (r.installed.isEmpty()) resources.getString(R.string.import_pack_same)
                    else resources.getString(R.string.import_pack_done, r.installed.joinToString(", ") { packName(resources, it, it) })
                }.getOrElse { resources.getString(R.string.import_failed) }
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            refresh++
        }
    }

    fun size(b: Long) = Formatter.formatShortFileSize(context, b)

    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.downloads_title), onBack = onBack)
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.storage_used, size(used)), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.storage_free, size(free)), style = MaterialTheme.typography.bodyLarge)
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(value = allowMobile, role = Role.Switch, onValueChange = { v ->
                            scope.launch(Dispatchers.IO) { engine.setAllowMobileData(v) }
                        })
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.allow_mobile_data), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.allow_mobile_data_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = allowMobile, onCheckedChange = null)
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val needApp = stringResource(R.string.updates_need_app)
                    val offline = stringResource(R.string.updates_offline)
                    val none = stringResource(R.string.updates_none)
                    Button(enabled = !checking, onClick = {
                        checking = true
                        message = null
                        scope.launch {
                            message = try {
                                val queued = engine.checkForUpdates()
                                if (queued.isEmpty()) none else resources.getQuantityString(R.plurals.updates_queued, queued.size, queued.size)
                            } catch (_: UnsupportedManifestException) {
                                needApp
                            } catch (_: Exception) {
                                offline
                            }
                            checking = false
                            refresh++
                        }
                    }) { Text(stringResource(if (checking) R.string.checking_updates else R.string.check_updates)) }
                    OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.import_pack)) }
                }
                if (packs.size > 1) {
                    TextButton(onClick = { chooseExport = true }, modifier = Modifier.padding(start = 8.dp)) {
                        Text(stringResource(R.string.pack_export_many))
                    }
                }
                message?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                }
                HorizontalDivider()
                SectionTitle(stringResource(R.string.packs_on_device))
            }
            items(packs, key = { it.id }) { p ->
                PackRow(
                    name = packName(resources, p.id, p.title),
                    detail = buildList {
                        add(resources.getString(R.string.pack_version_size, p.version.orEmpty().take(8), size(p.totalBytes)))
                        add(resources.getString(if (p.installed) R.string.pack_downloaded else R.string.pack_builtin))
                        if (p.updateAvailable) add(resources.getString(R.string.pack_update_available))
                    }.joinToString(" · "),
                    work = work.firstOrNull { it.id == p.id },
                ) {
                    if (p.updateAvailable) {
                        TextButton(onClick = {
                            val bytes = engine.feed.cached()?.pack(p.id)?.bytes ?: Long.MAX_VALUE
                            engine.enqueueInstall(p.id, bytes)
                        }) { Text(stringResource(R.string.pack_download)) }
                    }
                    TextButton(onClick = { exportIds = listOf(p.id); exporter.launch("${p.id}.rhwpack") }) { Text(stringResource(R.string.pack_export)) }
                    if (p.installed) TextButton(onClick = { confirmRemove = p }) { Text(stringResource(R.string.pack_remove)) }
                }
            }
            if (available.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.packs_available)) }
                items(available, key = { "a:" + it.id }) { p ->
                    PackRow(name = p.title, detail = size(p.bytes), work = work.firstOrNull { it.id == p.id }) {
                        TextButton(onClick = { engine.enqueueInstall(p.id, p.bytes) }) { Text(stringResource(R.string.pack_download)) }
                    }
                }
            }
        }
    }

    if (chooseExport) {
        PackExportDialog(
            packs = packs.map { it.id to packName(resources, it.id, it.title) },
            onDismiss = { chooseExport = false },
            onSave = { ids ->
                chooseExport = false
                exportIds = ids
                exporter.launch(if (ids.size == 1) "${ids[0]}.rhwpack" else "readinghisword-packs-${java.time.LocalDate.now()}.rhwpack")
            },
        )
    }
    confirmRemove?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text(stringResource(R.string.pack_remove_q, packName(resources, p.id, p.title))) },
            text = { Text(stringResource(if (p.bundled) R.string.pack_remove_bundled else R.string.pack_remove_download)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    scope.launch { engine.remove(p.id) }
                }) { Text(stringResource(R.string.pack_remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text(stringResource(R.string.site_cancel)) } },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun PackRow(name: String, detail: String, work: PackWork?, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 4.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (work?.state) {
            WorkInfo.State.RUNNING -> {
                val pct = if (work.total > 0) (work.done * 100 / work.total).toInt() else 0
                Text(stringResource(R.string.pack_downloading, pct), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(
                    progress = { if (work.total > 0) work.done.toFloat() / work.total else 0f },
                    modifier = Modifier.fillMaxWidth().padding(end = 12.dp, top = 4.dp),
                )
            }
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                Text(stringResource(R.string.pack_waiting), style = MaterialTheme.typography.bodyMedium)
            WorkInfo.State.FAILED -> Text(
                stringResource(
                    when (work.error) {
                        "nospace" -> R.string.pack_failed_space
                        "hash", "invalid" -> R.string.pack_failed_bad
                        "format" -> R.string.updates_need_app
                        else -> R.string.pack_failed
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            else -> Unit
        }
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) { actions() }
    }
    HorizontalDivider()
}
