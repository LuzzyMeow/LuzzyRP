package me.rerere.rikkahub.ui.pages.bilibili

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.bilibili.BilibiliDataSource
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.ui.toast.ToastType
import org.koin.compose.koinInject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val BILIBILI_LOGIN_URL = "https://passport.bilibili.com/login"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BilibiliLoginPage() {
    val navController = LocalNavController.current
    val repository: BilibiliDataSource = koinInject()
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    val loginTitle = stringResource(R.string.assistant_page_local_tools_bilibili_login)
    val loginSuccessText = stringResource(R.string.assistant_page_local_tools_bilibili_login_success)
    var completed by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        scope.launch { repository.flushCookies() }
    }

    LaunchedEffect(repository, navController) {
        delay(1_200)
        while (!completed) {
            repository.flushCookies()
            val login = repository.loginState()
            if (login.loggedIn) {
                completed = true
                repository.flushCookies()
                toaster.show(message = loginSuccessText, type = ToastType.Success)
                navController.popBackStack()
                break
            }
            delay(2_500)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(loginTitle) },
                navigationIcon = { BackButton() },
            )
        },
    ) { padding ->
        AndroidView(
            factory = { context ->
                val webView = WebView(context)
                webView.apply {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        useWideViewPort = true
                        loadWithOverviewMode = true
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ): Boolean {
                            val target = request.url.toString()
                            val httpsUrl = target.toHttpUrlOrNull()
                            return httpsUrl == null || !httpsUrl.isHttps ||
                                !isBilibiliLoginHost(httpsUrl.host)
                        }
                    }
                    CookieManager.getInstance().apply {
                        setAcceptCookie(true)
                        setAcceptThirdPartyCookies(webView, true)
                    }
                    loadUrl(BILIBILI_LOGIN_URL)
                }
            },
            onRelease = { webView ->
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.removeAllViews()
                webView.destroy()
            },
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

internal fun isBilibiliLoginHost(host: String): Boolean =
    host == "bilibili.com" ||
        host.endsWith(".bilibili.com") ||
        host == "b23.tv" ||
        host.endsWith(".b23.tv")
