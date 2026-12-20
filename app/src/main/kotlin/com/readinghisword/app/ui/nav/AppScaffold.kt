package com.readinghisword.app.ui.nav

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.readinghisword.app.R
import com.readinghisword.app.ui.Languages
import com.readinghisword.core.ref.RefData
import com.readinghisword.core.ref.RefParser

/**
 * Top level: bottom bar on phones, navigation rail on tablets (NavigationSuiteScaffold picks by window size).
 * Each destination is a placeholder in Phase 1; the Bible tab already has the passage box (core/ref).
 */
@Composable
fun AppScaffold() {
    var current by rememberSaveable { mutableStateOf(Destination.Today) }
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            Destination.entries.forEach { d ->
                item(
                    selected = d == current,
                    onClick = { current = d },
                    icon = { Icon(d.icon, contentDescription = null) },
                    label = { Text(stringResource(d.label)) },
                )
            }
        },
    ) {
        when (current) {
            Destination.Today -> TodayPlaceholder()
            Destination.Bible -> PassageBoxScreen()
            else -> Placeholder(stringResource(current.label))
        }
    }
}

@Composable
private fun TodayPlaceholder() {
    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.site_brand), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.site_psalm), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.site_psalm_cite), style = MaterialTheme.typography.labelMedium)
        Text(stringResource(R.string.placeholder_coming), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Placeholder(title: String) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.placeholder_coming), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The study page's passage box: type a passage in any of the 25 languages and see what it opens. */
@Composable
private fun PassageBoxScreen() {
    val context = LocalContext.current
    val lang = remember { Languages.current(context) }
    val data = remember { RefData.fromResource() }
    val parser = remember { RefParser(data).apply { setLang(lang.code); setPsalm(data.psalmFor(lang.code)) } }
    val books = remember { data.booksFor(lang.code) }
    var text by rememberSaveable { mutableStateOf("") }
    val result = remember(text) { if (text.isBlank()) null else parser.parse(text, books) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.site_passage), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            label = { Text(stringResource(R.string.site_passage)) },
            placeholder = { Text(stringResource(R.string.site_ref_ph)) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (result != null) {
            Text(
                if (result.ok) result.label.orEmpty() else listOfNotNull(result.msg, result.options?.joinToString(", "), result.suggest).joinToString(" "),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
