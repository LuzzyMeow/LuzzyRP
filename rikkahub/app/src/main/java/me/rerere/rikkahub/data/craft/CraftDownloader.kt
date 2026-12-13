package me.rerere.rikkahub.data.craft

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

interface CraftDownloader {
    suspend fun download(
        asset: CraftAsset,
        target: File,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit,
    )
}

class OkHttpCraftDownloader(private val client: OkHttpClient) : CraftDownloader {
    override suspend fun download(
        asset: CraftAsset,
        target: File,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit,
    ) {
        val urls = resolveDownloadUrls(asset)
        val downloadClient = client.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
        var lastError: Throwable? = null
        val attempts = mutableListOf<String>()
        urls@ for (url in urls) {
            for (attempt in 0 until MAX_ATTEMPTS_PER_URL) {
                target.parentFile?.mkdirs()
                target.delete()
                attempts += url
                try {
                    downloadOnce(downloadClient, url, target, onProgress)
                } catch (e: CancellationException) {
                    target.delete()
                    throw e
                } catch (e: Throwable) {
                    target.delete()
                    lastError = e
                    continue
                }
                if (matchesSha256(target, asset.sha256)) return
                target.delete()
                lastError = CraftInstallException(
                    "下载校验失败: 期望 ${asset.sha256.take(12)}…"
                )
                continue@urls
            }
        }
        throw CraftInstallException(
            "下载失败: ${lastError?.message ?: "没有可用下载地址"}; 已尝试镜像: ${attempts.joinToString()}",
            lastError,
        )
    }

    private suspend fun matchesSha256(file: File, expected: String): Boolean {
        val normalized = expected.trim()
        if (normalized.length != 64) return true
        return withContext(Dispatchers.IO) {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            actual.equals(normalized, ignoreCase = true)
        }
    }

    private suspend fun downloadOnce(
        client: OkHttpClient,
        url: String,
        target: File,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit,
    ) = suspendCancellableCoroutine<Unit> { continuation ->
        val call = client.newCall(Request.Builder().url(url).build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                var completed = false
                try {
                    response.use {
                        if (!it.isSuccessful) error("HTTP ${it.code}")
                        val body = it.body
                        val total = body.contentLength().takeIf { length -> length >= 0 }
                        var bytesRead = 0L
                        var lastReport = 0L
                        target.outputStream().use { output ->
                            body.byteStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    continuation.context.ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    output.write(buffer, 0, count)
                                    bytesRead += count
                                    if (bytesRead - lastReport >= 512 * 1024 || bytesRead == total) {
                                        continuation.context.ensureActive()
                                        lastReport = bytesRead
                                        onProgress(bytesRead, total)
                                    }
                                }
                            }
                        }
                    }
                    completed = true
                    if (continuation.isActive) continuation.resume(Unit) {}
                } catch (e: Throwable) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                } finally {
                    if (!completed) target.delete()
                }
            }
        })
    }

    internal companion object {
        const val MAX_ATTEMPTS_PER_URL = 2
        const val CONNECT_TIMEOUT_SECONDS = 15L
        const val READ_TIMEOUT_SECONDS = 30L
        private const val GITHUB_PREFIX = "https://github.com/"
        val CHINA_GITHUB_MIRRORS = listOf(
            "https://gh.nxnow.top/",
            "https://cdn.gh-proxy.com/",
            "https://gh-proxy.com/",
            "https://edgeone.gh-proxy.com/",
        )

        fun resolveDownloadUrls(asset: CraftAsset): List<String> {
            val explicitMirrors = (asset.mirrorUrls + asset.mirrors).filter { it.isNotBlank() }
            return if (asset.url.startsWith(GITHUB_PREFIX)) {
                (explicitMirrors + CHINA_GITHUB_MIRRORS.map { it + asset.url } + listOf(asset.url))
                    .filter { it.isNotBlank() }
                    .distinct()
            } else {
                (listOf(asset.url) + explicitMirrors)
                    .filter { it.isNotBlank() }
                    .distinct()
            }
        }
    }
}
