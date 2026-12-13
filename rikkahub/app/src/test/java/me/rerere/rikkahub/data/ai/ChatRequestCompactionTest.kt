package me.rerere.rikkahub.data.ai

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRequestCompactionTest {
    private fun messagesWithLargeToolOutput(): List<UIMessage> {
        val tool = UIMessagePart.Tool(
            toolCallId = "call-1",
            toolName = "workspace_shell",
            input = "{}",
            output = listOf(UIMessagePart.Text("x".repeat(6_000))),
        )
        return buildList {
            repeat(40) { index ->
                add(
                    if (index == 0) UIMessage(role = MessageRole.ASSISTANT, parts = listOf(tool))
                    else UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("message $index")))
                )
            }
        }
    }

    @Test
    fun `roleplay memory keeps the rp hub context untouched`() {
        val messages = messagesWithLargeToolOutput()

        val result = applyWeaveCompaction(messages, AssistantMemoryMode.RP, 200_000, null)

        assertSame(messages, result)
    }

    @Test
    fun `normal memory still masks old tool output`() {
        val messages = messagesWithLargeToolOutput()

        val result = applyWeaveCompaction(messages, AssistantMemoryMode.NORMAL, 200_000, null)

        val text = (result.first().parts.single() as UIMessagePart.Tool)
            .output.filterIsInstance<UIMessagePart.Text>().single().text
        assertTrue(text.contains("[weave-mask"))
    }
}
