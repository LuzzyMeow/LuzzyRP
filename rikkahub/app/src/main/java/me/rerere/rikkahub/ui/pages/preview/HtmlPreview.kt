package me.rerere.rikkahub.ui.pages.preview

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import org.jsoup.Jsoup
import java.io.File

internal fun sanitizePreviewHtml(html: String): String {
    val document = Jsoup.parse(html)
    document.select("script, iframe, object, embed, link, meta, base, form").remove()
    for (element in document.getAllElements().asList()) {
        for (attribute in element.attributes().asList()) {
            val key = attribute.key.lowercase()
            val value = attribute.value
            if (key.startsWith("on") || key == "style" && value.contains("url(", true) ||
                key in setOf("href", "src", "xlink:href", "poster", "action", "formaction", "background", "cite") &&
                !safePreviewUrl(value)
            ) {
                element.removeAttr(key)
            }
        }
    }
    document.outputSettings().prettyPrint(false)
    return document.html()
}

private fun safePreviewUrl(value: String): Boolean {
    val normalized = value.filterNot { it.code <= 32 }.lowercase()
    return normalized.startsWith("https://") || normalized.startsWith("http://") ||
        normalized.startsWith("mailto:") || normalized.startsWith("tel:") ||
        normalized.startsWith("data:image/png;") || normalized.startsWith("data:image/jpeg;") ||
        normalized.startsWith("data:image/gif;") || normalized.startsWith("data:image/webp;")
}

@Composable
fun HtmlPreview(file: File, modifier: Modifier = Modifier) {
    val html by produceState(initialValue = "", file) {
        value = withIo {
            runCatching {
                file.bufferedReader().use { reader ->
                    val buffer = CharArray(4 * 1024 * 1024)
                    val count = reader.read(buffer)
                    if (count < 0) "" else String(buffer, 0, count)
                }
            }.getOrElse { "读取失败：${it.message}" }
        }
    }
    val sanitized = remember(html) { sanitizePreviewHtml(html) }
    Column(modifier.fillMaxSize()) {
        Text(
            "已禁用脚本、文件与网络访问；相对资源未加载。",
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.weight(1f)) {
            LockedHtmlWebView(sanitized)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LockedHtmlWebView(html: String) {
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = false
                    domStorageEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkLoads = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    setSupportZoom(true)
                    builtInZoomControls = true
                    displayZoomControls = false
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        if (request.url.toString().startsWith("data:")) null
                        else WebResourceResponse("text/plain", "UTF-8", null)
                }
                tag = html
                loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }
        },
        update = { view ->
            if (view.tag != html) {
                view.tag = html
                view.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }
        },
        onRelease = { view ->
            view.stopLoading()
            view.loadUrl("about:blank")
            view.removeAllViews()
            view.destroy()
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
fun SvgPreview(file: File, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val model = remember(file) {
        coil3.request.ImageRequest.Builder(context).data(file).size(4096).build()
    }
    AsyncImage(
        model = model,
        contentDescription = file.name,
        modifier = modifier.fillMaxSize().padding(16.dp),
    )
}
