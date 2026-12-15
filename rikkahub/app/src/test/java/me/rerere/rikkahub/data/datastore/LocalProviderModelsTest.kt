package me.rerere.rikkahub.data.datastore

import kotlinx.coroutines.runBlocking
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderBackend
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.providers.local.InstalledLocalModel
import me.rerere.ai.provider.providers.local.InstalledLocalModelResolver
import me.rerere.ai.provider.providers.local.LocalModelProvider
import me.rerere.rikkahub.ui.components.ai.ModelListState
import org.junit.Assert.*
import org.junit.Test

class LocalProviderModelsTest {
    private val local = DEFAULT_PROVIDERS.single { it.id == LOCAL_MODEL_PROVIDER_ID } as ProviderSetting.OpenAI

    @Test
    fun `listModels populates the settings field used by chat picker`() = runBlocking {
        val resolver = FakeResolver(listOf(InstalledLocalModel("qwen", "Qwen", "/models/qwen.gguf")))
        val provider = LocalModelProvider(resolver)
        val settings = Settings(providers = listOf(local))
        val loaded = settings.loadLocalProviderModels { provider.listModels(it) }
        val updated = settings.withLocalProviderModels(loaded)
        assertEquals(1, resolver.listCalls)
        val state = ModelListState(null, updated.providers, ModelType.CHAT)
        val selectedProvider = state.filteredProviders.single()
        assertEquals(ProviderBackend.LOCAL_LLAMA_CPP, (selectedProvider as ProviderSetting.OpenAI).backend)
        assertEquals("qwen", selectedProvider.models.single().modelId)
        assertEquals(selectedProvider, selectedProvider.models.single().findProvider(updated.providers))
    }

    @Test
    fun `refresh preserves model edits ids order and provider settings`() = runBlocking {
        val resolver = FakeResolver(listOf(
            InstalledLocalModel("qwen", "Qwen", "/qwen.gguf"),
            InstalledLocalModel("new", "New", "/new.gguf"),
        ))
        val provider = LocalModelProvider(resolver)
        val current = Model(modelId = "qwen", displayName = "Renamed", contextLength = 2048)
        val configured = local.copy(name = "Offline", enabled = false, models = listOf(current, Model(modelId = "removed")))
        val settings = Settings(providers = listOf(configured))
        val loaded = settings.loadLocalProviderModels { provider.listModels(it) }
        val first = settings.withLocalProviderModels(loaded)
        val second = first.withLocalProviderModels(loaded)
        val actual = first.providers.single() as ProviderSetting.OpenAI
        assertEquals("Offline", actual.name)
        assertFalse(actual.enabled)
        assertEquals(listOf("qwen", "new"), actual.models.map { it.modelId })
        assertEquals(current, actual.models.first())
        assertEquals(first, second)
    }

    @Test
    fun `empty installed list clears stale models without querying remote provider`() = runBlocking {
        val resolver = FakeResolver(emptyList())
        val provider = LocalModelProvider(resolver)
        val remote = ProviderSetting.OpenAI(models = listOf(Model(modelId = "remote")))
        val settings = Settings(providers = listOf(local.copy(models = listOf(Model(modelId = "stale"))), remote))
        val updated = settings.withLocalProviderModels(settings.loadLocalProviderModels {
            assertEquals(local.id, it.id)
            provider.listModels(it)
        })
        assertEquals(1, resolver.listCalls)
        assertTrue(updated.providers.first().models.isEmpty())
        assertSame(remote, updated.providers.last())
    }

    private class FakeResolver(private val installed: List<InstalledLocalModel>) : InstalledLocalModelResolver {
        var listCalls = 0
        override suspend fun listInstalled(): List<InstalledLocalModel> {
            listCalls++
            return installed
        }
        override suspend fun resolve(modelId: String) = installed.single { it.id == modelId }
    }
}
