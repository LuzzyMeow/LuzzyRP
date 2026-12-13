package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.ProviderSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultProvidersTest {
    @Test
    fun `empty provider list gets the STA1N built-in`() {
        val providers = Settings(providers = emptyList()).normalized().providers

        val sta1n = providers.single() as ProviderSetting.OpenAI
        assertEquals("STA1N API🍪", sta1n.name)
        assertEquals("https://sta1n.ai/v1", sta1n.baseUrl)
        assertTrue(sta1n.builtIn)
    }
}
