package com.readinghisword.app.ui

import com.readinghisword.app.content.BibleInfo
import com.readinghisword.app.ui.bible.chosenVersions
import org.junit.Assert.assertEquals
import org.junit.Test

class ChosenVersionsTest {
    private fun b(dir: String) = BibleInfo(dir.uppercase(), dir, "en", dir, dir.uppercase(), "", "public-domain", null, emptyList())
    private val onDevice = listOf(b("kjv"), b("bsb"), b("rv1909"))

    @Test fun readersChoiceLessWhatIsGone() {
        assertEquals(listOf("bsb", "rv1909"), chosenVersions(listOf("bsb", "web", "rv1909"), onDevice, null))
    }

    @Test fun languageDefaultThenKjv() {
        assertEquals(listOf("rv1909"), chosenVersions(emptyList(), onDevice, "rv1909"))
        assertEquals(listOf("kjv"), chosenVersions(emptyList(), onDevice, "lsg"))      // French default not downloaded yet
        assertEquals(listOf("kjv"), chosenVersions(listOf("web"), onDevice, null))
    }
}
