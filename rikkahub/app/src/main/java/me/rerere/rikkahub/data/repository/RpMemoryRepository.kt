package me.rerere.rikkahub.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.rerere.rikkahub.data.db.dao.RpMemoryDAO
import me.rerere.rikkahub.data.db.entity.RpMemoryEntity
import me.rerere.rikkahub.data.model.RpMemoryEntry
import me.rerere.rikkahub.data.model.RpMemoryStats
import me.rerere.rikkahub.utils.JsonInstant

class RpMemoryRepository(
    private val dao: RpMemoryDAO,
) {
    fun observeCountsByAssistant(): Flow<Map<String, Int>> =
        dao.observeCountsByAssistant().map { counts ->
            counts.associate { it.assistantId to it.count }
        }

    fun observeAll(): Flow<List<RpMemoryEntry>> =
        dao.observeAll().map { entities -> entities.mapNotNull(::decode) }

    fun observeForConversation(conversationId: String): Flow<List<RpMemoryEntry>> =
        dao.observeForConversation(conversationId).map { entities -> entities.mapNotNull(::decode) }

    suspend fun getForConversation(conversationId: String): List<RpMemoryEntry> =
        dao.getForConversation(conversationId).mapNotNull(::decode)

    suspend fun getAll(): List<RpMemoryEntry> =
        dao.getAll().mapNotNull(::decode)

    suspend fun getById(id: String): RpMemoryEntry? =
        dao.getById(id)?.let(::decode)

    suspend fun upsert(entry: RpMemoryEntry) {
        dao.upsert(encode(entry))
    }

    suspend fun upsertAll(entries: List<RpMemoryEntry>) {
        if (entries.isNotEmpty()) dao.upsertAll(entries.map(::encode))
    }

    suspend fun delete(id: String) {
        dao.deleteById(id)
    }

    suspend fun deleteForConversation(conversationId: String) {
        dao.deleteForConversation(conversationId)
    }

    suspend fun deleteForAssistant(assistantId: String) {
        dao.deleteForAssistant(assistantId)
    }

    suspend fun clearAll() {
        dao.deleteAll()
    }

    private fun encode(entry: RpMemoryEntry): RpMemoryEntity = RpMemoryEntity(
        id = entry.id,
        assistantId = entry.assistantId,
        conversationId = entry.conversationId,
        sortTurn = entry.turnStart,
        payload = JsonInstant.encodeToString(entry),
        updatedAt = entry.updatedAt,
    )

    private fun decode(entity: RpMemoryEntity): RpMemoryEntry? = runCatching {
        JsonInstant.decodeFromString<RpMemoryEntry>(entity.payload)
    }.getOrNull()
}

fun List<RpMemoryEntry>.rpMemoryStats(): RpMemoryStats = RpMemoryStats(
    total = size,
    base = count { !it.secondaryCompressed },
    secondary = count { it.secondaryCompressed },
    embedded = count { !it.secondaryCompressed && it.embeddingQ != null },
)
