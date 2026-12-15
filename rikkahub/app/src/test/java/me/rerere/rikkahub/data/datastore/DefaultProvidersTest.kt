package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.ProviderBackend
import me.rerere.ai.provider.Model
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultProvidersTest {
    @Test
    fun `default provider includes enabled local llama cpp without credentials`() {
        val local = DEFAULT_PROVIDERS.single { it.id == LOCAL_MODEL_PROVIDER_ID } as ProviderSetting.OpenAI
        assertEquals("本地模型 (llama.cpp)", local.name)
        assertEquals(ProviderBackend.LOCAL_LLAMA_CPP, local.backend)
        assertEquals("", local.apiKey)
        assertEquals("", local.baseUrl)
        assertTrue(local.enabled)
        assertTrue(local.builtIn)
    }

    @Test
    fun `older settings gain local provider exactly once without replacing existing providers`() {
        val remote = ProviderSetting.OpenAI(name = "My remote", apiKey = "secret", models = listOf(Model(modelId = "remote")))
        val first = Settings(providers = listOf(remote)).withBuiltInDefaults(phoneUseSupported = false)
        val second = first.withBuiltInDefaults(phoneUseSupported = false)
        assertEquals(1, second.providers.count { it.id == LOCAL_MODEL_PROVIDER_ID })
        assertEquals(remote, second.providers.first { it.id == remote.id })
        assertEquals(first.providers, second.providers)
    }

    @Test
    fun `normalization preserves existing local provider user choices`() {
        val local = (DEFAULT_PROVIDERS.single { it.id == LOCAL_MODEL_PROVIDER_ID } as ProviderSetting.OpenAI).copy(
            name = "我的离线模型",
            enabled = false,
            models = listOf(Model(modelId = "local", displayName = "Custom name")),
        )
        val settings = Settings(providers = listOf(local)).normalized(phoneUseSupported = false)
        val normalized = settings.normalized(phoneUseSupported = false)
        val actual = normalized.providers.single { it.id == local.id } as ProviderSetting.OpenAI
        assertEquals(local.name, actual.name)
        assertFalse(actual.enabled)
        assertEquals(local.models, actual.models)
        assertEquals(ProviderBackend.LOCAL_LLAMA_CPP, actual.backend)
        assertEquals(settings.providers, normalized.providers)
    }

    @Test
    fun `empty provider list gets the built-in aggregators`() {
        val providers = Settings(providers = emptyList()).normalized().providers

        val sta1n = providers.first { it.id == STA1N_PROVIDER_ID } as ProviderSetting.OpenAI
        assertEquals("STA1N API🍪", sta1n.name)
        assertEquals("https://sta1n.ai/v1", sta1n.baseUrl)
        assertTrue(sta1n.builtIn)
        assertTrue(providers.any { it.id == SSLL_PROVIDER_ID })
        assertTrue(providers.any { it.id == DEEPSEEK_PROVIDER_ID })
    }
}
