package com.readinghisword.app

import android.app.Application
import com.readinghisword.app.content.ContentRepository
import com.readinghisword.app.settings.SettingsRepository
import com.readinghisword.app.userdata.UserDataStore
import com.readinghisword.core.ref.RefData

class RhwApplication : Application() {
    val settings: SettingsRepository by lazy { SettingsRepository(this) }
    val content: ContentRepository by lazy { ContentRepository(this) }
    val userData: UserDataStore by lazy { UserDataStore(this) }
    val refData: RefData by lazy { RefData.fromResource() }
}
