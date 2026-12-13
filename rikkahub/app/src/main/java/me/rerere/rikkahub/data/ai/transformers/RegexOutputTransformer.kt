package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.uiscript.activeUiScriptsOf
import me.rerere.rikkahub.data.ai.uiscript.applyUiScriptRules
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.UiScriptRegexType
import me.rerere.rikkahub.data.model.replaceRegexes
import org.koin.core.component.KoinComponent

object RegexOutputTransformer : OutputMessageTransformer, KoinComponent {
    override suspend fun visualTransform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val assistant = ctx.assistant
        val scripts = ctx.settings.activeUiScriptsOf(assistant)
        if (assistant.regexes.isEmpty() && scripts.isEmpty()) return messages
        return messages.map { message ->
            val scope = when (message.role) {
                MessageRole.ASSISTANT -> AssistantAffectScope.ASSISTANT
                else -> return@map message // Skip non-assistant messages
            }
            message.copy(
                parts = message.parts.map { part ->
                    when (part) {
                        is UIMessagePart.Text -> {
                            part.copy(
                                text = part.text
                                    .replaceRegexes(assistant, scope, visual = false)
                                    .applyUiScriptRules(scripts, UiScriptRegexType.EDIT_PROCESS)
                                    .applyUiScriptRules(scripts, UiScriptRegexType.EDIT_OUTPUT)
                            )
                        }

                        is UIMessagePart.Reasoning -> {
                            part.copy(
                                reasoning = part.reasoning
                                    .replaceRegexes(assistant, scope, visual = false)
                                    .applyUiScriptRules(scripts, UiScriptRegexType.EDIT_OUTPUT)
                            )
                        }

                        else -> part
                    }
                }
            )
        }
    }
}
