package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.db.dao.MemoryFactSourceDAO
import me.rerere.rikkahub.data.db.entity.MemoryFactSourceEntity

class MemoryFactSourceRepository(private val dao: MemoryFactSourceDAO) {
    suspend fun getForAssistant(assistantId: String) = dao.getForAssistant(assistantId)

    suspend fun getForFile(assistantId: String, path: String) = dao.getForFile(assistantId, path)

    suspend fun getForConversation(assistantId: String, conversationId: String) =
        dao.getForConversation(assistantId, conversationId)

    suspend fun upsertAll(sources: List<MemoryFactSourceEntity>) {
        if (sources.isNotEmpty()) dao.upsertAll(sources)
    }

    suspend fun deleteFact(assistantId: String, path: String, factHash: String) =
        dao.deleteFact(assistantId, path, factHash)

    suspend fun deleteForConversation(assistantId: String, conversationId: String) =
        dao.deleteForConversation(assistantId, conversationId)

    suspend fun deleteForMessage(assistantId: String, conversationId: String, messageId: String) =
        dao.deleteForMessage(assistantId, conversationId, messageId)

    suspend fun deleteForFile(assistantId: String, path: String) = dao.deleteForFile(assistantId, path)

    suspend fun deleteForAssistant(assistantId: String) = dao.deleteForAssistant(assistantId)
}
