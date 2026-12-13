package me.rerere.rikkahub.ui.components.message

import androidx.compose.ui.util.fastForEachIndexed
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.splitCotText

internal const val CHART_DISPLAY_TOOL_NAME = "chart_display"

/**
 * 思考步骤类型，用于分组 Reasoning、客户端 Tool、ServerTool 和 Notice
 */
sealed interface ThinkingStep {
    data class ReasoningStep(
        val reasoning: UIMessagePart.Reasoning,
    ) : ThinkingStep

    data class ToolStep(
        val tool: UIMessagePart.Tool,
    ) : ThinkingStep

    data class ServerToolStep(
        val tool: UIMessagePart.ServerTool,
    ) : ThinkingStep

    data class NoticeStep(
        val notice: UIMessagePart.Notice,
    ) : ThinkingStep
}

/**
 * 消息部分块类型，用于保持渲染顺序
 */
sealed interface MessagePartBlock {
    data class ThinkingBlock(val steps: List<ThinkingStep>) : MessagePartBlock
    data class ContentBlock(val part: UIMessagePart, val index: Int) : MessagePartBlock

    /** 成功执行的 chart_display 工具调用, 在正文中以图表卡片展示 */
    data class ChartBlock(val tool: UIMessagePart.Tool, val index: Int) : MessagePartBlock

    /** 一条消息里连续的多张图片，横向排列 */
    data class ImageGroupBlock(val images: List<UIMessagePart.Image>, val index: Int) : MessagePartBlock
}

/**
 * 将 parts 分组成 ThinkingBlock 和 ContentBlock
 * 连续的 Reasoning、客户端 Tool、ServerTool 和 Notice 会被分组到一个 ThinkingBlock 中
 * 成功执行的 chart_display 原地替换为 ChartBlock (会切断所在的 ThinkingBlock);
 * 生成中或失败的调用仍作为普通 ToolStep 展示
 */
fun List<UIMessagePart>.groupMessageParts(): List<MessagePartBlock> {
    val result = mutableListOf<MessagePartBlock>()
    var currentThinkingSteps = mutableListOf<ThinkingStep>()

    fun flushThinkingSteps() {
        if (currentThinkingSteps.isNotEmpty()) {
            result.add(MessagePartBlock.ThinkingBlock(currentThinkingSteps.toList()))
            currentThinkingSteps = mutableListOf()
        }
    }

    this.fastForEachIndexed { index, part ->
        when (part) {
            is UIMessagePart.Reasoning -> {
                currentThinkingSteps.add(ThinkingStep.ReasoningStep(part))
            }

            is UIMessagePart.Tool -> {
                if (part.isSuccessfulChartDisplay()) {
                    flushThinkingSteps()
                    result.add(MessagePartBlock.ChartBlock(part, index))
                } else {
                    currentThinkingSteps.add(ThinkingStep.ToolStep(part))
                }
            }

            is UIMessagePart.ServerTool -> {
                currentThinkingSteps.add(ThinkingStep.ServerToolStep(part))
            }

            is UIMessagePart.Notice -> {
                currentThinkingSteps.add(ThinkingStep.NoticeStep(part))
            }

            // 只承载 thoughtSignature 等元数据的空文本不显示，也不打断思考块
            is UIMessagePart.Text if part.text.isEmpty() -> Unit

            else -> {
                flushThinkingSteps()
                result.add(MessagePartBlock.ContentBlock(part, index))
            }
        }
    }
    flushThinkingSteps()
    return result.groupConsecutiveImages()
}

/** 连续多张图片合并成一行；只有一张时保持原来的整块渲染。 */
private fun List<MessagePartBlock>.groupConsecutiveImages(): List<MessagePartBlock> {
    val output = mutableListOf<MessagePartBlock>()
    val images = mutableListOf<UIMessagePart.Image>()
    var startIndex = 0

    fun flushImages() {
        if (images.size >= 2) {
            output.add(MessagePartBlock.ImageGroupBlock(images.toList(), startIndex))
        } else {
            images.forEach { image ->
                output.add(MessagePartBlock.ContentBlock(image, startIndex))
            }
        }
        images.clear()
    }

    forEach { block ->
        if (block is MessagePartBlock.ContentBlock && block.part is UIMessagePart.Image) {
            if (images.isEmpty()) startIndex = block.index
            images.add(block.part)
        } else {
            flushImages()
            output.add(block)
        }
    }
    flushImages()
    return output
}

internal fun normalizeCotMessageParts(parts: List<UIMessagePart>): List<UIMessagePart> {
    val splitTexts = parts.map { part ->
        (part as? UIMessagePart.Text)?.let { splitCotText(it.text) }
    }
    if (splitTexts.none { it?.cot?.isNotBlank() == true }) {
        return if (parts.size == 2 &&
            parts[0] is UIMessagePart.Text &&
            parts[1] is UIMessagePart.Reasoning
        ) {
            listOf(parts[1], parts[0])
        } else {
            parts
        }
    }

    val reasoning = parts.filterIsInstance<UIMessagePart.Reasoning>()
        .joinToString("\n\n") { it.reasoning }
        .ifBlank {
            splitTexts.mapNotNull { it?.cot?.takeIf(String::isNotBlank) }.joinToString("\n\n")
        }
    val content = buildList {
        parts.forEachIndexed { index, part ->
            when (part) {
                is UIMessagePart.Reasoning -> Unit
                is UIMessagePart.Text -> {
                    val main = splitTexts[index]?.main.orEmpty()
                    if (main.isNotBlank()) add(part.copy(text = main))
                }
                else -> add(part)
            }
        }
    }
    return if (reasoning.isBlank()) content else listOf(UIMessagePart.Reasoning(reasoning)) + content
}

private fun UIMessagePart.Tool.isSuccessfulChartDisplay(): Boolean {
    if (toolName != CHART_DISPLAY_TOOL_NAME || !isExecuted) return false
    val outputText = output.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
    val result = runCatching { JsonInstant.parseToJsonElement(outputText) }.getOrNull() as? JsonObject
    return (result?.get("success") as? JsonPrimitive)?.booleanOrNull == true
}
