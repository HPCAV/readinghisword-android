package com.readinghisword.app.ui

import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = PHONE)
class YourDataTest : UiTestBase() {
    @Test
    fun recentlyDeletedRestores() {
        runBlocking {
            app.userData.setMark("v:ruth/1/16", mapOf("t" to "verse", "label" to "Ruth 1:16"), note = "Your people shall be my people")
            app.userData.setMark("v:john/3/16", mapOf("t" to "verse", "label" to "John 3:16"), bookmarked = true)
            app.userData.deleteMark("v:ruth/1/16")
        }
        launch()
        tab(R.string.site_t_notes)
        waitForText("John 3:16")
        waitFor(button(str(R.string.data_open))).performClick()
        waitForText(str(R.string.data_export_h))
        waitForText(str(R.string.data_deleted_h))
        waitForText("Ruth 1:16")
        shot("40_your_data")
        waitFor(button(str(R.string.data_restore))).performScrollTo().performClick()   // below the sync section
        waitForText(str(R.string.data_deleted_empty))
        assertEquals("Your people shall be my people", app.userData.state.value.marks["v:ruth/1/16"]?.note)
        assertTrue(app.userData.state.value.deleted.isEmpty())
        back()
        waitForText("Your people shall be my people")
    }

    @Test
    fun reachableFromMore() {
        launch()
        tab(R.string.site_t_more)
        waitFor(button(str(R.string.data_title))).performClick()
        waitForText(str(R.string.data_import_h))
        waitForText(str(R.string.data_deleted_empty))
    }
}
