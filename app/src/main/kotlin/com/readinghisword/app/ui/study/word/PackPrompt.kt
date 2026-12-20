package com.readinghisword.app.ui.study.word

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.readinghisword.app.R
import com.readinghisword.core.content.ContentEngine
import com.readinghisword.core.content.ManifestPack
import com.readinghisword.core.content.PackWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A pack the feature needs isn't on the device: says what it brings and offers "Download … (size)", which queues it
 * through the content engine (Wi‑Fi rule, progress on the Downloads page). Never fetches anything itself.
 * The size comes from the last manifest the app fetched; without one the button has no size and the worker fetches it.
 */
@Composable
fun MissingPackCard(
    packId: String,
    message: String,
    label: (size: String?) -> String,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    // The engine needs WorkManager, which is always there in the app (androidx.startup); without it (some tests) the card only informs.
    val engine = remember { runCatching { ContentEngine.get(context) }.getOrNull() }
    val offer by produceState<ManifestPack?>(null, packId) {
        value = withContext(Dispatchers.IO) { runCatching { engine?.feed?.cached()?.pack(packId) }.getOrNull() }
    }
    val scope = rememberCoroutineScope()
    val work by remember(engine) { engine?.work ?: flowOf(emptyList()) }.collectAsState(initial = emptyList())
    val mine = work.lastOrNull { it.id == packId }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            val size = offer?.bytes?.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) }
            when (mine?.state) {
                WorkInfo.State.RUNNING -> PackProgress(mine)
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> Text(stringResource(R.string.pack_waiting), style = MaterialTheme.typography.bodyMedium)
                else -> {
                    if (mine?.state == WorkInfo.State.FAILED) {
                        Text(stringResource(R.string.pack_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    FilledTonalButton(onClick = { if (engine != null) scope.launch(Dispatchers.IO) { runCatching { queuePack(engine, packId, offer) } } }, enabled = engine != null) { Text(label(size)) }
                }
            }
            extra()
        }
    }
}

@Composable
private fun PackProgress(w: PackWork) {
    val pct = if (w.total > 0) (w.done * 100 / w.total).toInt() else 0
    Text(stringResource(R.string.pack_downloading, pct), style = MaterialTheme.typography.bodyMedium)
    LinearProgressIndicator(progress = { if (w.total > 0) w.done.toFloat() / w.total else 0f }, modifier = Modifier.fillMaxWidth())
}

/** Queues [packId] and any pack it requires that isn't on the device (the audio pack requires the words pack). */
fun queuePack(engine: ContentEngine, packId: String, offer: ManifestPack?) {
    val manifest = engine.feed.cached()
    offer?.requires?.filter { engine.store.current(it) == null }?.forEach { req ->
        engine.enqueueInstall(req, manifest?.pack(req)?.bytes ?: Long.MAX_VALUE)
    }
    engine.enqueueInstall(packId, offer?.bytes ?: Long.MAX_VALUE)
}
