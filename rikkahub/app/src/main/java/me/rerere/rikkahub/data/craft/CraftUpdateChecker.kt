package me.rerere.rikkahub.data.craft

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.utils.JsonInstant
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface CraftUpdateResult {
    data object Skipped : CraftUpdateResult
    data object NoUpdate : CraftUpdateResult
    data class Updated(val appIds: List<String>) : CraftUpdateResult
}

class CraftUpdateChecker(
    private val store: CraftStore,
    httpClient: OkHttpClient,
) {
    private val manifestClient = httpClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun check(force: Boolean = false): CraftUpdateResult {
        val now = System.currentTimeMillis()
        if (!force && now - store.state.value.lastCheckAt < CHECK_INTERVAL_MS) return CraftUpdateResult.Skipped
        var lastError: Throwable? = null
        val attempted = mutableListOf<String>()
        for (url in resolveManifestUrls()) {
            attempted += url
            try {
                return fetch(now, url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw IOException(
            "检查更新失败: ${lastError?.message ?: "没有可用更新地址"}; 已尝试: ${attempted.joinToString()}",
            lastError,
        )
    }

    private suspend fun fetch(now: Long, url: String): CraftUpdateResult = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).apply {
            store.state.value.remoteEtag?.takeIf { it.isNotBlank() }?.let { header("If-None-Match", it) }
        }.build()
        val response = manifestClient.newCall(request).execute()
        response.use {
            currentCoroutineContext().ensureActive()
            if (it.code == 304) {
                val remote = loadRemoteManifest()
                if (remote != null) store.applyRemoteManifest(remote)
                store.update { state -> state.copy(lastCheckAt = now, remoteEtag = it.header("ETag") ?: state.remoteEtag) }
                return@withContext CraftUpdateResult.NoUpdate
            }
            if (!it.isSuccessful) throw IOException("检查更新失败: HTTP ${it.code} ($url)")
            val remote = JsonInstant.decodeFromString<CraftManifest>(it.body.string())
            remote.validate()
            val previous = store.manifest.value.apps.associateBy { app -> app.id }
            val merged = store.applyRemoteManifest(remote)
            val changed = merged.apps.mapNotNull { app ->
                val old = previous[app.id]
                app.id.takeIf { old == null || compareCraftVersions(app.version, old.version) > 0 }
            }
            store.update { state -> state.copy(lastCheckAt = now, remoteEtag = it.header("ETag")) }
            if (changed.isEmpty()) CraftUpdateResult.NoUpdate else CraftUpdateResult.Updated(changed)
        }
    }

    private fun loadRemoteManifest(): CraftManifest? {
        val file = store.remoteManifestFile().takeIf { value -> value.isFile } ?: return null
        return JsonInstant.decodeFromString<CraftManifest>(file.readText()).also { it.validate() }
    }

    companion object {
        const val REMOTE_MANIFEST_URL =
            "https://raw.githubusercontent.com/LuzzyMeow/LuzzyRP/main/craft/manifest.json"
        private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
        private const val CONNECT_TIMEOUT_SECONDS = 10L
        private const val READ_TIMEOUT_SECONDS = 20L

        internal fun resolveManifestUrls(): List<String> =
            (OkHttpCraftDownloader.CHINA_GITHUB_MIRRORS.map { it + REMOTE_MANIFEST_URL } + REMOTE_MANIFEST_URL)
                .distinct()
    }
}
