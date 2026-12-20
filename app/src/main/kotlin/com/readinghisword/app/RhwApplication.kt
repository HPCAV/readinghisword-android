package com.readinghisword.app

import android.app.Application
import com.readinghisword.app.settings.SettingsRepository

class RhwApplication : Application() {
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
}
