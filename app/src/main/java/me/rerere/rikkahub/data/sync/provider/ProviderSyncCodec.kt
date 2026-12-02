package me.rerere.rikkahub.data.sync.provider

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import java.util.UUID
import kotlin.uuid.Uuid

@Serializable
data class ProviderSyncPatch(
    val providers: List<ProviderSyncPatchEntry> = emptyList(),
    val deleted: List<String> = emptyList(),
)

@Serializable
data class ProviderSyncPatchEntry(
    val id: String,
    val name: String? = null,
    val type: String? = null,
    val baseUrl: String? = null,
    val apiKey: String? = null,
    val models: List<String>? = null,
)

fun encodeProvidersForSync(json: Json, providers: List<ProviderSetting>): String =
    json.encodeToString(providers.filterIsInstance<ProviderSetting.ApiKey>())

fun applyProviderPatch(
    json: Json,
    current: List<ProviderSetting>,
    payload: String,
): List<ProviderSetting> {
    val patch = json.decodeFromString<ProviderSyncPatch>(payload)
    val result = current.toMutableList()
    patch.deleted.forEach { deletedId ->
        val stableId = stableProviderId(deletedId)
        result.removeAll { provider ->
            provider.id == stableId
        }
    }
    patch.providers.forEach { entry ->
        val index = result.indexOfFirst { it.id.toString() == entry.id }
            .takeIf { it >= 0 }
            ?: entry.baseUrl?.takeIf { it.isNotBlank() }?.let { baseUrl ->
                result.indexOfFirst { provider ->
                    provider is ProviderSetting.ApiKey &&
                        provider.baseUrl.trimEnd('/').equals(baseUrl.trimEnd('/'), ignoreCase = true)
                }.takeIf { it >= 0 }
            }
        if (index != null) {
            val provider = result[index]
            if (provider is ProviderSetting.ApiKey) {
                result[index] = provider.withSyncPatch(entry)
            }
            return@forEach
        }
        if (entry.baseUrl.isNullOrBlank()) return@forEach
        val id = stableProviderId(entry.id)
        val name = entry.name?.takeIf { it.isNotBlank() } ?: "LuzzyRP"
        val baseUrl = entry.baseUrl.trimEnd('/')
        val apiKey = entry.apiKey.orEmpty()
        val models = entry.models.orEmpty().map { modelId -> Model(modelId = modelId, displayName = modelId) }
        result += when (entry.type?.lowercase()) {
            "google" -> ProviderSetting.Google(
                id = id,
                name = name,
                baseUrl = baseUrl,
                apiKey = apiKey,
                models = models,
            )

            "claude" -> ProviderSetting.Claude(
                id = id,
                name = name,
                baseUrl = baseUrl,
                apiKey = apiKey,
                models = models,
            )

            else -> ProviderSetting.OpenAI(
                id = id,
                name = name,
                baseUrl = baseUrl,
                apiKey = apiKey,
                models = models,
            )
        }
    }
    return result
}

private fun ProviderSetting.ApiKey.withSyncPatch(entry: ProviderSyncPatchEntry): ProviderSetting {
    val patched = when (this) {
        is ProviderSetting.OpenAI -> copy(
            name = entry.name?.takeIf { it.isNotBlank() } ?: name,
            baseUrl = entry.baseUrl?.takeIf { it.isNotBlank() } ?: baseUrl,
            apiKey = entry.apiKey ?: apiKey,
        )

        is ProviderSetting.Google -> copy(
            name = entry.name?.takeIf { it.isNotBlank() } ?: name,
            baseUrl = entry.baseUrl?.takeIf { it.isNotBlank() } ?: baseUrl,
            apiKey = entry.apiKey ?: apiKey,
        )

        is ProviderSetting.Claude -> copy(
            name = entry.name?.takeIf { it.isNotBlank() } ?: name,
            baseUrl = entry.baseUrl?.takeIf { it.isNotBlank() } ?: baseUrl,
            apiKey = entry.apiKey ?: apiKey,
        )
    }
    val modelIds = entry.models ?: return patched
    val existing = patched.models.associateBy { it.modelId }
    return patched.copyProvider(
        models = modelIds.distinct().map { modelId ->
            existing[modelId] ?: Model(modelId = modelId, displayName = modelId)
        }
    )
}

internal fun stableProviderId(key: String): Uuid = Uuid.parse(
    UUID.nameUUIDFromBytes("luzzy-provider:$key".toByteArray()).toString()
)
