package me.rerere.rikkahub.ui.pages.chat

import android.annotation.SuppressLint
import android.graphics.Color
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import me.rerere.rikkahub.data.ai.uiscript.ASSET_URL_PREFIX
import me.rerere.rikkahub.data.ai.uiscript.CharxImporter
import me.rerere.rikkahub.data.ai.uiscript.RisuMacros
import me.rerere.rikkahub.data.ai.uiscript.UI_ASSET_BASE
import me.rerere.rikkahub.data.ai.uiscript.assetFile
import me.rerere.rikkahub.data.ai.uiscript.assetNameFromUrl
import me.rerere.rikkahub.data.ai.uiscript.backgroundAudioNames
import me.rerere.rikkahub.data.ai.uiscript.backgroundImageNames
import me.rerere.rikkahub.data.ai.uiscript.expandAssetMacros
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.data.model.UiScriptSettings
import me.rerere.rikkahub.ui.components.richtext.LocalUiScriptVariables

/**
 * UI 脚本的背景嵌入：{{bg::名}} 铺背景图，{{audio::名}} / {{bgm::名}} 循环播放，
 * 其余 HTML/CSS 交给底层 WebView。仍然不放开网络与文件访问。
 */
@Composable
fun UiScriptBackground(
    scripts: List<UiScript>,
    settings: UiScriptSettings,
    modifier: Modifier = Modifier,
) {
    if (scripts.isEmpty()) return
    if (!settings.enableBackgroundEmbed && !settings.enableAudioAssets) return
    val context = LocalContext.current
    // 资源可能是从 CharX 包里现解出来的，解压不能在组合（主线程）里做
    val backgroundImage by produceState<String?>(null, scripts) {
        value = withContext(Dispatchers.IO) {
            scripts.firstNotNullOfOrNull { script ->
                script.backgroundImageNames().firstNotNullOfOrNull { name ->
                    script.assetFile(context, name)?.absolutePath
                }
            }
        }
    }
    // 同一时刻只播一个脚本的一条音频：取第一个声明了 {{audio::}} 的脚本
    val audioFile by produceState<String?>(null, scripts, settings.enableAudioAssets) {
        value = if (!settings.enableAudioAssets) {
            null
        } else {
            withContext(Dispatchers.IO) {
                scripts.firstNotNullOfOrNull { script ->
                    script.backgroundAudioNames().firstNotNullOfOrNull { name ->
                        script.assetFile(context, name)?.absolutePath
                    }
                }
            }
        }
    }
    val scriptVars = LocalUiScriptVariables.current
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val html by produceState("", scripts, settings.enableBackgroundEmbed, scriptVars, screenWidth) {
        value = if (!settings.enableBackgroundEmbed) {
            ""
        } else {
            withContext(Dispatchers.IO) {
                scripts.joinToString("\n") { script ->
                    script.expandAssetMacros(
                        context,
                        RisuMacros.expand(script.backgroundHtml, scriptVars, screenWidth),
                    )
                }
            }
        }
    }

    UiScriptAudio(file = audioFile)

    Box(modifier = modifier.fillMaxSize()) {
        if (backgroundImage != null) {
            AsyncImage(
                model = backgroundImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (html.isNotBlank()) {
            BackgroundHtmlPanel(html = html, scripts = scripts)
        }
    }
}

@Composable
private fun UiScriptAudio(file: String?) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(file, lifecycleOwner) {
        val player = file?.let { path ->
            runCatching {
                MediaPlayer().apply {
                    setDataSource(path)
                    isLooping = true
                    setOnPreparedListener { it.start() }
                    prepareAsync()
                }
            }.getOrNull()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> player?.runCatching { if (isPlaying) pause() }
                Lifecycle.Event.ON_START -> player?.runCatching { if (!isPlaying) start() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player?.runCatching {
                setOnPreparedListener(null)
                stop()
                release()
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BackgroundHtmlPanel(
    html: String,
    scripts: List<UiScript>,
) {
    // JavascriptInterface 只在 factory 注册一次，高度状态不能跟着 html 重建
    var heightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current.density
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val heightDp = (heightPx / density).coerceAtLeast(1f).dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 必须在 height() 之前，否则外层固定高度会压掉高度动画
            .animateContentSize()
            .height(heightDp),
    ) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    addJavascriptInterface(
                        BackgroundHeightReporter { measured ->
                            mainHandler.post {
                                if (measured > 0 && measured != heightPx) heightPx = measured
                            }
                        },
                        BACKGROUND_HEIGHT_INTERFACE,
                    )
                    setBackgroundColor(Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.blockNetworkLoads = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.loadsImagesAutomatically = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = false
                    setInitialScale(100)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest,
                        ): WebResourceResponse? {
                            val url = request.url.toString()
                            if (url == BACKGROUND_FONT_URL) {
                                return WebResourceResponse(
                                    "font/ttf",
                                    null,
                                    view.context.resources.openRawResource(
                                        me.rerere.rikkahub.R.font.alibaba_puhuiti_regular
                                    ),
                                )
                            }
                            val name = assetNameFromUrl(url) ?: return null
                            // 索引里可能只有规范化前的名字，直接按名字解，别先用 asset() 精确匹配把别名挡掉
                            val file = scripts.firstNotNullOfOrNull { script ->
                                script.assetFile(view.context, name)
                            } ?: return null
                            return WebResourceResponse(
                                CharxImporter.mimeTypeOf(name),
                                null,
                                file.inputStream(),
                            )
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            super.onPageFinished(view, url)
                            view.evaluateJavascript(BACKGROUND_MEASURE_SCRIPT, null)
                        }
                    }
                    tag = html
                    loadDataWithBaseURL(UI_ASSET_BASE, wrapBackgroundHtml(html), "text/html", "UTF-8", null)
                }
            },
            update = { webView ->
                if (webView.tag != html) {
                    webView.tag = html
                    heightPx = 0
                    webView.scrollTo(0, 0)
                    webView.loadDataWithBaseURL(UI_ASSET_BASE, wrapBackgroundHtml(html), "text/html", "UTF-8", null)
                }
            },
            onRelease = { webView ->
                webView.removeJavascriptInterface(BACKGROUND_HEIGHT_INTERFACE)
                webView.destroy()
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun wrapBackgroundHtml(content: String): String = """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1.0">
      <style>
        html, body { margin: 0; padding: 0; width: 100%; height: auto; overflow: visible; background: transparent; }
        body { font-family: "LuzzyPuHuiTi", sans-serif; }
        @font-face {
          font-family: "LuzzyPuHuiTi";
          src: url("$BACKGROUND_FONT_URL") format("truetype");
          font-weight: 400;
          font-style: normal;
        }
        img { max-width: 100%; }
        *, *::before, *::after { box-sizing: border-box; }
      </style>
    </head>
    <body>$content</body>
    </html>
""".trimIndent()

private const val BACKGROUND_FONT_URL = "$UI_ASSET_BASE/font/puhuiti.ttf"
private const val BACKGROUND_HEIGHT_INTERFACE = "LuzzyBackgroundHeight"

private val BACKGROUND_MEASURE_SCRIPT = """
    (function() {
      function send() {
        var body = document.body;
        var height = Math.ceil(Math.max(
          document.documentElement ? document.documentElement.scrollHeight : 0,
          body ? body.scrollHeight : 0,
          body ? body.offsetHeight : 0,
          body ? body.getBoundingClientRect().height : 0
        ) * (window.devicePixelRatio || 1));
        if (window.${BACKGROUND_HEIGHT_INTERFACE} && height > 0) {
          window.${BACKGROUND_HEIGHT_INTERFACE}.report(height);
        }
      }
      send();
      if (window.ResizeObserver && document.body) {
        new ResizeObserver(send).observe(document.body);
      }
      window.addEventListener('load', send);
      setTimeout(send, 120);
    })();
""".trimIndent()

private class BackgroundHeightReporter(
    private val onHeight: (Int) -> Unit,
) {
    @JavascriptInterface
    fun report(height: Int) {
        onHeight(height)
    }
}
