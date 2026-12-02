package me.rerere.rikkahub.data.sync.importer

import me.rerere.ai.provider.ProviderSetting

internal fun mergeImportedProviders(
    current: List<ProviderSetting>,
    imported: List<ProviderSetting>,
): List<ProviderSetting> {
    val result = current.toMutableList()
    imported.forEach { importedProvider ->
        val index = result.indexOfFirst { it.id == importedProvider.id }
            .takeIf { it >= 0 }
            ?: result.indexOfFirst { it.matchesEndpoint(importedProvider) }.takeIf { it >= 0 }
        if (index == null) {
            result += importedProvider
            return@forEach
        }

        val existing = result[index]
        val modelIds = existing.models.mapTo(HashSet()) { it.modelId }
        val missingModels = importedProvider.models.filterNot { it.modelId in modelIds }
        if (missingModels.isNotEmpty()) {
            result[index] = existing.copyProvider(models = existing.models + missingModels)
        }
    }
    return result
}

private fun ProviderSetting.matchesEndpoint(other: ProviderSetting): Boolean {
    val left = this as? ProviderSetting.ApiKey ?: return false
    val right = other as? ProviderSetting.ApiKey ?: return false
    return this::class == other::class &&
        name.equals(other.name, ignoreCase = true) &&
        left.baseUrl.isNotBlank() &&
        right.baseUrl.isNotBlank() &&
        left.baseUrl.trimEnd('/').equals(right.baseUrl.trimEnd('/'), ignoreCase = true)
}
