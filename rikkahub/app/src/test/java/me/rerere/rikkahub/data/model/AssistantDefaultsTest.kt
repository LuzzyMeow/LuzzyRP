package me.rerere.rikkahub.data.model

import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantDefaultsTest {
    @Test
    fun rpCardDefaultsEnableRpToolsAndPresetsWithoutSkillsOrQuickMessages() {
        assertTrue(Assistant().useAssistantAvatar)

        val assistant = Assistant(
            localTools = listOf(LocalToolOption.TimeInfo),
            quickMessageIds = setOf(kotlin.uuid.Uuid.random()),
            enabledSkills = setOf("skill-a"),
        ).withRpCardDefaults()

        assertTrue(LocalToolOption.TimeInfo in assistant.localTools)
        assertTrue(LocalToolOption.RpGrep in assistant.localTools)
        assertTrue(LocalToolOption.RpRandom in assistant.localTools)
        assertTrue(assistant.modeInjectionIds.containsAll(LuzzyRpPresets.allIds))
        assertTrue(LuzzyExtraPresets.luzzyId in assistant.modeInjectionIds)
        assertTrue(assistant.quickMessageIds.isEmpty())
        assertTrue(assistant.enabledSkills.isEmpty())
        assertEquals(1, assistant.rpToolsDefaultVersion)
        assertEquals(1, assistant.luzzyPresetVersion)
        assertTrue(assistant.enableWebSearch)
        assertFalse(assistant.useGlobalMemory)
    }

    @Test
    fun refreshingExistingCardPreservesUserWebSearchChoice() {
        val assistant = Assistant(enableWebSearch = false)
            .withRpCardDefaults(clearUserFeatures = false)

        assertFalse(assistant.enableWebSearch)
    }
}
