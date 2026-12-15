package me.rerere.rikkahub.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import java.util.Base64
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.uuid.Uuid

const val RP_MEMORY_EMBEDDING_TOOL_NAME = "rp_memory_embedding"

@Serializable
enum class RpMemoryMode {
    CLASSIC,
    ENHANCED,
}

@Serializable
data class RpMemorySettings(
    val enabled: Boolean = true,
    val mode: RpMemoryMode = RpMemoryMode.ENHANCED,
    val embeddingModelId: Uuid? = null,
    val summaryKeepFloors: Int = 20,
    val classicConcurrency: Int = 5,
)

@Serializable
data class RpMemoryEntry(
    val id: String = Uuid.random().toString(),
    val assistantId: String,
    val conversationId: String,
    val memoryNo: Int,
    val turn: Int,
    val turnStart: Int = turn,
    val turnEnd: Int = turn,
    val summary: String,
    val enabled: Boolean = true,
    val secondaryCompressed: Boolean = false,
    val sourceUserIds: List<String> = emptyList(),
    val sourceAssistantIds: List<String> = emptyList(),
    val sourceMemoryIds: List<String> = emptyList(),
    val sourceUserText: String = "",
    val sourceAssistantText: String = "",
    val summaryModelId: String? = null,
    val embeddingModelId: String? = null,
    val embeddingQ: String? = null,
    val embeddingScale: Float = 0f,
    val embeddingDims: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class RpMemoryTurn(
    val number: Int,
    val user: UIMessage,
    val assistants: List<UIMessage>,
    val startIndex: Int,
    val endIndex: Int,
) {
    val userText: String get() = user.toText().stripRpMemoryCitations().trim()
    val assistantText: String get() =
        assistants.joinToString("\n\n") { it.toText().stripRpMemoryCitations().trim() }.trim()
    val isFinished: Boolean get() = userText.isNotBlank() && assistantText.isNotBlank()
}

data class RpMemoryRecall(
    val entry: RpMemoryEntry,
    val score: Float,
)

internal fun rankRpMemoryRecalls(
    candidates: List<RpMemoryRecall>,
    limit: Int,
    minSimilarity: Float,
): List<RpMemoryRecall> = candidates
    .filter { it.score >= minSimilarity }
    .sortedByDescending { it.score }
    .take(limit)

data class RpMemoryRecallTrace(
    val query: String,
    val modelId: String,
    val modelName: String,
    val candidateCount: Int,
    val recalls: List<RpMemoryRecall>,
    val error: String? = null,
    val durationMs: Long = 0L,
) {
    fun toUiToolPart(): UIMessagePart.Tool {
        val input = buildJsonObject {
            put("query", query)
            put("model", modelName)
            put("model_id", modelId)
            put("candidate_count", candidateCount)
        }
        val output = buildJsonObject {
            error?.let { put("error", it) }
            put("recalled", recalls.size)
            put("duration_ms", durationMs)
            put(
                "results",
                buildJsonArray {
                    recalls.forEach { recall ->
                        add(
                            buildJsonObject {
                                put("memory_no", recall.entry.memoryNo)
                                put("turn_start", recall.entry.turnStart)
                                put("turn_end", recall.entry.turnEnd)
                                put("similarity", (recall.score * 1000f).roundToInt() / 1000f)
                                put("summary", recall.entry.summary)
                                recall.entry.sourceUserText.takeIf { it.isNotBlank() }
                                    ?.let { put("source_user", it) }
                                recall.entry.sourceAssistantText.takeIf { it.isNotBlank() }
                                    ?.let { put("source_assistant", it) }
                            }
                        )
                    }
                },
            )
        }
        return UIMessagePart.Tool(
            toolCallId = "rp-memory-embedding-${Uuid.random()}",
            toolName = RP_MEMORY_EMBEDDING_TOOL_NAME,
            input = input.toString(),
            output = listOf(UIMessagePart.Text(output.toString())),
            approvalState = ToolApprovalState.Auto,
            metadata = buildJsonObject { put("ui_only", true) },
        )
    }
}

data class RpMemoryStats(
    val total: Int = 0,
    val base: Int = 0,
    val secondary: Int = 0,
    val embedded: Int = 0,
)

data class RpMemoryCompressionStats(
    val originalChars: Int = 0,
    val compressedChars: Int = 0,
    val savedChars: Int = 0,
    val compressionRate: Int? = null,
    val originalTokens: Int = 0,
    val compressedTokens: Int = 0,
    val messageCount: Int = 0,
    val keepFloors: Int = 0,
)

data class RpMemoryBackfillProgress(
    val running: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val message: String = "",
)

fun List<UIMessage>.rpMemoryTurns(): List<RpMemoryTurn> {
    val turns = mutableListOf<RpMemoryTurn>()
    var number = 0
    var index = 0
    while (index < size) {
        val message = this[index]
        if (message.role != MessageRole.USER || message.isContextCheckpoint) {
            index++
            continue
        }
        number++
        val start = index
        val assistants = mutableListOf<UIMessage>()
        index++
        while (index < size) {
            val next = this[index]
            if (next.role == MessageRole.USER) break
            if (next.role == MessageRole.ASSISTANT && !next.isContextCheckpoint) assistants.add(next)
            index++
        }
        turns += RpMemoryTurn(
            number = number,
            user = message,
            assistants = assistants,
            startIndex = start,
            endIndex = index - 1,
        )
    }
    return turns
}

fun RpMemorySettings.normalized(): RpMemorySettings = copy(
    summaryKeepFloors = summaryKeepFloors.coerceIn(10, 50).let { if (it % 2 == 0) it else it + 1 },
    classicConcurrency = classicConcurrency.coerceIn(1, 10),
)

fun quantizeEmbedding(embedding: List<Float>): Triple<String, Float, Int>? {
    if (embedding.isEmpty()) return null
    if (embedding.any { !it.isFinite() }) return null
    val maxAbs = embedding.maxOf { abs(it) }
    if (!maxAbs.isFinite() || maxAbs <= 0f) return null
    val bytes = ByteArray(embedding.size) { index ->
        ((embedding[index] / maxAbs) * 127f).roundToInt().coerceIn(-127, 127).toByte()
    }
    return Triple(
        Base64.getEncoder().encodeToString(bytes),
        maxAbs / 127f,
        embedding.size,
    )
}

fun dequantizeEmbedding(entry: RpMemoryEntry): FloatArray {
    val encoded = entry.embeddingQ ?: return FloatArray(0)
    if (entry.embeddingDims <= 0 || !entry.embeddingScale.isFinite() || entry.embeddingScale <= 0f) return FloatArray(0)
    return runCatching {
        val bytes = Base64.getDecoder().decode(encoded)
        if (bytes.size != entry.embeddingDims) return FloatArray(0)
        FloatArray(bytes.size) { index -> bytes[index] * entry.embeddingScale }
            .takeIf { values -> values.all { it.isFinite() } } ?: FloatArray(0)
    }.getOrDefault(FloatArray(0))
}

fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
    if (a.isEmpty() || a.size != b.size) return -1f
    var dot = 0f
    var normA = 0f
    var normB = 0f
    for (index in a.indices) {
        dot += a[index] * b[index]
        normA += a[index] * a[index]
        normB += b[index] * b[index]
    }
    return if (normA > 0f && normB > 0f) dot / sqrt(normA * normB) else -1f
}

fun buildSummaryEmbeddingText(sourceUserText: String, summary: String): String =
    "用户原输入：\n$sourceUserText\n\n本轮总结：\n$summary"

private val RP_MEMORY_CITATION_REGEX = Regex("""[\[［]M(\d{1,6})[\]］]""")

fun String.stripRpMemoryCitations(): String = replace(RP_MEMORY_CITATION_REGEX, "")

fun UIMessagePart.Tool.isUiOnlyMemoryEmbedding(): Boolean =
    toolName == RP_MEMORY_EMBEDDING_TOOL_NAME

fun UIMessage.withoutUiOnlyMemoryEmbedding(): UIMessage {
    if (parts.none { it is UIMessagePart.Tool && it.isUiOnlyMemoryEmbedding() }) return this
    return copy(parts = parts.filterNot { it is UIMessagePart.Tool && it.isUiOnlyMemoryEmbedding() })
}

fun UIMessage.withUiOnlyMemoryEmbedding(tool: UIMessagePart.Tool): UIMessage {
    if (parts.any { it is UIMessagePart.Tool && it.isUiOnlyMemoryEmbedding() }) return this
    return copy(parts = listOf(tool) + parts)
}

fun List<RpMemoryEntry>.invalidatedFromTurn(turn: Int): List<RpMemoryEntry> {
    if (turn <= 0) return emptyList()
    val affectedBaseIds = filter { !it.secondaryCompressed && it.turn >= turn }
        .mapTo(hashSetOf()) { it.id }
    return filter { entry ->
        if (entry.secondaryCompressed) {
            entry.turnEnd >= turn || entry.sourceMemoryIds.any(affectedBaseIds::contains)
        } else {
            entry.id in affectedBaseIds
        }
    }
}
