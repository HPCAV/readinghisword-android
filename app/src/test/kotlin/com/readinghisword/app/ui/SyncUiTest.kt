package com.readinghisword.app.ui

import android.content.Context
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import com.readinghisword.app.R
import com.readinghisword.app.userdata.sync.SyncManager
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class SyncUiTest : UiTestBase() {
    @Test
    fun syncSectionStartsOff() {
        launch()
        tab(R.string.site_t_more)
        waitFor(button(str(R.string.data_title))).performClick()
        waitForText(str(R.string.sync_h))
        waitFor(button(str(R.string.sync_choose)))
        shot("41_sync_off")
    }

    @Test
    fun aFolderTheAppCanNoLongerOpenIsExplainedAndCanBeStopped() {
        // A folder whose permission is gone: the app open sync fails, and the screen says so in plain words.
        app.getSharedPreferences(SyncManager.PREFS, Context.MODE_PRIVATE).edit()
            .putString("folder", "content://com.example.gone/tree/x").commit()
        launch()
        tab(R.string.site_t_more)
        waitFor(button(str(R.string.data_title))).performClick()
        waitForText(str(R.string.sync_err_access))
        waitForText(str(R.string.sync_never))
        shot("42_sync_problem")
        waitFor(button(str(R.string.sync_stop))).performScrollTo().performClick()
        waitForText(str(R.string.sync_stop_q))
        compose.onNode(button(str(R.string.sync_stop)) and hasAnyAncestor(isDialog())).performClick()
        waitFor(button(str(R.string.sync_choose)))
        assertFalse(SyncManager.isOn(app))
    }

    @Test
    fun severalPacksToOneFile() {
        // Downloads watches the content engine's WorkManager queue; the app starts it lazily.
        runCatching { WorkManager.initialize(app, Configuration.Builder().build()) }
        launch()
        tab(R.string.site_t_more)
        waitFor(button(str(R.string.downloads_title))).performClick()
        waitFor(button(str(R.string.pack_export_many))).performClick()
        waitForText(str(R.string.pack_export_many_p))
        shot("43_pack_export_many")
        node(str(R.string.site_cancel)).performClick()
        waitFor(button(str(R.string.pack_export_many)))
    }
}
