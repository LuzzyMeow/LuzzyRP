package me.rerere.rikkahub.ui.components.richtext

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import me.rerere.rikkahub.R
import org.jsoup.Jsoup
import java.util.Locale

internal data class RichSegment(
    val markdown: String? = null,
    val html: String? = null,
)

internal fun splitRichSegments(text: String): List<RichSegment> {
    if (text.isBlank()) return listOf(RichSegment(markdown = text))

    val lines = text.lines()
    val segments = mutableListOf<RichSegment>()
    val markdown = StringBuilder()
    var inFence = false
    var index = 0

    fun flushMarkdown() {
        val value = markdown.toString().trim('\n')
        if (value.isNotBlank()) {
            segments += RichSegment(markdown = value)
        }
        markdown.clear()
    }

    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trimStart()

        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            inFence = !inFence
            markdown.append(line).append('\n')
            index++
            continue
        }

        val start = if (!inFence) HTML_START.find(line) else null
        if (start == null) {
            markdown.append(line).append('\n')
            index++
            continue
        }

        val tag = start.groupValues[1].lowercase(Locale.ROOT)
        val openTag = Regex("""<\s*$tag(?:\s|>)""", RegexOption.IGNORE_CASE)
        val closeTag = Regex("""</\s*$tag\s*>""", RegexOption.IGNORE_CASE)
        val block = StringBuilder()
        var depth = 0
        var end = index
        var found = false

        while (end < lines.size) {
            val current = lines[end]
            block.append(current).append('\n')
            depth += openTag.findAll(current).count() - closeTag.findAll(current).count()
            if (depth <= 0 && closeTag.containsMatchIn(current)) {
                found = true
                break
            }
            end++
        }

        if (!found) {
            markdown.append(line).append('\n')
            index++
            continue
        }

        flushMarkdown()
        segments += RichSegment(html = block.toString().trim())
        index = end + 1
        while (index < lines.size && lines[index].isBlank()) {
            index++
        }
    }

    flushMarkdown()
    return segments.ifEmpty { listOf(RichSegment(markdown = text)) }
}

fun containsHtmlPanel(text: String): Boolean = splitRichSegments(text).any { it.html != null }

@Composable
fun RichTextContent(
    content: String,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    onClickCitation: (String) -> Unit = {},
    memoryLabels: Map<Int, String> = emptyMap(),
    memoryCitationsEnabled: Boolean = false,
    onClickMemory: (List<Int>) -> Unit = {},
    enableBracketHighlight: Boolean = false,
) {
    val segments = remember(content, memoryLabels, memoryCitationsEnabled) {
        splitRichSegments(content).map { segment ->
            if (memoryCitationsEnabled && segment.markdown != null) {
                segment.copy(
                    markdown = decorateMemoryCitationsForMarkdown(segment.markdown, memoryLabels)
                )
            } else {
                segment
            }
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        segments.forEach { segment ->
            when {
                segment.html != null -> HtmlPanel(
                    html = segment.html,
                    memoryLabels = memoryLabels,
                    memoryCitationsEnabled = memoryCitationsEnabled,
                    onClickMemory = onClickMemory,
                )
                !segment.markdown.isNullOrBlank() -> MarkdownBlock(
                    content = segment.markdown,
                    streaming = streaming,
                    onClickCitation = onClickCitation,
                    onClickMemory = onClickMemory,
                    enableBracketHighlight = enableBracketHighlight,
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlPanel(
    html: String,
    modifier: Modifier = Modifier,
    memoryLabels: Map<Int, String>,
    memoryCitationsEnabled: Boolean,
    onClickMemory: (List<Int>) -> Unit,
) {
    val safeHtml = remember(html, memoryLabels, memoryCitationsEnabled) {
        sanitizeHtml(html).let { sanitized ->
            if (memoryCitationsEnabled) {
                decorateMemoryCitationsInHtml(sanitized, memoryLabels)
            } else {
                sanitized
            }
        }
    }
    var heightPx by remember(safeHtml) { mutableIntStateOf(0) }
    val density = LocalDensity.current.density
    val currentOnClickMemory by rememberUpdatedState(onClickMemory)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val textColorCss = String.format(Locale.US, "#%06X", textColor and 0xFFFFFF)
    val fontSize = LocalTextStyle.current.fontSize.value.takeIf { it > 0f } ?: 16f
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val heightDp = (heightPx / density).coerceAtLeast(1f).dp

    AndroidView(
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.loadsImagesAutomatically = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = false
                setInitialScale(100)
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                addJavascriptInterface(
                    HeightReporter { measured ->
                        mainHandler.post {
                            if (measured > 0 && measured != heightPx) {
                                heightPx = measured
                            }
                        }
                    },
                    HEIGHT_INTERFACE,
                )
                addJavascriptInterface(
                    MemoryCitationReporter { nos ->
                        mainHandler.post {
                            val numbers = nos.split(',')
                                .mapNotNull { it.trim().toIntOrNull() }
                                .distinct()
                            if (numbers.isNotEmpty()) currentOnClickMemory(numbers)
                        }
                    },
                    MEMORY_CITATION_INTERFACE,
                )
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? {
                        if (request.url.toString() == PANEL_FONT_URL) {
                            return WebResourceResponse(
                                "font/ttf",
                                null,
                                view.context.resources.openRawResource(R.font.alibaba_puhuiti_regular),
                            )
                        }
                        return null
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        view.evaluateJavascript(MEASURE_SCRIPT, null)
                    }
                }
                tag = safeHtml.hashCode()
                loadDataWithBaseURL(
                    PANEL_BASE_URL,
                    wrapHtml(safeHtml, textColorCss, fontSize),
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
        update = { webView ->
            if (webView.tag != safeHtml.hashCode()) {
                webView.tag = safeHtml.hashCode()
                webView.loadDataWithBaseURL(
                    PANEL_BASE_URL,
                    wrapHtml(safeHtml, textColorCss, fontSize),
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
        onRelease = { webView ->
            webView.removeJavascriptInterface(HEIGHT_INTERFACE)
            webView.removeJavascriptInterface(MEMORY_CITATION_INTERFACE)
            webView.destroy()
        },
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp),
    )
}

private class HeightReporter(
    private val onHeight: (Int) -> Unit,
) {
    @JavascriptInterface
    fun report(height: Int) {
        onHeight(height)
    }
}

private class MemoryCitationReporter(
    private val onClick: (String) -> Unit,
) {
    @JavascriptInterface
    fun open(nos: String) {
        onClick(nos)
    }
}

private fun sanitizeHtml(html: String): String {
    val document = Jsoup.parseBodyFragment(html)
    document.select("script, iframe, object, embed, link, meta, base, form, input, textarea, select, button")
        .remove()
    document.allElements.forEach { element ->
        element.attributes().asList().toList().forEach { attribute ->
            val key = attribute.key.lowercase(Locale.ROOT)
            val value = attribute.value.trim()
            if (
                key.startsWith("on") ||
                key == "srcdoc" ||
                (key in URL_ATTRIBUTES && value.startsWith("javascript:", ignoreCase = true))
            ) {
                element.removeAttr(attribute.key)
            }
        }
    }
    return document.body().html()
}

private fun wrapHtml(content: String, textColor: String, fontSize: Float): String = """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1.0">
      <style>
        html, body { margin: 0; padding: 0; background: transparent; overflow: visible; height: auto; }
        body {
          color: $textColor;
          font-size: ${fontSize}px;
          line-height: 1.5;
          font-family: "LuzzyPuHuiTi", sans-serif;
          word-break: break-word;
          overflow-wrap: anywhere;
        }
        @font-face {
          font-family: "LuzzyPuHuiTi";
          src: url("$PANEL_FONT_URL") format("truetype");
          font-weight: 400;
          font-style: normal;
        }
        img { max-width: 100%; height: auto; }
        table { max-width: 100%; border-collapse: collapse; }
        *, *::before, *::after { box-sizing: border-box; }
        .luzzy-memory-cite {
          display: inline-flex;
          align-items: center;
          justify-content: center;
          margin-left: 2px;
          padding: 0 5px;
          min-width: 18px;
          height: 18px;
          border-radius: 999px;
          background: color-mix(in srgb, $textColor 14%, transparent);
          color: $textColor;
          font-size: 11px;
          font-family: "LuzzyPuHuiTi", sans-serif;
          font-weight: 600;
          cursor: pointer;
          user-select: none;
        }
      </style>
    </head>
    <body>$content</body>
    </html>
""".trimIndent()

private val HTML_START = Regex(
    """^\s*<(div|section|article|details|table|figure|aside|main|header|footer)(?:\s|>)""",
    RegexOption.IGNORE_CASE,
)

private val URL_ATTRIBUTES = setOf("href", "src", "xlink:href")
private const val HEIGHT_INTERFACE = "LuzzyHtmlHeight"
private const val MEMORY_CITATION_INTERFACE = "LuzzyMemoryCitation"
private const val PANEL_BASE_URL = "https://luzzy.local/panel"
private const val PANEL_FONT_URL = "https://luzzy.local/font/puhuiti.ttf"

private val MEASURE_SCRIPT = """
    (function() {
      function send() {
        var body = document.body;
        var height = Math.ceil(Math.max(
          document.documentElement ? document.documentElement.scrollHeight : 0,
          body ? body.scrollHeight : 0,
          body ? body.offsetHeight : 0,
          body ? body.getBoundingClientRect().height : 0
        ) * (window.devicePixelRatio || 1));
        if (window.$HEIGHT_INTERFACE && height > 0) {
          window.$HEIGHT_INTERFACE.report(height);
        }
      }
      send();
      if (window.ResizeObserver && document.body) {
        new ResizeObserver(send).observe(document.body);
      }
      window.addEventListener('load', send);
      setTimeout(send, 120);
      document.addEventListener('click', function(event) {
        var target = event.target;
        var cite = target && target.closest ? target.closest('.luzzy-memory-cite') : null;
        if (!cite) return;
        event.preventDefault();
        event.stopPropagation();
        if (window.$MEMORY_CITATION_INTERFACE) {
          window.$MEMORY_CITATION_INTERFACE.open(cite.getAttribute('data-memory-nos') || '');
        }
      }, true);
    })();
""".trimIndent()
