package me.rerere.rikkahub.data.localmodels

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.ai.provider.providers.local.InstalledLocalModel
import me.rerere.ai.provider.providers.local.InstalledLocalModelResolver
import me.rerere.ai.provider.providers.local.LocalModelProviderError
import me.rerere.ai.provider.providers.local.LocalModelProviderException

/** 读取现有下载器的文件和 .verified 状态，不触发下载或补验。 */
class DownloadedLocalModelResolver(
    private val downloads: LocalModelDownloadManager,
    private val entries: List<LocalModelEntry> = LocalModelCatalog.models,
) : InstalledLocalModelResolver {
    override suspend fun listInstalled(): List<InstalledLocalModel> = withContext(Dispatchers.IO) {
        entries.filter { entry ->
            supported(entry) && entry.verified && downloads.isInstalled(entry)
        }.map(::installed)
    }

    override suspend fun resolve(modelId: String): InstalledLocalModel = withContext(Dispatchers.IO) {
        val entry = entries.firstOrNull { it.id == modelId && supported(it) }
            ?: throw LocalModelProviderException(LocalModelProviderError.UNKNOWN_MODEL, "Unknown local chat model: $modelId")
        if (!downloads.fileOf(entry).isFile) {
            throw LocalModelProviderException(LocalModelProviderError.NOT_INSTALLED, "Local model is not installed: $modelId")
        }
        if (!entry.verified || !downloads.isInstalled(entry)) {
            throw LocalModelProviderException(LocalModelProviderError.UNVERIFIED, "Local model has no valid verification marker: $modelId")
        }
        installed(entry)
    }

    private fun supported(entry: LocalModelEntry) =
        entry.engine == LocalModelEngine.LLAMA_CPP

    private fun installed(entry: LocalModelEntry) = InstalledLocalModel(
        id = entry.id,
        displayName = entry.displayName,
        absolutePath = downloads.fileOf(entry).absolutePath,
        type = if (entry.kind == LocalModelKind.EMBEDDING) me.rerere.ai.provider.ModelType.EMBEDDING else me.rerere.ai.provider.ModelType.CHAT,
    )
}
