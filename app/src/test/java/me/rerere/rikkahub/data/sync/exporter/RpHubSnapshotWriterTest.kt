package me.rerere.rikkahub.data.sync.exporter

import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.sync.importer.RpHubSnapshotReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class RpHubSnapshotWriterTest {
    private val json = Json

    @Test
    fun writesSnapshotReadableByRpHubReader() {
        val assistantId = Uuid.random()
        val lorebookId = Uuid.random()
        val assistant = Assistant(
            id = assistantId,
            name = "Milian",
            systemPrompt = "desc",
            lorebookIds = setOf(lorebookId),
        )
        val lorebook = Lorebook(
            id = lorebookId,
            name = "world",
            entries = listOf(
                PromptInjection.RegexInjection(
                    id = Uuid.random(),
                    name = "세계관",
                    content = "world content",
                    priority = 2,
                    keywords = listOf("세계"),
                    constantActive = true,
                )
            ),
        )
        val conversation = Conversation(
            id = Uuid.random(),
            assistantId = assistantId,
            title = "chat",
            lorebookIds = setOf(lorebookId),
            messageNodes = listOf(
                MessageNode(
                    id = Uuid.random(),
                    messages = listOf(
                        UIMessage(
                            role = MessageRole.USER,
                            parts = listOf(UIMessagePart.Text("hello")),
                        )
                    ),
                )
            ),
        )
        val settings = Settings(
            assistants = listOf(assistant),
            lorebooks = listOf(lorebook),
        )
        val raw = RpHubSnapshotWriter.build(
            json = json,
            settings = settings,
            conversationsByAssistant = mapOf(assistantId.toString() to listOf(conversation)),
            memoriesByConversation = emptyMap(),
        )

        val root = json.parseToJsonElement(raw)
        assertTrue(RpHubSnapshotReader.matches(root))
        val snapshot = RpHubSnapshotReader.read(root)
        val character = snapshot.characters.single()
        assertEquals("Milian", character.name)
        assertEquals(1, character.worldInfo.size)
        assertTrue(character.worldInfo.single().constant)
        assertEquals(1, character.chats.size)
        assertEquals("hello", character.chats.single().messages.single().content)
    }
}
