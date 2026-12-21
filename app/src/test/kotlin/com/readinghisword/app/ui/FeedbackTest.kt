package com.readinghisword.app.ui

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.readinghisword.app.BuildConfig
import com.readinghisword.app.ui.more.Feedback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class FeedbackTest {
    @Test fun opensTheReadersOwnEmailAppWithBuildDetailsOnly() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val i = Feedback.intent(ctx)
        assertEquals(Intent.ACTION_SENDTO, i.action)
        assertEquals("mailto", i.data?.scheme)
        assertTrue(i.data.toString().startsWith("mailto:play@readinghisword.com?"))
        val body = i.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(body.contains("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"))
        assertTrue(body.contains("Android: "))
        assertTrue(body.contains("Device: "))
        assertTrue(body.contains("App language: en"))
        // Nothing that identifies the reader or their data.
        assertFalse(body.contains("device.id") || body.contains("rhw-sync"))
    }
}
