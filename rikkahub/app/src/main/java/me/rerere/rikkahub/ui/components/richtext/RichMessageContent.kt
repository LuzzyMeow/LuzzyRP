package me.rerere.rikkahub.ui.components.richtext

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.OverScroller
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.uiscript.ASSET_URL_PREFIX
import org.jsoup.Jsoup
import java.util.Locale

/** 面板里 <button risu-btn> / data-luzzy-action 触发的动作，交给聊天页处理 */
data class UiHtmlAction(
    val type: String,
    val value: String,
)

val LocalUiHtmlAction = androidx.compose.runtime.staticCompositionLocalOf<(UiHtmlAction) -> Unit> { {} }

/** 面板内 uiasset:// 请求解析，返回 null 表示交给 WebView 自己处理 */
val LocalUiAssetResolver =
    androidx.compose.runtime.staticCompositionLocalOf<(String) -> WebResourceResponse?> { { null } }

/** UI 脚本的 editdisplay 处理（正则 + Lua），输入消息 ID 与正文，返回要显示的正文；null 表示没有脚本 */
val LocalUiScriptTransform =
    androidx.compose.runtime.staticCompositionLocalOf<(suspend (String, String) -> String)?> { null }

/** Lua 调 reloadDisplay 后递增，用来让消息重新跑一遍显示变换 */
val LocalUiScriptRevision = androidx.compose.runtime.compositionLocalOf<Int> { 0 }
val LocalUiScriptVariables =
    androidx.compose.runtime.compositionLocalOf<Map<String, String>> { emptyMap() }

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

        val block = StringBuilder()
        var cursor = index
        var found = false

        while (true) {
            val scanned = scanHtmlBlock(lines, cursor)
            if (scanned == null) {
                // 未闭合的 HTML 容器不能回落给 Markdown：Markdown 会把它当原始 HTML 吞掉，
                // 整段变成空白。生成结束后不再有后续内容补齐，同样按面板渲染。
                if (cursor < lines.size) {
                    block.append(lines.drop(cursor).joinToString("\n"))
                    found = true
                    cursor = lines.size
                }
                break
            }
            block.append(scanned.first).append('\n')
            found = true
            cursor = scanned.second + 1
            var next = cursor
            while (next < lines.size && lines[next].isBlank()) next++
            if (next >= lines.size || HTML_START.find(lines[next]) == null) {
                cursor = next
                break
            }
            cursor = next
        }

        if (!found) {
            markdown.append(line).append('\n')
            index++
            continue
        }

        flushMarkdown()
        segments += RichSegment(html = block.toString().trim())
        index = cursor;
    }

    flushMarkdown()
    return segments.ifEmpty { listOf(RichSegment(markdown = text)) }
}

private fun scanHtmlBlock(lines: List<String>, from: Int): Pair<String, Int>? {
    val start = HTML_START.find(lines[from]) ?: return null
    val tag = start.groupValues[1].lowercase(Locale.ROOT)
    val openTag = Regex("""<\s*$tag(?:\s|>)""", RegexOption.IGNORE_CASE)
    val closeTag = Regex("""</\s*$tag\s*>""", RegexOption.IGNORE_CASE)
    val block = StringBuilder()
    var depth = 0
    var end = from
    while (end < lines.size) {
        val current = lines[end]
        block.append(current).append('\n')
        depth += openTag.findAll(current).count() - closeTag.findAll(current).count()
        if (depth <= 0 && closeTag.containsMatchIn(current)) {
            return block.toString() to end
        }
        end++
    }
    return null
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
    interactive: Boolean = false,
    enableBracketHighlight: Boolean = false,
) {
    val segments = remember(content, memoryLabels, memoryCitationsEnabled, streaming) {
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
                    interactive = interactive,
                    streaming = streaming,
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

// 一屏高的绘制表面正好等于 Chromium 软件层的像素预算（1220×2656×4 = 12,961,280 字节），再高就整块不绘制
private const val PANEL_SURFACE_RATIO = 0.78f
private const val STREAMING_RELOAD_INTERVAL_MS = 220L



// 整段 HTML 只用一个 WebView：块内自适应高度，块本身就是一整块，不做分段渲染
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HtmlPanel(
    html: String,
    modifier: Modifier = Modifier,
    memoryLabels: Map<Int, String>,
    memoryCitationsEnabled: Boolean,
    onClickMemory: (List<Int>) -> Unit,
    interactive: Boolean,
    streaming: Boolean,
) {
    val safeHtml = remember(html, memoryLabels, memoryCitationsEnabled, interactive) {
        sanitizeHtml(attachScriptAssetUrls(html), interactive).let { sanitized ->
            if (memoryCitationsEnabled) {
                decorateMemoryCitationsInHtml(sanitized, memoryLabels)
            } else {
                sanitized
            }
        }
    }
    // 不能跟随 safeHtml 重建状态：JavascriptInterface 只在 factory 里注册一次，会一直写旧状态，重建后新状态永远收不到高度
    var heightPx by remember { mutableIntStateOf(0) }
    var scrollPx by remember { mutableIntStateOf(0) }
    // 面板内点击会触发整页重载（Lua 改变量后 reloadDisplay），重载前记录位置，加载完再恢复，避免跳回顶部
    var pendingRestoreScroll by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val density = LocalDensity.current.density
    // 绘制表面高度超过窗口就会被 Chromium 的瓦片上限截断而整块不绘制（实测 11k 像素高的面板需要 55 MB，
    // 软件层只有 12.9 MB），所以表面固定为窗口高度的一部分，整段内容仍在同一个 WebView 里连续排版、内部滚动
    val windowHeightPx = LocalWindowInfo.current.containerSize.height
    val surfacePx = (windowHeightPx * PANEL_SURFACE_RATIO).toInt().coerceAtLeast(1)
    val currentOnClickMemory by rememberUpdatedState(onClickMemory)
    val currentOnAction by rememberUpdatedState(LocalUiHtmlAction.current)
    val assetResolver by rememberUpdatedState(LocalUiAssetResolver.current)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val textColorCss = String.format(Locale.US, "#%06X", textColor and 0xFFFFFF)
    val fontSize = LocalTextStyle.current.fontSize.value.takeIf { it > 0f } ?: 16f
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    // 流式输出每个 token 都会换一份 HTML，整页重载会让面板一直闪；这里按时间间隔节流，
    // 生成结束后 streaming=false 会强制做最后一次完整加载
    var lastLoadAt by remember { mutableLongStateOf(0L) }
    // 内容比一屏矮时表面收成内容高度，避免面板下方留一大块空白
    val effectiveSurfacePx = if (heightPx in 1 until surfacePx) heightPx else surfacePx
    val surfaceDp = (effectiveSurfacePx / density).coerceAtLeast(1f).dp
    val maxScrollPx = (heightPx - surfacePx).coerceAtLeast(0)
    // pointerInput(Unit) 的 block 只创建一次，闭包里捕获的普通 val 会一直停在首次组合的值：
    // 那时 heightPx 还是 0，maxScrollPx 恒等于 0，惯性永远不启动。表面高度与滚动上限必须按状态读。
    val currentSurfacePx by rememberUpdatedState(surfacePx)
    val currentMaxScrollPx by rememberUpdatedState(maxScrollPx)
    val scope = rememberCoroutineScope()
    val hostContext = LocalContext.current
    val scroller = remember { OverScroller(hostContext) }
    var flingJob by remember { mutableStateOf<Job?>(null) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(surfaceDp)
            // 面板还能往这个方向滚时，在 Initial 阶段吃掉位移并转给 WebView，聊天列表就不会跟着一起滚；
            // 松手后按记录的滑动速度继续跑惯性，和原生滚动一致
            .pointerInput(Unit) {
                var lastTime = 0L
                var velocityY = 0f
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull() ?: continue
                        val view = webView
                        when {
                            // 新的按下要打断还在跑的惯性，否则手指和 OverScroller 会同时改滚动位置
                            change.pressed && !change.previousPressed -> {
                                flingJob?.cancel()
                                velocityY = 0f
                                lastTime = System.nanoTime()
                            }
                            change.pressed && change.previousPressed -> {
                                val dy = change.positionChange().y
                                val now = System.nanoTime()
                                if (dy != 0f && lastTime != 0L) {
                                    val dt = (now - lastTime) / 1_000_000_000f
                                    if (dt > 0f) velocityY = dy / dt
                                }
                                lastTime = now
                                if (dy == 0f || view == null) continue
                                val canScroll = if (dy < 0f) {
                                    scrollPx + currentSurfacePx < heightPx - 1
                                } else {
                                    scrollPx > 0
                                }
                                if (!canScroll) continue
                                view.scrollBy(0, -dy.toInt())
                                change.consume()
                            }
                            !change.pressed -> {
                                flingJob?.cancel()
                                if (view != null && velocityY != 0f && currentMaxScrollPx > 0) {
                                    scroller.fling(0, scrollPx, 0, -velocityY.toInt(), 0, 0, 0, currentMaxScrollPx)
                                    flingJob = scope.launch {
                                        while (scroller.computeScrollOffset()) {
                                            view.scrollTo(0, scroller.currY)
                                            withFrameNanos { }
                                        }
                                    }
                                }
                                velocityY = 0f
                                lastTime = 0L
                            }
                        }
                    }
                }
            }
    ) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    webView = this
                    setBackgroundColor(Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.blockNetworkLoads = true
                    settings.loadsImagesAutomatically = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = false
                    setInitialScale(100)
                    settings.setSupportZoom(false)
                    settings.builtInZoomControls = false
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    setOnScrollChangeListener { _, _, top, _, _ ->
                        if (top != scrollPx) scrollPx = top
                    }
                    addJavascriptInterface(
                        HeightReporter { measured ->
                            mainHandler.post {
                                if (measured > 0 && measured != heightPx) {
                                    heightPx = measured
                                }
                                if (pendingRestoreScroll > 0) {
                                    val target = pendingRestoreScroll
                                    pendingRestoreScroll = 0
                                    val maxY = (measured - currentSurfacePx).coerceAtLeast(0)
                                    webView?.scrollTo(0, target.coerceAtMost(maxY))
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
                    addJavascriptInterface(
                        HtmlActionReporter { payload ->
                            mainHandler.post {
                                val separator = payload.indexOf('|')
                                val type = if (separator >= 0) payload.substring(0, separator) else "risu"
                                val value = if (separator >= 0) payload.substring(separator + 1) else payload
                                currentOnAction(UiHtmlAction(type = type, value = value))
                            }
                        },
                        HTML_ACTION_INTERFACE,
                    )
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest,
                        ): WebResourceResponse? {
                            val url = request.url.toString()
                            if (url == PANEL_FONT_URL) {
                                return WebResourceResponse(
                                    "font/ttf",
                                    null,
                                    view.context.resources.openRawResource(R.font.alibaba_puhuiti_regular),
                                )
                            }
                            return assetResolver(url)
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            super.onPageFinished(view, url)
                            view.evaluateJavascript(MEASURE_SCRIPT, null)
                            if (pendingRestoreScroll > 0) {
                                val target = pendingRestoreScroll
                                view.post {
                                    view.scrollTo(0, target)
                                }
                            }
                        }
                    }
                    tag = safeHtml.hashCode()
                    lastLoadAt = System.currentTimeMillis()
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
                    val now = System.currentTimeMillis()
                    if (!streaming || now - lastLoadAt >= STREAMING_RELOAD_INTERVAL_MS) {
                        webView.tag = safeHtml.hashCode()
                        lastLoadAt = now
                        pendingRestoreScroll = scrollPx
                        webView.loadDataWithBaseURL(
                            PANEL_BASE_URL,
                            wrapHtml(safeHtml, textColorCss, fontSize),
                            "text/html",
                            "UTF-8",
                            null,
                        )
                    }
                }
            },
            onRelease = { webView ->
                webView.removeJavascriptInterface(HEIGHT_INTERFACE)
                webView.removeJavascriptInterface(MEMORY_CITATION_INTERFACE)
                webView.removeJavascriptInterface(HTML_ACTION_INTERFACE)
                webView.destroy()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(surfaceDp),
        )
    }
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

private class HtmlActionReporter(
    private val onAction: (String) -> Unit,
) {
    @JavascriptInterface
    fun act(payload: String) {
        onAction(payload)
    }
}

// 角色卡的 <img="名称"> 占位符在面板里换成本地资源 URL，由 UI 脚本的资源解析器提供文件
internal fun attachScriptAssetUrls(html: String): String {
    if (!html.contains("<img")) return html
    return CARD_IMAGE_TAG.replace(html) { match ->
        val name = match.groupValues[1]
        "<img src=\"" + ASSET_URL_PREFIX + Uri.encode(name) + "\">"
    }
}

internal fun sanitizeHtml(html: String, interactive: Boolean): String {
    val document = Jsoup.parseBodyFragment(html)
    val removed = if (interactive) {
        "script, iframe, object, embed, link, meta, base, form, input, textarea, select"
    } else {
        "script, iframe, object, embed, link, meta, base, form, input, textarea, select, button"
    }
    document.select(removed).remove()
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

internal fun wrapHtml(content: String, textColor: String, fontSize: Float): String = """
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
        button {
          font-family: inherit;
          font-size: inherit;
          color: inherit;
          background: transparent;
          border: none;
          padding: 0;
          cursor: pointer;
          text-align: inherit;
        }
        button:active { opacity: 0.72; }
        audio, video { max-width: 100%; }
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
        /*
         * 边缘渐隐只作用于这两个视口大小的固定叠层：对整页 html/body 加 mask 会让 Chromium 按整段
         * 文档高度分配遮罩层（11k 像素约 53 MB），超出预算后面板会整块不绘制，1.0.88 已回退过。
         * 叠层本身没有颜色、不接收触摸、不参与排版；backdrop-filter 不可用时自然退化为什么都不画。
         */
        .luzzy-fade {
          position: fixed;
          left: 0;
          right: 0;
          height: 44px;
          z-index: 2147483646;
          pointer-events: none;
          opacity: 0;
          transition: opacity 0.18s ease-out;
          -webkit-backdrop-filter: blur(9px);
          backdrop-filter: blur(9px);
        }
        .luzzy-fade.is-on { opacity: 1; }
        .luzzy-fade-top {
          top: 0;
          -webkit-mask-image: linear-gradient(to bottom, #000 0%, rgba(0, 0, 0, 0.55) 52%, transparent 100%);
          mask-image: linear-gradient(to bottom, #000 0%, rgba(0, 0, 0, 0.55) 52%, transparent 100%);
        }
        .luzzy-fade-bottom {
          bottom: 0;
          -webkit-mask-image: linear-gradient(to top, #000 0%, rgba(0, 0, 0, 0.55) 52%, transparent 100%);
          mask-image: linear-gradient(to top, #000 0%, rgba(0, 0, 0, 0.55) 52%, transparent 100%);
        }
      </style>
    </head>
    <body>$content<div id="luzzy-fade-top" class="luzzy-fade luzzy-fade-top"></div><div id="luzzy-fade-bottom" class="luzzy-fade luzzy-fade-bottom"></div></body>
    </html>
""".trimIndent()

private val HTML_START = Regex(
    """^\s*<(div|section|article|details|table|figure|aside|main|header|footer|style)(?:\s|>)""",
    RegexOption.IGNORE_CASE,
)

private val URL_ATTRIBUTES = setOf("href", "src", "xlink:href")

private val CARD_IMAGE_TAG = Regex("""<img\s*=\s*"([^"]+)"\s*/?>""", RegexOption.IGNORE_CASE)
private const val HEIGHT_INTERFACE = "LuzzyHtmlHeight"
private const val MEMORY_CITATION_INTERFACE = "LuzzyMemoryCitation"
private const val HTML_ACTION_INTERFACE = "LuzzyHtmlAction"
private const val PANEL_BASE_URL = "https://luzzy.local/panel"
private const val PANEL_FONT_URL = "https://luzzy.local/font/puhuiti.ttf"

private val MEASURE_SCRIPT = """
    (function() {
      var docEl = document.documentElement;
      var fadeTop = document.getElementById('luzzy-fade-top');
      var fadeBottom = document.getElementById('luzzy-fade-bottom');
      function syncFades() {
        if (!fadeTop || !fadeBottom) return;
        var y = window.scrollY || (docEl ? docEl.scrollTop : 0) || 0;
        var viewport = window.innerHeight || 0;
        var total = Math.max(
          docEl ? docEl.scrollHeight : 0,
          document.body ? document.body.scrollHeight : 0
        );
        fadeTop.classList.toggle('is-on', y > 3);
        fadeBottom.classList.toggle('is-on', total - viewport - y > 3);
      }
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
        syncFades();
      }
      send();
      if (window.ResizeObserver && document.body) {
        new ResizeObserver(send).observe(document.body);
      }
      window.addEventListener('load', send);
      window.addEventListener('scroll', syncFades, { passive: true });
      window.addEventListener('resize', syncFades);
      setTimeout(send, 120);
      document.addEventListener('click', function(event) {
        var target = event.target;
        var cite = target && target.closest ? target.closest('.luzzy-memory-cite') : null;
        if (cite) {
          event.preventDefault();
          event.stopPropagation();
          if (window.$MEMORY_CITATION_INTERFACE) {
            window.$MEMORY_CITATION_INTERFACE.open(cite.getAttribute('data-memory-nos') || '');
          }
          return;
        }
        if (!target || !target.closest) return;
        var action = target.closest('[data-luzzy-action]');
        if (action) {
          event.preventDefault();
          event.stopPropagation();
          if (window.$HTML_ACTION_INTERFACE) {
            window.$HTML_ACTION_INTERFACE.act('action|' + (action.getAttribute('data-luzzy-action') || ''));
          }
          return;
        }
        var button = target.closest('[risu-btn]');
        if (button) {
          event.preventDefault();
          event.stopPropagation();
          if (window.$HTML_ACTION_INTERFACE) {
            window.$HTML_ACTION_INTERFACE.act('risu|' + (button.getAttribute('risu-btn') || ''));
          }
          return;
        }
        var send = target.closest('[data-luzzy-send]');
        if (send) {
          event.preventDefault();
          event.stopPropagation();
          if (window.$HTML_ACTION_INTERFACE) {
            window.$HTML_ACTION_INTERFACE.act('send|' + (send.getAttribute('data-luzzy-send') || ''));
          }
        }
      }, true);
    })();
""".trimIndent()
