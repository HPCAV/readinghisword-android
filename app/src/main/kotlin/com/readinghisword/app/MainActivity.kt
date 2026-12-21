package com.readinghisword.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.readinghisword.app.settings.ThemeMode
import com.readinghisword.app.ui.firstrun.FirstRunScreen
import com.readinghisword.app.ui.nav.AppScaffold
import com.readinghisword.app.ui.theme.RhwTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

// AppCompatActivity (a ComponentActivity) so the reader's language choice applies on Android 7–12 too.
class MainActivity : AppCompatActivity() {
    /** A readinghisword.com link to open (App Links); cleared once the app has gone there. */
    private val link = MutableStateFlow<Uri?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) link.value = intent.data
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (savedInstanceState == null && intent?.action == Intent.ACTION_VIEW) link.value = intent.data
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as RhwApplication
        val settings = app.settings
        setContent {
            val mode by settings.themeMode.collectAsState(initial = ThemeMode.System)
            val dark = when (mode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            // Status and navigation bar icons follow the app's theme, which may differ from the system's.
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
            }
            RhwTheme(dark = dark) {
                Surface(Modifier.fillMaxSize()) {
                    val done by settings.isFirstRunDone.collectAsState(initial = null)
                    val scope = rememberCoroutineScope()
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        when (done) {
                            null -> Unit   // a moment while settings load; no flash of the first-run screen
                            false -> FirstRunScreen(onDone = { scope.launch { settings.setFirstRunDone() } })
                            true -> {
                                // First launch in a language (and each launch until the feed answers): its outlines and Bible.
                                // Once a day: newer catalogs (Bible list, lessons, sermon lists, …) from the feed.
                                LaunchedEffect(Unit) { app.queueLanguagePacks(); app.queueAutoPacks(); app.refreshCatalogs(); app.checkBetaUpdate() }
                                val pending by link.collectAsState()
                                AppScaffold(link = pending, onLinkHandled = { link.value = null })
                            }
                        }
                    }
                }
            }
        }
    }
}

// androidx.activity's default scrims behind 3-button navigation.
private val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
