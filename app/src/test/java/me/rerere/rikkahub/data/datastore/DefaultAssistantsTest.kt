package me.rerere.rikkahub.data.datastore

import me.rerere.rikkahub.data.model.Assistant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultAssistantsTest {
    @Test
    fun newSettingsDoNotCreateMandatoryAssistants() {
        assertTrue(Settings().assistants.isEmpty())
        assertEquals(Settings().assistantId, DEFAULT_ASSISTANT_ID)
    }

    @Test
    fun legacyBuiltInAssistantsAreDroppedDuringNormalization() {
        val settings = Settings(
            assistants = LEGACY_DEFAULT_ASSISTANT_IDS.map { id -> Assistant(id = id) },
        ).normalized()

        assertTrue(settings.assistants.isEmpty())
    }

    @Test
    fun emptyAssistantListStillProvidesANonPersistentChatFallback() {
        val settings = Settings(assistants = emptyList())

        assertEquals(settings.assistantId, settings.getCurrentAssistant().id)
    }
}
