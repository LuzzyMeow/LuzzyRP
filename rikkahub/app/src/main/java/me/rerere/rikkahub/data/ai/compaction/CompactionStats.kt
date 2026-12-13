package me.rerere.rikkahub.data.ai.compaction

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File

@Serializable
data class CompactionStatsSnapshot(
    val checkpoints: Int = 0,
    val archivedMessages: Int = 0,
    val sourceChars: Long = 0,
    val summaryChars: Long = 0,
    val maskCount: Int = 0,
    val maskSavedChars: Long = 0,
    val snipCount: Int = 0,
    val snipSavedTokens: Double = 0.0,
)

class CompactionStatsStore(context: Context) {
    private val file = File(context.filesDir, "compaction-stats.json")
    private val _stats = MutableStateFlow(load())
    val stats = _stats.asStateFlow()

    fun recordCheckpoint(messages: Int, sourceChars: Int, summaryChars: Int) {
        val current = _stats.value
        val updated = current.copy(
            checkpoints = current.checkpoints + 1,
            archivedMessages = current.archivedMessages + messages.coerceAtLeast(0),
            sourceChars = current.sourceChars + sourceChars.coerceAtLeast(0),
            summaryChars = current.summaryChars + summaryChars.coerceAtLeast(0),
        )
        _stats.value = updated
        persist(updated)
    }

    fun recordMask(maskedCount: Int, savedChars: Int) {
        if (maskedCount <= 0 && savedChars <= 0) return
        val current = _stats.value
        val updated = current.copy(
            maskCount = current.maskCount + maskedCount.coerceAtLeast(0),
            maskSavedChars = current.maskSavedChars + savedChars.coerceAtLeast(0),
        )
        _stats.value = updated
        persist(updated)
    }

    fun recordSnip(savedTokens: Double) {
        if (savedTokens <= 0.0) return
        val current = _stats.value
        val updated = current.copy(
            snipCount = current.snipCount + 1,
            snipSavedTokens = current.snipSavedTokens + savedTokens.coerceAtLeast(0.0),
        )
        _stats.value = updated
        persist(updated)
    }

    private fun load(): CompactionStatsSnapshot = runCatching {
        if (!file.exists()) return CompactionStatsSnapshot()
        JsonInstant.decodeFromString<CompactionStatsSnapshot>(file.readText())
    }.getOrDefault(CompactionStatsSnapshot())

    private fun persist(snapshot: CompactionStatsSnapshot) {
        runCatching {
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(JsonInstant.encodeToString(snapshot))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }
    }
}
