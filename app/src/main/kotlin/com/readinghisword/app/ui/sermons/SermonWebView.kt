package com.readinghisword.app.ui.sermons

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
import com.readinghisword.app.content.SermonHtml
import com.readinghisword.app.content.SermonLink
import com.readinghisword.app.content.SermonRepository
import com.readinghisword.app.ui.theme.isAppInDarkTheme
import java.io.ByteArrayInputStream

/**
 * A sermon or bio page, offline, in the safe pattern of the lesson outline (ui/lessons/OutlineWebView.kt): JavaScript
 * off, no file or content access, the page served from the app's own origin by WebViewAssetLoader (not
 * loadDataWithBaseURL, which failed on real devices), portraits from the bios pack, and every other request answered
 * locally with nothing, so the WebView never touches the network. The page sits at its site path ([pageUrl], e.g.
 * /study/sermons/spurgeon-2680.html) so the site's relative links resolve as on the site; taps go to [onLink].
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SermonWebView(
    repo: SermonRepository,
    articleHtml: String,
    pageUrl: String,
    lang: String,
    rtl: Boolean,
    textZoom: Int,
    onLink: (SermonLink) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isAppInDarkTheme()
    val page = remember(articleHtml, dark, lang, rtl) { pageHtml(articleHtml, dark, lang, rtl) }
    val link by rememberUpdatedState(onLink)
    // The page to serve at [pageUrl]'s path, read by the loader when the WebView asks for it.
    val current = remember { arrayOf("", "") }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val loader = WebViewAssetLoader.Builder()
                .setDomain(SermonHtml.APP_HOST)
                .addPathHandler("/study/") { path ->
                    if ("/study/$path" == current[1]) {
                        WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(current[0].toByteArray(Charsets.UTF_8)))
                    } else {
                        // Portraits and title pages of the bios (preachers/<id>-portrait.jpg, commentators/…).
                        val mime = imageMime(path)
                        val bytes = if (mime != null && (path.startsWith("preachers/") || path.startsWith("commentators/"))) repo.bytes(SermonRepository.BIOS, path) else null
                        bytes?.let { WebResourceResponse(mime, null, ByteArrayInputStream(it)) }
                    }
                }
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
                        if (url.host == SermonHtml.APP_HOST) loader.shouldInterceptRequest(url)?.let { return it }
                        return WebResourceResponse("text/plain", "utf-8", 404, "Offline", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                    }

                    // A renderer that dies (low memory, WebView update) must not end the app: drop this view.
                    @RequiresApi(Build.VERSION_CODES.O)
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        (view.parent as? ViewGroup)?.removeView(view)
                        view.destroy()
                        return true
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        when (val l = SermonHtml.classify(request.url.toString())) {
                            is SermonLink.External -> runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.url))) }
                            SermonLink.None -> Unit
                            else -> link(l)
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
                current[1] = Uri.parse(pageUrl).path.orEmpty()
                // A new query each time, so a changed page (theme, language) is never served from the WebView's cache.
                wv.loadUrl(pageUrl + "?v=" + Integer.toHexString(page.hashCode()))
            }
        },
    )
}

private fun imageMime(path: String) = when (path.substringAfterLast('.').lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "svg" -> "image/svg+xml"
    else -> null
}

private val WEB_FONTS = mapOf(
    "source_serif_4_regular.ttf" to R.font.source_serif_4_regular,
    "source_serif_4_italic.ttf" to R.font.source_serif_4_italic,
    "source_serif_4_semibold.ttf" to R.font.source_serif_4_semibold,
    "source_serif_4_bold.ttf" to R.font.source_serif_4_bold,
    "cormorant_garamond_semibold.ttf" to R.font.cormorant_garamond_semibold,
    "inter_regular.ttf" to R.font.inter_regular,
)

// Latin and Cyrillic only: other scripts (Greek, Hebrew, Devanagari, Tamil, Hangul…) come whole from the system fonts.
private const val LATIN_CYRILLIC = "U+0000-036F,U+0400-052F,U+1E00-1EFF,U+2000-206F,U+20A0-20CF,U+2100-215F,U+2190-21FF,U+2212,U+2215,U+FB00-FB06"

private val FONT_FACES = listOf(
    Triple("Source Serif 4", "source_serif_4_regular.ttf", "400;normal"),
    Triple("Source Serif 4", "source_serif_4_italic.ttf", "400;italic"),
    Triple("Source Serif 4", "source_serif_4_semibold.ttf", "600;normal"),
    Triple("Source Serif 4", "source_serif_4_bold.ttf", "700;normal"),
    Triple("Cormorant Garamond", "cormorant_garamond_semibold.ttf", "600;normal"),
    Triple("Inter", "inter_regular.ttf", "400;normal"),
).joinToString("\n") { (family, file, ws) ->
    val (w, s) = ws.split(';')
    "@font-face{font-family:'$family';src:url(/fonts/$file) format('truetype');font-weight:$w;font-style:$s;unicode-range:$LATIN_CYRILLIC}"
}

/** The site's sermon and bio styles (study/sermons/sermons.css on .bio-page), with a dark variant. */
private fun pageHtml(article: String, dark: Boolean, lang: String, rtl: Boolean): String {
    val bg = if (dark) "#0e1622" else "#f6f1e7"
    val bg2 = if (dark) "#16212f" else "#efe8da"
    val fg = if (dark) "#f6f1e7" else "#1b1b1b"
    val navy = if (dark) "#a9c2e2" else "#1f3a5f"
    val gold = "#d4a94e"
    val muted = if (dark) "#c9c3b6" else "#5f5a4f"
    val line = if (dark) "#2c3a4f" else "#ddd3bf"
    val link = if (dark) "#e8c77a" else "#1f3a5f"
    val ui = "'Inter',system-ui,sans-serif"
    return """<!DOCTYPE html><html lang="$lang" dir="${if (rtl) "rtl" else "ltr"}"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="${if (dark) "dark" else "light"}">
<style>
$FONT_FACES
html,body{margin:0;background:$bg;color:$fg}
body{padding:8px 18px 48px}
main{max-width:44em;margin:0 auto;overflow-wrap:break-word;font-family:'Source Serif 4',Georgia,'Noto Serif',serif;font-size:18px;line-height:1.65}
h1{font-family:'Cormorant Garamond',Georgia,serif;font-size:30px;line-height:1.2;color:$navy;font-weight:600;margin:12px 0 8px}
h2,h3{color:$navy;margin:20px 0 8px;line-height:1.3}
a{color:$link}
p{margin:0 0 1em}
.dates{font:15px/1.4 $ui;color:$muted;margin-top:-4px}
.sermon-meta{font:14px/1.5 $ui;color:$muted;margin:0 0 14px}
.sermon-meta b{color:$navy;font-weight:600}
.delivered{font-style:italic}
.sermon-text{margin:18px 0 22px;padding:12px 18px;border-inline-start:3px solid $gold;background:$bg2;font-size:19px}
.sermon-text p{margin:0}
.study-links{font:15px/1.6 $ui;margin:6px 0 0}
.sermon-body p{line-height:1.7;hyphens:auto}
.sermon-body h2{text-align:center}
.sermon-body blockquote,.sermon-body .verse{margin:0 0 1em 1.5em}
.sermon-body .verse{font-style:italic}
.sermon-source{font:13px/1.5 $ui;color:$muted;border-top:1px solid $line;margin-top:28px;padding-top:12px}
.pager{display:flex;justify-content:space-between;gap:12px;font:14px $ui;margin-top:16px}
figure{margin:12px 0 18px}
figure img{display:block;max-width:100%;height:auto;border-radius:6px}
figcaption{font:13px/1.4 $ui;color:$muted;margin-top:5px}
blockquote{margin:12px 0;padding-inline-start:14px;border-inline-start:3px solid $line}
</style></head><body><main>$article</main></body></html>"""
}
