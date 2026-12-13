package me.rerere.rikkahub.data.datastore

import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.model.Assistant
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

class ModelDefaultsTest {
    private val assistant = Assistant()
    private val chatA = Model(modelId = "chat-a", displayName = "Chat A", type = ModelType.CHAT)
    private val chatB = Model(modelId = "chat-b", displayName = "Chat B", type = ModelType.CHAT)
    private val embedding = Model(modelId = "embed", displayName = "Embed", type = ModelType.EMBEDDING)

    private fun settings(
        providers: List<ProviderSetting>,
        chatModelId: Uuid = Uuid.random(),
        fastModelId: Uuid? = null,
        translateModeId: Uuid? = null,
        ocrModelId: Uuid? = null,
    ) = Settings(
        chatModelId = chatModelId,
        fastModelId = fastModelId,
        translateModeId = translateModeId,
        ocrModelId = ocrModelId,
        assistantId = assistant.id,
        assistants = listOf(assistant),
        providers = providers,
    )

    @Test
    fun `chat model falls back to the first model of the first provider`() {
        val settings = settings(
            providers = listOf(
                ProviderSetting.OpenAI(models = listOf(chatA, chatB)),
                ProviderSetting.OpenAI(models = listOf(Model(modelId = "chat-c", type = ModelType.CHAT))),
            ),
        )

        assertEquals(chatA, settings.getGlobalChatModel())
        assertEquals(chatA, settings.getCurrentChatModel())
        assertEquals(chatA.id, settings.resolvedChatModelId)
    }

    @Test
    fun `disabled providers and embedding models are skipped`() {
        val settings = settings(
            providers = listOf(
                ProviderSetting.OpenAI(enabled = false, models = listOf(chatA)),
                ProviderSetting.OpenAI(models = listOf(embedding, chatB)),
            ),
        )

        assertEquals(chatB, settings.getGlobalChatModel())
    }

    @Test
    fun `fast translation and ocr models follow the chat model by default`() {
        val settings = settings(
            providers = listOf(ProviderSetting.OpenAI(models = listOf(chatA, chatB))),
        )

        assertEquals(chatA, settings.getCurrentFastModel())
        assertEquals(chatA, settings.getCurrentTranslationModel())
        assertEquals(chatA, settings.getCurrentOcrModel())
    }

    @Test
    fun `explicit auxiliary model choices win`() {
        val settings = settings(
            providers = listOf(ProviderSetting.OpenAI(models = listOf(chatA, chatB))),
            fastModelId = chatB.id,
        )

        assertEquals(chatB, settings.getCurrentFastModel())
        assertEquals(chatA, settings.getCurrentTranslationModel())
        assertEquals(chatA, settings.getCurrentOcrModel())
    }
}
