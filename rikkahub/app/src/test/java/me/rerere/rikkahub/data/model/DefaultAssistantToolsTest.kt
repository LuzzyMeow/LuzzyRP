package me.rerere.rikkahub.data.model

import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.normalized
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.*
import org.junit.Test

class DefaultAssistantToolsTest {
    @Test
    fun `Luxi defaults and normalization always enable bilibili even before assets are ready`() {
        assertTrue(LocalToolOption.BilibiliVideo in DefaultAssistant.defaults().localTools)
        val source = DefaultAssistant.defaults().copy(localTools = emptyList())
        val restored = Settings(assistants = listOf(source)).normalized(false).assistants.single()
        assertTrue(LocalToolOption.BilibiliVideo in restored.localTools)
        assertTrue(LocalToolOption.BilibiliVideo in source.effectiveLocalTools)
    }

    @Test
    fun `other assistants preserve both switch states across serialization and normalization`() {
        for (enabled in listOf(false, true)) {
            val source = Assistant(isBuiltIn = true, localTools = if (enabled) listOf(LocalToolOption.BilibiliVideo) else emptyList())
            val settings = Settings(assistants = listOf(source))
            val restored = JsonInstant.decodeFromString<Settings>(JsonInstant.encodeToString(settings)).normalized(false)
            assertEquals(enabled, LocalToolOption.BilibiliVideo in restored.assistants.single().localTools)
            assertEquals(enabled, LocalToolOption.BilibiliVideo in source.effectiveLocalTools)
        }
    }
}
