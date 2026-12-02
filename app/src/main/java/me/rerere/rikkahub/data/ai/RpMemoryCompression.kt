package me.rerere.rikkahub.data.ai

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.RpMemoryCompressionStats
import me.rerere.rikkahub.data.model.RpMemoryEntry
import kotlin.math.roundToInt

fun computeRpMemoryCompression(
    messages: List<UIMessage>,
    entries: List<RpMemoryEntry>,
    keepFloors: Int,
): RpMemoryCompressionStats {
    val bodyMessages = messages.filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
    val originalChars = bodyMessages.sumOf { it.toText().length }
    val compacted = compactRpMemoryMessages(messages, keepFloors, entries)
    val compressedChars = compacted
        .filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
        .sumOf { it.toText().length }
    val savedChars = (originalChars - compressedChars).coerceAtLeast(0)
    val rate = if (bodyMessages.size <= keepFloors) {
        null
    } else if (originalChars > 0) {
        (savedChars * 100f / originalChars).roundToInt().coerceIn(0, 100)
    } else {
        0
    }
    return RpMemoryCompressionStats(
        originalChars = originalChars,
        compressedChars = compressedChars.coerceAtMost(originalChars),
        savedChars = savedChars,
        compressionRate = rate,
        originalTokens = originalChars / 2,
        compressedTokens = compressedChars.coerceAtMost(originalChars) / 2,
        messageCount = bodyMessages.size,
        keepFloors = keepFloors,
    )
}
