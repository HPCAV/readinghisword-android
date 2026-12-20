package com.readinghisword.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BetaUpdatesTest {
    private val latest = """{"format":1,"versionName":"0.4.0","versionCode":4,"minSdk":24,
        "url":"https://readinghisword.com/app/beta/readinghisword-0.4.0.apk","size":1,"sha256":"x"}"""

    @Test fun readsLatestJson() {
        assertEquals(BetaUpdate("0.4.0", 4, "https://readinghisword.com/app/beta/readinghisword-0.4.0.apk"), BetaUpdates.parse(latest, sdk = 30))
    }

    @Test fun skipsBuildsThisDeviceCannotRun() {
        assertNull(BetaUpdates.parse(latest.replace("\"minSdk\":24", "\"minSdk\":40"), sdk = 30))
    }

    @Test fun fallsBackToTheDownloadPageForANonHttpsUrl() {
        assertEquals(BetaUpdates.DOWNLOAD_PAGE, BetaUpdates.parse(latest.replace("https://readinghisword", "http://readinghisword"), sdk = 30)?.url)
    }

    @Test fun sendsReadersToTheSiteForOtherHosts() {
        assertEquals(BetaUpdates.DOWNLOAD_PAGE, BetaUpdates.parse(latest.replace("https://readinghisword.com/app/beta", "https://github.com/x/releases/download/v0.4.0"), sdk = 30)?.url)
    }

    @Test fun ignoresBrokenFiles() {
        assertNull(BetaUpdates.parse("<html>not found</html>", sdk = 30))
        assertNull(BetaUpdates.parse("{\"versionName\":\"1\"}", sdk = 30))
    }
}
