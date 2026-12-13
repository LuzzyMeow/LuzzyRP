package me.rerere.rikkahub.data.model

import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.ai.tools.local.ALL_LOCAL_TOOL_OPTIONS
import me.rerere.rikkahub.data.ai.tools.local.CRAFT_TOOL_OPTIONS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryModeLockTest {
    @Test
    fun `chosen mode cannot be switched afterwards`() {
        val stored = Assistant(memoryMode = AssistantMemoryMode.RP, memoryModeChosen = true)
        val requested = stored.copy(memoryMode = AssistantMemoryMode.NORMAL)

        assertEquals(AssistantMemoryMode.RP, stored.withLockedMemoryMode(requested).memoryMode)
    }

    @Test
    fun `built-in assistant keeps its fixed mode`() {
        val stored = Assistant(memoryMode = AssistantMemoryMode.NORMAL, isBuiltIn = true)
        val requested = stored.copy(memoryMode = AssistantMemoryMode.RP)

        assertEquals(AssistantMemoryMode.NORMAL, stored.withLockedMemoryMode(requested).memoryMode)
    }

    @Test
    fun `assistant that has not chosen yet may still be set`() {
        val stored = Assistant(memoryMode = AssistantMemoryMode.RP)
        val requested = stored.copy(memoryMode = AssistantMemoryMode.NORMAL, memoryModeChosen = true)

        assertEquals(AssistantMemoryMode.NORMAL, stored.withLockedMemoryMode(requested).memoryMode)
    }

    @Test
    fun `built-in assistant is forced to normal memory and all local tools`() {
        val source = Assistant(memoryMode = AssistantMemoryMode.RP, localTools = emptyList())
        val applied = DefaultAssistant.applyFixed(source, null)

        assertEquals(source.id, applied.id)
        assertTrue(applied.isBuiltIn)
        assertEquals(AssistantMemoryMode.NORMAL, applied.memoryMode)
        assertEquals(ALL_LOCAL_TOOL_OPTIONS + CRAFT_TOOL_OPTIONS, applied.localTools)
        assertTrue(applied.enableWebSearch)
    }
}
