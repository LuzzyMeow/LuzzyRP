package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.model.NarrativePerspective

object UserProfileTransformer : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val display = ctx.settings.displaySetting
        val block = buildUserProfileBlock(display)

        val systemIndex = messages.indexOfFirst { it.role == MessageRole.SYSTEM }
        if (systemIndex < 0) {
            return listOf(UIMessage.system(block).copy(isSynthetic = true)) + messages
        }

        val system = messages[systemIndex]
        val text = system.parts
            .filterIsInstance<UIMessagePart.Text>()
            .joinToString("") { it.text }
        val updated = if (text.isBlank()) block else "$text\n\n$block"
        return messages.toMutableList().apply {
            this[systemIndex] = system.copy(
                parts = listOf(UIMessagePart.Text(updated)),
                isSynthetic = true,
            )
        }
    }
}

internal fun buildUserProfileBlock(display: DisplaySetting): String {
    val perspective = when (display.userNarrativePerspective) {
        NarrativePerspective.SECOND_PERSON -> "second person (address the user as \"you\")"
        NarrativePerspective.THIRD_PERSON -> "third person"
    }
    return buildString {
        appendLine("<user_profile>")
        display.userNickname.trim().takeIf { it.isNotEmpty() }?.let { appendLine("Name: $it") }
        appendLine("Narrative perspective: $perspective")
        display.userPreferences.trim().takeIf { it.isNotEmpty() }?.let { appendLine("Preferences: $it") }
        display.userDescription.trim().takeIf { it.isNotEmpty() }?.let { appendLine("Details: $it") }
        append("</user_profile>")
    }
}
