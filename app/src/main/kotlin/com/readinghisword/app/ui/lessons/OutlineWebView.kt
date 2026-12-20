package com.readinghisword.app.ui.lessons

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.readinghisword.app.R
import com.readinghisword.app.content.ContentRepository
import com.readinghisword.app.ui.theme.isAppInDarkTheme
import java.io.ByteArrayInputStream

private const val HOST = "appassets.androidplatform.net"
private const val BASE = "https://$HOST/lesson/"
private const val SITE_HOST = "readinghisword.com"

/**
 * Shows an outline as the site does (its own numbering: the HTML carries list-style-type and values).
 * Everything comes from the device: requests to any other host are answered locally with nothing, so
 * the WebView never touches the network. JavaScript is off. Verse links open the Bible screen.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OutlineWebView(
    content: ContentRepository,
    articleHtml: String,
    lang: String,
    rtl: Boolean,
    textZoom: Int,
    onVerseLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isAppInDarkTheme()
    val page = remember(articleHtml, dark, lang, rtl) { pageHtml(articleHtml, dark, lang, rtl) }
    val verseLink by rememberUpdatedState(onVerseLink)
    // The page is served from the app's own origin rather than loaded as data: on real devices, current
    // WebViews ask shouldInterceptRequest for the base URL of loadDataWithBaseURL too, and answering that
    // with our offline 404 showed "Webpage not available" instead of the outline.
    val current = remember { arrayOf("") }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val loader = WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/lesson/") { _ ->
                    WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(current[0].toByteArray(Charsets.UTF_8)))
                }
                .addPathHandler("/study/figures/") { path ->
                    content.figureFile("figures/$path")?.let { WebResourceResponse(mimeFor(path), null, ByteArrayInputStream(it)) }
                }
                // The app's own brand fonts (res/font), so the outline matches the rest of the app.
                .addPathHandler("/fonts/") { path ->
                    WEB_FONTS[path]?.let { id -> WebResourceResponse("font/ttf", null, ctx.resources.openRawResource(id)) }
                }
                .build()
            WebView(ctx).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.textZoom = textZoom
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        val url = request.url
                        if (url.host == HOST) loader.shouldInterceptRequest(url)?.let { return it }
                        // No network: anything not on the device (e.g. a remote picture) is simply not shown.
                        return WebResourceResponse("text/plain", "utf-8", 404, "Offline", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                    }

                    // Without this, Android ends the whole app when the page's renderer dies (low memory,
                    // or a WebView update). Drop this WebView instead; the lesson shows again when reopened.
                    @RequiresApi(Build.VERSION_CODES.O)
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        (view.parent as? ViewGroup)?.removeView(view)
                        view.destroy()
                        return true
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url
                        // Verse links: the feed's outlines link to https://readinghisword.com/study/?ref=…
                        val site = url.host == HOST || url.host == SITE_HOST || url.host == "www.$SITE_HOST"
                        val ref = if (site && url.path?.startsWith("/study") == true) url.getQueryParameter("ref") else null
                        if (ref != null) {
                            verseLink(ref)
                            return true
                        }
                        if (url.scheme == "https" || url.scheme == "http") {
                            // A link the reader chose to follow (e.g. an image's license): their browser opens it.
                            val target = if (url.host == HOST) Uri.parse("https://readinghisword.com" + url.path) else url
                            runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, target)) }
                        }
                        return true
                    }
                }
            }
        },
        update = { wv ->
            wv.settings.textZoom = textZoom
            if (wv.tag != page) {
                wv.tag = page
                current[0] = page
                wv.loadUrl(BASE + "page-" + Integer.toHexString(page.hashCode()) + ".html")
            }
        },
    )
}

/** Fonts the outline page may load, by file name (see [FONT_FACES]). */
private val WEB_FONTS = mapOf(
    "source_serif_4_regular.ttf" to R.font.source_serif_4_regular,
    "source_serif_4_italic.ttf" to R.font.source_serif_4_italic,
    "source_serif_4_semibold.ttf" to R.font.source_serif_4_semibold,
    "source_serif_4_bold.ttf" to R.font.source_serif_4_bold,
    "cormorant_garamond_semibold.ttf" to R.font.cormorant_garamond_semibold,
    "inter_regular.ttf" to R.font.inter_regular,
)

// Greek and Hebrew are left out of the unicode-range on purpose: Greek words (often polytonic) and Hebrew (with
// points and cantillation) then come whole from the system's Noto fonts instead of mixing two typefaces.
private const val LATIN_CYRILLIC = "U+0000-036F,U+0400-052F,U+1E00-1EFF,U+2000-206F,U+20A0-20CF,U+2100-215F,U+2190-21FF,U+2212,U+2215,U+FB00-FB06"

private class Face(val family: String, val file: String, val weight: Int, val style: String = "normal")

private val FONT_FACES = listOf(
    Face("Source Serif 4", "source_serif_4_regular.ttf", 400),
    Face("Source Serif 4", "source_serif_4_italic.ttf", 400, "italic"),
    Face("Source Serif 4", "source_serif_4_semibold.ttf", 600),
    Face("Source Serif 4", "source_serif_4_bold.ttf", 700),
    Face("Cormorant Garamond", "cormorant_garamond_semibold.ttf", 600),
    Face("Inter", "inter_regular.ttf", 400),
).joinToString("\n") { f ->
    "@font-face{font-family:'${f.family}';src:url(/fonts/${f.file}) format('truetype');" +
        "font-weight:${f.weight};font-style:${f.style};unicode-range:$LATIN_CYRILLIC}"
}

private fun mimeFor(path: String) = when (path.substringAfterLast('.').lowercase()) {
    "svg" -> "image/svg+xml"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    else -> "application/octet-stream"
}

/** The site's outline styles (reference/site-style.css, .outline), with a dark variant. */
private fun pageHtml(article: String, dark: Boolean, lang: String, rtl: Boolean): String {
    val bg = if (dark) "#0e1622" else "#f6f1e7"
    val fg = if (dark) "#f6f1e7" else "#1b1b1b"
    val navy = if (dark) "#a9c2e2" else "#1f3a5f"
    val gold = "#d4a94e"
    val muted = if (dark) "#c9c3b6" else "#5f5a4f"
    val line = if (dark) "#2c3a4f" else "#ddd3bf"
    val em = if (dark) "#e7dcc6" else "#3e362d"
    val link = if (dark) "#e8c77a" else "#1f3a5f"
    return """<!DOCTYPE html><html lang="$lang" dir="${if (rtl) "rtl" else "ltr"}"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="${if (dark) "dark" else "light"}">
<style>
$FONT_FACES
html,body{margin:0;background:$bg;color:$fg}
body{padding:8px 18px 48px}
.outline{max-width:44em;margin:0 auto;overflow-wrap:break-word;font-family:'Source Serif 4',Georgia,'Noto Serif',serif;font-size:18px;line-height:1.6}
.outline>p:first-child strong,.outline>h2:first-child{font-family:'Cormorant Garamond',Georgia,serif;font-size:28px;color:$navy;font-weight:600}
.outline p{margin:0 0 10px}
.outline .center{text-align:center}
.outline h2,.outline h3,.outline h4{color:$navy;margin:18px 0 8px}
.outline hr{border:none;border-top:1px solid $line;margin:22px 0}
.outline ol{padding-inline-start:1.6em;margin:4px 0}
.outline>ol{padding-inline-start:1.5em}
.outline>ol>li{margin-top:16px}
.outline li{margin:5px 0;padding-inline-start:.2em}
.outline li::marker{color:$gold;font-weight:600}
.outline li.nomark{list-style:none}
.outline em{color:$em}
.outline a{color:$link}
.outline table{border-collapse:collapse;margin:12px 0}
.outline td{border:1px solid $line;padding:6px 10px;vertical-align:top}
.outline figure{margin:12px 0 16px}
.outline figure img,.outline figure svg{display:block;max-width:100%;height:auto;border:1px solid $line;border-radius:6px;background:#fff}
.outline figcaption{font:13px/1.4 'Inter',system-ui,sans-serif;color:$muted;margin-top:5px}
.outline li>figure{margin-inline-start:0}
</style></head><body>$article</body></html>"""
}
