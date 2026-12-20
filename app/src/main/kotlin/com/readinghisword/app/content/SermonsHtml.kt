package com.readinghisword.app.content

import com.readinghisword.core.ref.Book
import com.readinghisword.core.ref.RefParser
import java.net.URI
import java.net.URLDecoder

/** A link tapped in a sermon or bio page, as the app follows it. */
sealed interface SermonLink {
    /** A Bible passage: the site's `/study/#/<slug>/<c>[/<v>…]` hash, or `/study/?ref=<passage>` ([ref] to parse). */
    data class Scripture(val slug: String?, val chapter: Int, val verse: Int, val ref: String?) : SermonLink

    /** Another sermon page (`/study/sermons/[<lang>/]<id>.html`, e.g. the pager's previous/next). */
    data class Sermon(val id: String, val lang: String?) : SermonLink

    /** A bio (`/study/preachers/[<lang>/]<id>.html`, `/study/commentators/…`); [id] `index` is the list. */
    data class Bio(val kind: String, val id: String, val lang: String?) : SermonLink

    /** Anything else: the reader's browser opens it (CCEL, archive.org, the site's own pages). */
    data class External(val url: String) : SermonLink

    data object None : SermonLink
}

/** Sermon and bio pages as the app shows them: the site's static pages without the site's header, footer and scripts. */
object SermonHtml {
    const val APP_HOST = "appassets.androidplatform.net"
    private val SITE_HOSTS = setOf(APP_HOST, "readinghisword.com", "www.readinghisword.com")
    private val SERMON_PATH = Regex("^/study/sermons/(?:([a-z]{2}(?:-[a-z]{2})?)/)?([a-z][a-z0-9-]*-[0-9]+[a-z]?)\\.html$")
    private val BIO_PATH = Regex("^/study/(preachers|commentators)/(?:([a-z]{2}(?:-[a-z]{2})?)/)?(?:([a-z0-9-]+)\\.html)?$")
    private val MAIN = Regex("<main\\b[^>]*>(.*)</main>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val CRUMBS = Regex("<p class=\"crumbs\">.*?</p>", RegexOption.DOT_MATCHES_ALL)
    private val SCRIPT = Regex("<script\\b.*?</script>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val HTML_LANG = Regex("<html\\b[^>]*\\blang=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
    private val HTML_DIR = Regex("<html\\b[^>]*\\bdir=\"(rtl|ltr)\"", RegexOption.IGNORE_CASE)

    /** The page's `<main>` content without its breadcrumbs (links back into the website) and any script. */
    fun article(page: String): String {
        val main = MAIN.find(page)?.groupValues?.get(1) ?: page
        return SCRIPT.replace(CRUMBS.replace(main, ""), "").trim()
    }

    /** The `lang` of the page's `<html>` element, if any. */
    fun pageLang(page: String): String? = HTML_LANG.find(page)?.groupValues?.get(1)

    fun pageRtl(page: String): Boolean = HTML_DIR.find(page)?.groupValues?.get(1)?.equals("rtl", true) == true

    /** The `<h1>` of a page, without tags (for the top bar). */
    fun title(page: String): String? =
        Regex("<h1\\b[^>]*>(.*?)</h1>", RegexOption.DOT_MATCHES_ALL).find(page)?.groupValues?.get(1)
            ?.replace(Regex("<[^>]+>"), "")?.let(::unescape)?.trim()?.takeIf { it.isNotEmpty() }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#x27;", "'").replace("&#39;", "'").replace("&nbsp;", "\u00a0")

    /** Where the app serves a sermon page so the site's relative links resolve as on the site. */
    fun sermonUrl(id: String, lang: String?, translated: Boolean): String =
        "https://$APP_HOST/study/sermons/" + (if (translated && lang != null) "$lang/" else "") + "$id.html"

    fun bioUrl(kind: String, id: String, lang: String?): String =
        "https://$APP_HOST/study/$kind/" + (if (lang != null) "$lang/" else "") + "$id.html"

    /** What tapping [url] (absolute, as a WebView reports it) does in the app. */
    fun classify(url: String): SermonLink {
        val u = try {
            URI(url.replace(" ", "%20"))
        } catch (_: Exception) {
            return SermonLink.None
        }
        val scheme = u.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return SermonLink.None
        val host = u.host?.lowercase()
        if (host !in SITE_HOSTS) return SermonLink.External(url)
        val path = u.rawPath ?: "/"
        if (path == "/study/" || path == "/study" || path == "/study/index.html") {
            u.rawFragment?.let { f -> scripture(decode(f))?.let { return it } }
            query(u.rawQuery, "ref")?.takeIf { it.isNotBlank() }?.let { return SermonLink.Scripture(null, 0, 0, it) }
        }
        SERMON_PATH.find(path)?.let { m -> return SermonLink.Sermon(m.groupValues[2], m.groupValues[1].ifEmpty { null }) }
        BIO_PATH.find(path)?.let { m -> return SermonLink.Bio(m.groupValues[1], m.groupValues[3].ifEmpty { "index" }, m.groupValues[2].ifEmpty { null }) }
        // The site's own index pages and the like: the browser, at the site (never the app's local origin).
        val q = u.rawQuery?.let { "?$it" } ?: ""
        val f = u.rawFragment?.let { "#$it" } ?: ""
        return SermonLink.External("https://readinghisword.com$path$q$f")
    }

    /** The site's hash route `#/<slug>/<c>[/<v>[-…]]` (ref.js `hash`). */
    fun scripture(fragment: String): SermonLink.Scripture? {
        val parts = fragment.removePrefix("#").removePrefix("/").split('/')
        if (parts.size < 2) return null
        val slug = parts[0].takeIf { Regex("^[1-3]?-?[a-z][a-z-]*$").matches(it) } ?: return null
        val c = parts[1].takeWhile { it.isDigit() }.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val v = parts.getOrNull(2)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
        return SermonLink.Scripture(slug, c, v, null)
    }

    /**
     * The Bible place a scripture link opens: book id, chapter, verse (0 for the chapter). A hash link names the book by
     * slug ([bookIdForSlug]); a `?ref=` passage is read by [parser] (ref.js: any of the site's languages' book names).
     */
    fun resolve(link: SermonLink.Scripture, parser: RefParser, books: List<Book>, bookIdForSlug: (String) -> String?): Triple<String, Int, Int>? {
        if (link.slug != null) return bookIdForSlug(link.slug)?.let { Triple(it, link.chapter, link.verse) }
        val r = parser.parse(link.ref, books).takeIf { it.ok } ?: return null
        return Triple(r.id!!, r.c1!!.toInt(), r.v1!!.toInt())
    }

    private fun decode(s: String) = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        s
    }

    private fun query(raw: String?, key: String): String? = raw?.split('&')?.firstNotNullOfOrNull { p ->
        val k = p.substringBefore('=')
        if (k == key) decode(p.substringAfter('=', "")) else null
    }
}
