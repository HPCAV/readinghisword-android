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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.readinghisword.app.BuildConfig
import com.readinghisword.app.R
import com.readinghisword.app.ui.Languages
import com.readinghisword.app.ui.common.RhwTopBar

@Composable
fun MoreScreen(onLanguage: () -> Unit, onDownloads: () -> Unit, onAbout: () -> Unit, onLicenses: () -> Unit) {
    val context = LocalContext.current
    val lang = remember { Languages.current(context) }
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.site_t_more))
        Row(stringResource(R.string.settings_language), lang.name, onLanguage)
        Row(stringResource(R.string.downloads_title), stringResource(R.string.downloads_summary), onDownloads)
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
        }
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        RhwTopBar(stringResource(R.string.licenses), onBack = onBack)
        Text(
            stringResource(R.string.licenses_body),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        )
    }
}
