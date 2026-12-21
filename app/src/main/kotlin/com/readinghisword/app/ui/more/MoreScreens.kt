package com.readinghisword.app.ui.more

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.readinghisword.app.BuildConfig
import com.readinghisword.app.R
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.settings.ReadingSize
import com.readinghisword.app.settings.ThemeMode
import com.readinghisword.app.ui.common.ReadingSizeControl
import com.readinghisword.app.ui.common.RhwTopBar
import com.readinghisword.app.ui.common.readingSizePercent
import com.readinghisword.app.ui.common.rhwApp
import kotlinx.coroutines.launch

@Composable
fun MoreScreen(onLanguage: () -> Unit, onDisplay: () -> Unit, onDownloads: () -> Unit, onAbout: () -> Unit, onLicenses: () -> Unit, onYourData: () -> Unit = {}, onMcheyne: () -> Unit = {}, onSermons: () -> Unit = {}) {
    val context = LocalContext.current
    val lang = remember { Languages.current(context) }
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.site_t_more))
        val beta by rhwApp().betaUpdates.available.collectAsState()
        beta?.let { u ->
            Row(stringResource(R.string.beta_update_title), stringResource(R.string.beta_update_version, u.versionName)) {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.url)))
            }
        }
        Row(stringResource(R.string.settings_language), lang.name, onLanguage)
        Row(stringResource(R.string.display_title), stringResource(R.string.display_summary), onDisplay)
        Row(stringResource(R.string.downloads_title), stringResource(R.string.downloads_summary), onDownloads)
        Row(stringResource(R.string.data_title), stringResource(R.string.data_summary), onYourData)
        Row(stringResource(R.string.site_plan_mcheyne), stringResource(R.string.mcheyne_intro), onMcheyne)
        Row(stringResource(R.string.site_sermons), stringResource(R.string.sermons_summary), onSermons)
        Row(stringResource(R.string.site_about_app), null, onAbout)
        Row(stringResource(R.string.licenses), null, onLicenses)
        Row(stringResource(R.string.website), "readinghisword.com") {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://readinghisword.com/")))
        }
    }
}

@Composable
private fun Row(title: String, value: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

@Composable
fun LanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val langs = Languages.all(context)
    val current = Languages.current(context)
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.site_lang_label), onBack = onBack)
        LazyColumn(Modifier.fillMaxSize().selectableGroup()) {
            items(langs, key = { it.code }) { l ->
                val sel = l.code == current.code
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .selectable(selected = sel, role = Role.RadioButton, onClick = { Languages.choose(l) })
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    RadioButton(selected = sel, onClick = null)
                    Text(l.name, style = MaterialTheme.typography.titleMedium.copy(localeList = LocaleList(l.tag)))
                }
            }
        }
    }
}

/** Display: reading text size (verses and outlines) and the theme (system, light, dark). */
@Composable
fun DisplayScreen(onBack: () -> Unit) {
    val settings = rhwApp().settings
    val scope = rememberCoroutineScope()
    val percent = readingSizePercent()
    val mode by settings.themeMode.collectAsState(initial = ThemeMode.System)
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.display_title), onBack = onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Text(
                stringResource(R.string.text_size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() },
            )
            ReadingSizeControl(
                percent = percent,
                onStep = { d -> scope.launch { settings.stepReadingSize(d) } },
                onReset = { scope.launch { settings.setReadingSizePercent(ReadingSize.DEFAULT) } },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            val body = MaterialTheme.typography.bodyLarge
            Text(
                stringResource(R.string.text_size_sample),
                style = body.copy(fontSize = body.fontSize * (percent / 100f), lineHeight = body.fontSize * (percent / 100f) * 1.6f),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.theme_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() },
            )
            Column(Modifier.selectableGroup()) {
                listOf(
                    ThemeMode.System to R.string.theme_system,
                    ThemeMode.Light to R.string.theme_light,
                    ThemeMode.Dark to R.string.theme_dark,
                ).forEach { (m, label) ->
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(selected = m == mode, role = Role.RadioButton, onClick = { scope.launch { settings.setThemeMode(m) } })
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        RadioButton(selected = m == mode, onClick = null)
                        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.site_about_app), onBack = onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.site_brand), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.privacy_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.site_psalm), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.site_psalm_cite), style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.site_app_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.labelMedium)
            val ctx = LocalContext.current
            androidx.compose.material3.OutlinedButton(onClick = { Feedback.open(ctx) }) { Text(stringResource(R.string.feedback_title)) }
            Text(
                stringResource(R.string.feedback_note, Feedback.ADDRESS),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val resources = LocalResources.current
    val ofl = remember { resources.openRawResource(R.raw.ofl).bufferedReader().use { it.readText() } }
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.licenses), onBack = onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.licenses_body), style = MaterialTheme.typography.bodyLarge)
            // The fonts' license travels with them (SIL OFL 1.1, condition 2).
            Text(ofl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
