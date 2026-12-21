package com.readinghisword.app.ui.nav

import android.net.Uri
import com.readinghisword.app.content.ContentRepository
import com.readinghisword.core.ref.RefData
import com.readinghisword.core.ref.RefParser

/**
 * readinghisword.com links the app opens (Android App Links, verified by the site's /.well-known/assetlinks.json;
 * the manifest claims https://readinghisword.com only: www redirects there). Each maps to an app screen:
 *
 * - `/lessons/<slug>/`, `/<lang>/lessons/<slug>/` → that lesson
 * - `/series/<slug>/`, `/<lang>/series/<slug>/` → that series
 * - `/lessons/`, `/<lang>/lessons/` → the Lessons tab
 * - `/study/#/<book-slug>/<c>/<v>`, `/study/?ref=John+3:16` → the Bible at that place; `/study/` alone → the Bible tab
 * - `/` → Today
 *
 * Anything else, or a lesson the app doesn't have yet, gives null and the app simply opens where it was.
 */
object SiteLinks {
    const val HOST = "readinghisword.com"

    fun route(uri: Uri?, content: ContentRepository, refData: RefData): String? =
        uri?.let { route(it.scheme, it.host, it.path, it.getQueryParameter("ref"), it.fragment, content::lessonIdForPath, content::seriesExists, { s -> content.book(s)?.id }, refData) }

    /** Pure form, for tests: [lessonIdForPath] takes "/lessons/<slug>/"; [bookIdForSlug] takes a site book slug. */
    fun route(
        scheme: String?, host: String?, rawPath: String?, ref: String?, fragment: String?,
        lessonIdForPath: (String) -> String?, seriesExists: (String) -> Boolean, bookIdForSlug: (String) -> String?,
        refData: RefData,
    ): String? {
        if (scheme != "https" && scheme != "http") return null
        if (host != HOST && host != "www.$HOST") return null
        val parts = (rawPath ?: "/").split('/').filter { it.isNotEmpty() }
        // Drop a language prefix (/hi/lessons/…): the app shows its own interface language.
        val p = if (parts.size >= 2 && parts[1] in setOf("lessons", "series") && parts[0].length in 2..5) parts.drop(1) else parts
        return when {
            p.isEmpty() -> "today"
            p[0] == "lessons" && p.size == 1 -> "lessons"
            p[0] == "lessons" -> lessonIdForPath("/lessons/${p[1]}/")?.let { "lesson/$it" }
            p[0] == "series" && p.size >= 2 -> p[1].takeIf(seriesExists)?.let { "series/$it" }
            p[0] == "study" && p.size == 1 -> studyRoute(ref, fragment, bookIdForSlug, refData)
            else -> null
        }
    }

    private fun studyRoute(ref: String?, fragment: String?, bookIdForSlug: (String) -> String?, refData: RefData): String {
        // The site's own hash routes: #/john/3/16, #/john/3
        val f = fragment.orEmpty().trimStart('/').split('/').filter { it.isNotEmpty() }
        if (f.size >= 2) {
            val book = bookIdForSlug(f[0])
            val c = f[1].toIntOrNull()
            if (book != null && c != null && c > 0) return "read/$book/$c?v=${f.getOrNull(2)?.toIntOrNull() ?: 0}"
        }
        if (!ref.isNullOrBlank()) {
            val r = RefParser(refData).apply { setLang("en") }.parse(ref, refData.booksFor("en"))
            if (r.ok && r.id != null && r.c1 != null) return "read/${r.id}/${r.c1}?v=${r.v1 ?: 0}"
        }
        return "bible"
    }
}
