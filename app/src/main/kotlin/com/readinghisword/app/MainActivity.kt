package com.readinghisword.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.readinghisword.app.ui.firstrun.FirstRunScreen
import com.readinghisword.app.ui.nav.AppScaffold
import com.readinghisword.app.ui.theme.RhwTheme
import kotlinx.coroutines.launch

// AppCompatActivity (a ComponentActivity) so the reader's language choice applies on Android 7–12 too.
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as RhwApplication
        val settings = app.settings
        setContent {
            RhwTheme {
                Surface(Modifier.fillMaxSize()) {
                    val done by settings.isFirstRunDone.collectAsState(initial = null)
                    val scope = rememberCoroutineScope()
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        when (done) {
                            null -> Unit   // a moment while settings load; no flash of the first-run screen
                            false -> FirstRunScreen(onDone = { scope.launch { settings.setFirstRunDone() } })
                            true -> {
                                // First launch in a language (and each launch until the feed answers): its outlines and Bible.
                                LaunchedEffect(Unit) { app.queueLanguagePacks() }
                                AppScaffold()
                            }
                        }
                    }
                }
            }
        }
    }
}
