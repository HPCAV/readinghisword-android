package com.readinghisword.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Dates use Latin digits in Arabic, Bengali and Burmese, like the site's dateLocale(). */
class DateLocaleTest {
    @Test fun latinDigitsForArBnMy() {
        for (tag in listOf("ar", "bn", "my", "bn-BD")) {
            val loc = Languages.dateLocale(Locale.forLanguageTag(tag))
            assertEquals(tag, "latn", loc.getUnicodeLocaleType("nu"))
            assertEquals(Locale.forLanguageTag(tag).language, loc.language)
            val s = DateFormat.getDateInstance(DateFormat.MEDIUM, loc).format(Date(1_766_000_000_000L))
            assertTrue("$tag: $s", s.any { it in '0'..'9' } && s.none { Character.isDigit(it) && it !in '0'..'9' })
        }
    }

    @Test fun otherLanguagesUnchanged() {
        for (tag in listOf("en", "hi", "ha", "ln", "zh-TW")) assertNull(tag, Languages.dateLocale(Locale.forLanguageTag(tag)).getUnicodeLocaleType("nu"))
    }
}
