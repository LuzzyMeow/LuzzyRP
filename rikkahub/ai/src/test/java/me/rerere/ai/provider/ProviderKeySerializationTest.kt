package me.rerere.ai.provider

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

class ProviderKeySerializationTest {
    private val json = Json { encodeDefaults = true }

    @Test
    fun keepsPerKeyProtocolAndLimits() {
        val setting = ProviderSetting.OpenAI(
            id = Uuid.parse("3de58b04-7ac6-4f25-8880-2e2638aeb1d6"),
            name = "STA1N API",
            baseUrl = "https://sta1n.ai/v1",
            keyEntries = listOf(
                ProviderKeyEntry(
                    id = Uuid.parse("11111111-1111-1111-1111-111111111111"),
                    key = "sk-chat",
                    protocol = ProviderProtocol.OPENAI_CHAT,
                    maxConcurrency = 2,
                    spendLimit = 5.5,
                ),
                ProviderKeyEntry(
                    id = Uuid.parse("22222222-2222-2222-2222-222222222222"),
                    key = "sk-claude",
                    protocol = ProviderProtocol.ANTHROPIC,
                    maxConcurrency = 1,
                    spendLimit = 3.0,
                ),
            ),
        )

        val decoded = json.decodeFromString<ProviderSetting.OpenAI>(json.encodeToString(setting))

        assertEquals(2, decoded.keyEntries.size)
        assertEquals(ProviderProtocol.ANTHROPIC, decoded.keyEntries[1].protocol)
        assertEquals(1, decoded.keyEntries[1].maxConcurrency)
        assertEquals(3.0, decoded.keyEntries[1].spendLimit, 0.0)
    }
}
