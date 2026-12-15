package me.rerere.ai.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInSearchSupportTest {
    @Test
    fun legacyResponsesWithKeySupportsBuiltInSearch() {
        val setting = ProviderSetting.OpenAI(useResponseApi = true, apiKey = "sk-legacy")
        assertTrue(setting.supportsBuiltInSearch)
    }

    @Test
    fun legacyResponsesWithoutKeyDoesNotSupportBuiltInSearch() {
        val setting = ProviderSetting.OpenAI(useResponseApi = true, apiKey = "")
        assertFalse(setting.supportsBuiltInSearch)
    }

    @Test
    fun enabledResponsesAnthropicGeminiKeysSupportBuiltInSearch() {
        for (protocol in listOf(ProviderProtocol.OPENAI_RESPONSES, ProviderProtocol.ANTHROPIC, ProviderProtocol.GEMINI)) {
            val setting = ProviderSetting.OpenAI(
                keyEntries = listOf(ProviderKeyEntry(key = "sk-key", protocol = protocol)),
            )
            assertTrue("$protocol should support search", setting.supportsBuiltInSearch)
        }
    }

    @Test
    fun chatCompletionsKeyDoesNotSupportBuiltInSearch() {
        val setting = ProviderSetting.OpenAI(
            keyEntries = listOf(ProviderKeyEntry(key = "sk-chat", protocol = ProviderProtocol.OPENAI_CHAT)),
        )
        assertFalse(setting.supportsBuiltInSearch)
    }

    @Test
    fun disabledOrBlankResponsesKeyDoesNotSupportBuiltInSearch() {
        val setting = ProviderSetting.OpenAI(
            keyEntries = listOf(
                ProviderKeyEntry(key = "sk-responses", protocol = ProviderProtocol.OPENAI_RESPONSES, enabled = false),
                ProviderKeyEntry(key = "  ", protocol = ProviderProtocol.OPENAI_RESPONSES),
            ),
        )
        assertFalse(setting.supportsBuiltInSearch)
    }

    @Test
    fun multiKeyChatOnlyDoesNotFallBackToLegacyResponsesFlag() {
        val setting = ProviderSetting.OpenAI(
            useResponseApi = true,
            apiKey = "sk-legacy",
            keyEntries = listOf(ProviderKeyEntry(key = "sk-chat", protocol = ProviderProtocol.OPENAI_CHAT)),
        )
        assertFalse(setting.supportsBuiltInSearch)
    }

    @Test
    fun builtInToolCapabilityMatrixMatchesProtocols() {
        assertFalse(ProviderProtocol.OPENAI_CHAT.supportsBuiltInTool(BuiltInTools.Search))
        assertFalse(ProviderProtocol.OPENAI_CHAT.supportsBuiltInTool(BuiltInTools.UrlContext))
        assertFalse(ProviderProtocol.OPENAI_CHAT.supportsBuiltInTool(BuiltInTools.ImageGeneration))

        assertTrue(ProviderProtocol.OPENAI_RESPONSES.supportsBuiltInTool(BuiltInTools.Search))
        assertFalse(ProviderProtocol.OPENAI_RESPONSES.supportsBuiltInTool(BuiltInTools.UrlContext))
        assertTrue(ProviderProtocol.OPENAI_RESPONSES.supportsBuiltInTool(BuiltInTools.ImageGeneration))

        assertTrue(ProviderProtocol.ANTHROPIC.supportsBuiltInTool(BuiltInTools.Search))
        assertFalse(ProviderProtocol.ANTHROPIC.supportsBuiltInTool(BuiltInTools.UrlContext))
        assertFalse(ProviderProtocol.ANTHROPIC.supportsBuiltInTool(BuiltInTools.ImageGeneration))

        assertTrue(ProviderProtocol.GEMINI.supportsBuiltInTool(BuiltInTools.Search))
        assertTrue(ProviderProtocol.GEMINI.supportsBuiltInTool(BuiltInTools.UrlContext))
        assertFalse(ProviderProtocol.GEMINI.supportsBuiltInTool(BuiltInTools.ImageGeneration))
    }

    @Test
    fun eligibleProtocolsRequireAllRequestedTools() {
        assertEquals(
            setOf(ProviderProtocol.OPENAI_RESPONSES, ProviderProtocol.ANTHROPIC, ProviderProtocol.GEMINI),
            eligibleBuiltInToolProtocols(setOf(BuiltInTools.Search)),
        )
        assertEquals(setOf(ProviderProtocol.GEMINI), eligibleBuiltInToolProtocols(setOf(BuiltInTools.UrlContext)))
        assertEquals(setOf(ProviderProtocol.OPENAI_RESPONSES), eligibleBuiltInToolProtocols(setOf(BuiltInTools.ImageGeneration)))
        assertEquals(setOf(ProviderProtocol.GEMINI), eligibleBuiltInToolProtocols(setOf(BuiltInTools.Search, BuiltInTools.UrlContext)))
        assertEquals(setOf(ProviderProtocol.OPENAI_RESPONSES), eligibleBuiltInToolProtocols(setOf(BuiltInTools.Search, BuiltInTools.ImageGeneration)))
        assertEquals(ProviderProtocol.entries.toSet(), eligibleBuiltInToolProtocols(emptySet()))
    }
}
