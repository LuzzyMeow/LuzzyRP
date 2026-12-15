package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderBackend
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.ProviderSetting
import kotlin.uuid.Uuid

/** Use the Provider listModels entry point, then publish through the same settings field as remote models. */
internal suspend fun SettingsStore.refreshLocalProviderModels(manager: ProviderManager) {
    val loaded = awaitLoaded().loadLocalProviderModels { setting ->
        manager.getProviderByType(setting).listModels(setting)
    }
    if (loaded.isNotEmpty()) update { it.withLocalProviderModels(loaded) }
}

internal suspend fun Settings.loadLocalProviderModels(
    listModels: suspend (ProviderSetting.OpenAI) -> List<Model>,
): Map<Uuid, List<Model>> = providers.filterIsInstance<ProviderSetting.OpenAI>()
    .filter { it.backend == ProviderBackend.LOCAL_LLAMA_CPP }
    .associate { it.id to listModels(it) }

internal fun Settings.withLocalProviderModels(loaded: Map<Uuid, List<Model>>): Settings = copy(
    providers = providers.map { provider ->
        val installed = loaded[provider.id]
        if (installed == null || provider !is ProviderSetting.OpenAI || provider.backend != ProviderBackend.LOCAL_LLAMA_CPP) {
            provider
        } else {
            val currentByModelId = provider.models.associateBy { it.modelId }
            val installedByModelId = installed.associateBy { it.modelId }
            // Preserve order, IDs and edits for installed models, then append newly installed entries.
            val retained = provider.models.filter { it.modelId in installedByModelId }
            provider.copy(models = retained + installed.filter { it.modelId !in currentByModelId })
        }
    },
)
