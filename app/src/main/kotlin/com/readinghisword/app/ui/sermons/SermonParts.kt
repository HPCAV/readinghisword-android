package com.readinghisword.app.ui.sermons

import android.annotation.SuppressLint
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.readinghisword.app.R
import com.readinghisword.app.content.SermonPacks
import com.readinghisword.core.content.ContentEngine
import com.readinghisword.core.content.ManifestPack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The reader's sermon options, one per process. */
object SermonOptions {
    @SuppressLint("StaticFieldLeak")
    @Volatile private var instance: Pair<android.content.Context, SermonPacks>? = null

    fun get(context: android.content.Context): SermonPacks {
        val appContext = context.applicationContext
        instance?.takeIf { it.first === appContext }?.let { return it.second }
        return synchronized(this) {
            instance?.takeIf { it.first === appContext }?.second ?: SermonPacks(appContext).also { instance = appContext to it }
        }
    }
}

/**
 * A pack that isn't on the device: "[label] (size)", queued through the content engine (never fetched here), with the
 * engine's progress. The size comes from the feed's last manifest; when the app has none yet it asks the feed once.
 */
@Composable
fun PackPrompt(packId: String, label: String, message: String? = null, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val engine = remember { ContentEngine.get(context) }
    val work by engine.work.collectAsState(initial = emptyList())
    var pack by remember(packId) { mutableStateOf<ManifestPack?>(null) }
    var offline by remember(packId) { mutableStateOf(false) }
    var queued by remember(packId) { mutableStateOf(false) }
    LaunchedEffect(packId) {
        withContext(Dispatchers.IO) {
            pack = engine.feed.cached()?.pack(packId)
            if (pack == null) pack = runCatching { engine.feed.fetch().manifest.pack(packId) }.getOrNull()
            offline = pack == null
        }
    }
    val w = work.lastOrNull { it.id == packId && !it.state.isFinished } ?: work.lastOrNull { it.id == packId }
    val size = pack?.bytes?.let { Formatter.formatShortFileSize(context, it) }
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (message != null) Text(message, style = MaterialTheme.typography.bodyLarge)
        val busy = w != null && !w.state.isFinished
        Button(
            onClick = {
                queued = true
                engine.enqueueInstall(packId, pack?.bytes ?: Long.MAX_VALUE)
            },
            enabled = !busy,
        ) { Text(if (size != null) stringResource(R.string.sermons_with_size, label, size) else label) }
        when (w?.state) {
            WorkInfo.State.RUNNING -> {
                val pct = if (w.total > 0) (w.done * 100 / w.total).toInt() else 0
                Text(stringResource(R.string.pack_downloading, pct), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
            }
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> Text(stringResource(R.string.sermons_queued), style = MaterialTheme.typography.bodyMedium)
            WorkInfo.State.FAILED -> Text(
                stringResource(
                    when (w.error) {
                        "nospace" -> R.string.pack_failed_space
                        "invalid", "hash" -> R.string.pack_failed_bad
                        else -> R.string.pack_failed
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            else -> if (queued) Text(stringResource(R.string.sermons_queued), style = MaterialTheme.typography.bodyMedium)
            else if (offline) Text(stringResource(R.string.sermons_feed_offline), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Sermons in other languages" (kept for the reader; the site lists only the reader's language). */
@Composable
fun AllLanguagesSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.sermons_all_langs), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.sermons_all_langs_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = null)
    }
    HorizontalDivider()
}

@Composable
fun SectionHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
fun NavRow(title: String, value: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (!value.isNullOrEmpty()) Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}
