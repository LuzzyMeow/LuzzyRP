package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.uiscript.activeUiScriptsOf
import me.rerere.rikkahub.data.ai.uiscript.applyUiScriptRules
import me.rerere.rikkahub.data.model.UiScriptRegexType

/** 发送前把 UI 脚本的 editinput 正则作用到用户消息 */
object RegexInputTransformer : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val scripts = ctx.settings.activeUiScriptsOf(ctx.assistant)
        if (scripts.isEmpty()) return messages
        return messages.map { message ->
            if (message.role != MessageRole.USER) return@map message
            message.copy(
                parts = message.parts.map { part ->
                    if (part is UIMessagePart.Text) {
                        part.copy(
                            text = part.text.applyUiScriptRules(scripts, UiScriptRegexType.EDIT_INPUT)
                        )
                    } else {
                        part
                    }
                }
            )
        }
    }
}
