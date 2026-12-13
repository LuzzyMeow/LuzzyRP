package me.rerere.rikkahub.data.ai.rtk

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File

@Serializable
data class RtkToolStat(
    val compressions: Int = 0,
    val beforeBytes: Long = 0,
    val afterBytes: Long = 0,
    val savedTokens: Double = 0.0,
)

@Serializable
data class RtkStatsSnapshot(
    val compressions: Int = 0,
    val beforeBytes: Long = 0,
    val afterBytes: Long = 0,
    val savedTokens: Double = 0.0,
    val byTool: Map<String, RtkToolStat> = emptyMap(),
    val byConversation: Map<String, RtkToolStat> = emptyMap(),
)

class RtkStatsStore(context: Context) {
    private val file = File(context.filesDir, "rtk-stats.json")
    private val _stats = MutableStateFlow(load())
    val stats = _stats.asStateFlow()

    fun record(
        tool: String,
        beforeBytes: Int,
        afterBytes: Int,
        savedTokens: Double,
        conversationId: String? = null,
    ) {
        if (beforeBytes <= afterBytes) return
        val current = _stats.value
        val toolStat = current.byTool[tool] ?: RtkToolStat()
        val conversationStat = conversationId
            ?.let { id -> current.byConversation[id] ?: RtkToolStat() }
        val updated = current.copy(
            compressions = current.compressions + 1,
            beforeBytes = current.beforeBytes + beforeBytes,
            afterBytes = current.afterBytes + afterBytes,
            savedTokens = current.savedTokens + savedTokens,
            byTool = current.byTool + (tool to toolStat.copy(
                compressions = toolStat.compressions + 1,
                beforeBytes = toolStat.beforeBytes + beforeBytes,
                afterBytes = toolStat.afterBytes + afterBytes,
                savedTokens = toolStat.savedTokens + savedTokens,
            )),
            byConversation = if (conversationId != null && conversationStat != null) {
                (current.byConversation + (conversationId to conversationStat.copy(
                    compressions = conversationStat.compressions + 1,
                    beforeBytes = conversationStat.beforeBytes + beforeBytes,
                    afterBytes = conversationStat.afterBytes + afterBytes,
                    savedTokens = conversationStat.savedTokens + savedTokens,
                ))).pruneConversations()
            } else {
                current.byConversation
            },
        )
        _stats.value = updated
        persist(updated)
    }

    private fun Map<String, RtkToolStat>.pruneConversations(): Map<String, RtkToolStat> =
        if (size <= MAX_CONVERSATIONS) this
        else entries.sortedByDescending { it.value.savedTokens }
            .take(MAX_CONVERSATIONS)
            .associate { it.key to it.value }

    private fun load(): RtkStatsSnapshot = runCatching {
        if (!file.exists()) return RtkStatsSnapshot()
        JsonInstant.decodeFromString<RtkStatsSnapshot>(file.readText())
    }.getOrDefault(RtkStatsSnapshot())

    private fun persist(snapshot: RtkStatsSnapshot) {
        runCatching {
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(JsonInstant.encodeToString(snapshot))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }
    }

    private companion object {
        const val MAX_CONVERSATIONS = 64
    }
}
