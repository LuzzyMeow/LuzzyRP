package me.rerere.rikkahub.data.bilibili

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.remote.SettingsProxyAuthenticator
import me.rerere.rikkahub.data.remote.SettingsProxySelector
import me.rerere.rikkahub.utils.JsonInstant
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

internal interface BilibiliHttp {
    suspend fun getJson(
        url: String,
        params: Map<String, String> = emptyMap(),
        cookie: String = "",
    ): JsonObject

    suspend fun getText(
        url: String,
        cookie: String = "",
    ): String
}

internal class BilibiliRateLimiter(
    private val gapMillis: Long = 2_000,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private var lastRequestAt: Long = 0

    suspend fun awaitTurn() = mutex.withLock {
        val waitMillis = (lastRequestAt + gapMillis - nowMillis()).coerceAtLeast(0)
        if (waitMillis > 0) sleep(waitMillis)
        lastRequestAt = nowMillis()
    }
}

internal class OkHttpBilibiliHttp(
    settingsStore: SettingsStore,
    private val limiter: BilibiliRateLimiter = BilibiliRateLimiter(),
) : BilibiliHttp {
    private val client = OkHttpClient.Builder()
        .proxySelector(SettingsProxySelector(settingsStore))
        .proxyAuthenticator(SettingsProxyAuthenticator(settingsStore))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .retryOnConnectionFailure(true)
        .build()

    private fun request(url: String, params: Map<String, String>, cookie: String): Request {
        val httpUrl = url.toHttpUrl().newBuilder().apply {
            params.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        return Request.Builder()
            .url(httpUrl)
            .header("User-Agent", BILIBILI_USER_AGENT)
            .header("Referer", "https://www.bilibili.com/")
            .apply {
                if (httpUrl.host in BILIBILI_COOKIE_HOSTS && cookie.isNotBlank()) {
                    header("Cookie", cookie)
                }
            }
            .get()
            .build()
    }

    override suspend fun getJson(
        url: String,
        params: Map<String, String>,
        cookie: String,
    ): JsonObject {
        limiter.awaitTurn()
        return fetchText(request(url, params, cookie), MAX_JSON_RESPONSE_BYTES)
            .let { JsonInstant.parseToJsonElement(it).jsonObject }
    }

    override suspend fun getText(url: String, cookie: String): String {
        limiter.awaitTurn()
        return fetchText(request(url, emptyMap(), cookie), MAX_SUBTITLE_RESPONSE_BYTES)
    }

    private suspend fun fetchText(request: Request, maxBytes: Long): String {
        val call = client.newCall(request)
        val response = call.awaitResponse()
        return response.use {
            check(it.isSuccessful) {
                "B站请求失败：HTTP ${it.code} ${request.url.encodedPath}"
            }
            val contentLength = it.body.contentLength()
            check(contentLength <= maxBytes) {
                "B站响应过大"
            }
            val source = it.body.source()
            check(!source.request(maxBytes + 1)) {
                "B站响应过大"
            }
            val bytes = source.readByteArray()
            check(bytes.size.toLong() <= maxBytes) {
                "B站响应过大"
            }
            bytes.decodeToString()
        }
    }

    private suspend fun Call.awaitResponse(): Response =
        suspendCancellableCoroutine { continuation ->
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWith(Result.failure(e))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isActive) {
                        continuation.resumeWith(Result.success(response))
                    } else {
                        response.close()
                    }
                }
            })
            continuation.invokeOnCancellation { cancel() }
        }
}

internal const val BILIBILI_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private val BILIBILI_COOKIE_HOSTS = setOf(
    "api.bilibili.com",
    "www.bilibili.com",
    "passport.bilibili.com",
)

private const val MAX_JSON_RESPONSE_BYTES = 2L * 1024 * 1024
private const val MAX_SUBTITLE_RESPONSE_BYTES = 8L * 1024 * 1024
