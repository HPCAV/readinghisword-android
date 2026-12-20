package com.readinghisword.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.readinghisword.app.R
import com.readinghisword.app.settings.ReadingSize
import kotlinx.coroutines.launch

/** The reader's text size for verses and outlines, in percent (Display settings). */
@Composable
fun readingSizePercent(): Int {
    val p by rhwApp().settings.readingSizePercent.collectAsState(initial = ReadingSize.DEFAULT)
    return p
}

/** "Aa" in a reading screen's top bar: a small menu with A− / size / A+. */
@Composable
fun ReadingSizeButton() {
    val settings = rhwApp().settings
    val scope = rememberCoroutineScope()
    val percent = readingSizePercent()
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.text_size)
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = label }) {
            Text("Aa", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ReadingSizeControl(
                percent = percent,
                onStep = { d -> scope.launch { settings.stepReadingSize(d) } },
                onReset = { scope.launch { settings.setReadingSizePercent(ReadingSize.DEFAULT) } },
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

/** A− [100%] A+; tapping the percentage goes back to the normal size. */
@Composable
fun ReadingSizeControl(percent: Int, onStep: (Int) -> Unit, onReset: () -> Unit, modifier: Modifier = Modifier) {
    val smaller = stringResource(R.string.text_smaller)
    val larger = stringResource(R.string.text_larger)
    val value = stringResource(R.string.text_size_value, percent)
    val resetLabel = stringResource(R.string.text_size_reset) + ", " + value
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = { onStep(-1) },
            enabled = percent > ReadingSize.MIN,
            modifier = Modifier.semantics { contentDescription = smaller },
        ) { Text("A−", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        TextButton(
            onClick = onReset,
            modifier = Modifier.widthIn(min = 72.dp).semantics { contentDescription = resetLabel },
        ) {
            Text(value, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
        TextButton(
            onClick = { onStep(1) },
            enabled = percent < ReadingSize.MAX,
            modifier = Modifier.semantics { contentDescription = larger },
        ) { Text("A+", fontSize = 21.sp, fontWeight = FontWeight.SemiBold) }
    }
}
