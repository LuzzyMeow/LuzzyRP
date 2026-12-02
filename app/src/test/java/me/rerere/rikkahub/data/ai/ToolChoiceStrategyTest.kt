package me.rerere.rikkahub.data.ai

import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.ToolChoiceMode
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Assistant
import org.junit.Assert.assertEquals
import org.junit.Test

class ToolChoiceStrategyTest {
    private val assistant = Assistant(toolCallStrategy = ToolChoiceMode.REQUIRED)

    @Test
    fun forcesToolsOnFirstStepOfEveryTurn() {
        val messages = listOf(
            UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("first"))),
            UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(toolCall("old")),
            ),
            UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("second"))),
        )

        assertEquals(ToolChoiceMode.REQUIRED, resolveToolChoice(assistant, messages))
    }

    @Test
    fun resumesAdaptiveAfterCurrentTurnAlreadyCalledTools() {
        val messages = listOf(
            UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("request"))),
            UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(toolCall("current")),
            ),
        )

        assertEquals(ToolChoiceMode.AUTO, resolveToolChoice(assistant, messages))
    }

    @Test
    fun helperRequestsNeverForceTools() {
        val messages = listOf(
            UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("summary"))),
        )

        assertEquals(
            ToolChoiceMode.AUTO,
            resolveToolChoice(assistant, messages, applyStrategy = false),
        )
    }

    private fun toolCall(id: String) = UIMessagePart.Tool(
        toolCallId = id,
        toolName = "rp_grep",
        input = "{}",
    )
}
