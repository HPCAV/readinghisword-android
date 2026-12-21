package com.readinghisword.app.ui

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.readinghisword.app.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/** One of the site's interface languages (29 in Dec 2026) (generated from i18n.js into res/raw/site_langs.json). */
data class SiteLang(val code: String, val name: String, val tag: String, val rtl: Boolean)

object Languages {
    @Volatile private var cache: List<SiteLang>? = null

    fun all(context: Context): List<SiteLang> = cache ?: context.resources.openRawResource(R.raw.site_langs)
        .use { it.readBytes().decodeToString() }
        .let { text ->
            Json.parseToJsonElement(text).jsonArray.map {
                val o = it.jsonObject
                SiteLang(
                    code = o.getValue("code").jsonPrimitive.content,
                    name = o.getValue("name").jsonPrimitive.content,
                    tag = o.getValue("tag").jsonPrimitive.content,
                    rtl = o.getValue("rtl").jsonPrimitive.boolean,
                )
            }
        }.also { cache = it }

    /** The site language for a locale: exact tag first, then the language alone, else English. */
    fun forLocale(context: Context, locale: Locale): SiteLang {
        val langs = all(context)
        val tag = locale.toLanguageTag().lowercase(Locale.ROOT)
        langs.firstOrNull { it.tag.lowercase(Locale.ROOT) == tag }?.let { return it }
        val lang = locale.language.let { if (it == "fil") "tl" else it }
        if (lang == "zh") {
            val trad = locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")
            return langs.first { it.code == if (trad) "zh-TW" else "zh" }
        }
        if (lang == "pt") {
            val portugal = locale.country in setOf("PT", "AO", "MZ", "CV", "GW", "ST", "TL")
            return langs.first { it.code == if (portugal) "pt-PT" else "pt" }
        }
        return langs.firstOrNull { it.code == lang } ?: langs.first { it.code == "en" }
    }

    /** The interface language now in effect (the reader's choice, else the device's). */
    fun current(context: Context): SiteLang {
        val chosen = AppCompatDelegate.getApplicationLocales()
        val locale = if (!chosen.isEmpty) chosen[0]!! else context.resources.configuration.locales[0]
        return forLocale(context, locale)
    }

    /**
     * The locale for formatting dates: the given one, with Latin digits in Arabic, Bengali and Burmese, as the site's
     * dateLocale() does (study/app.js: ar|bn|my → -u-nu-latn). java.time formatters already print ASCII digits;
     * java.text.DateFormat follows the locale's numbering system, so it needs this.
     */
    fun dateLocale(locale: Locale = Locale.getDefault()): Locale =
        if (locale.language in LATIN_DIGIT_DATES) Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("nu", "latn").build() else locale

    private val LATIN_DIGIT_DATES = setOf("ar", "bn", "my")

    fun choose(lang: SiteLang) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang.tag))
    }
}
