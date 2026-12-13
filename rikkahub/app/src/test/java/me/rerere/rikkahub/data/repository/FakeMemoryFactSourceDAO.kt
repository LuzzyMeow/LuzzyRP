package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.db.dao.MemoryFactSourceDAO
import me.rerere.rikkahub.data.db.entity.MemoryFactSourceEntity

internal class FakeMemoryFactSourceDAO : MemoryFactSourceDAO {
    private val rows = mutableListOf<MemoryFactSourceEntity>()

    override suspend fun getForAssistant(assistantId: String) = rows.filter { it.assistantId == assistantId }

    override suspend fun getForFile(assistantId: String, path: String) =
        rows.filter { it.assistantId == assistantId && it.path == path }

    override suspend fun getForConversation(assistantId: String, conversationId: String) =
        rows.filter { it.assistantId == assistantId && it.conversationId == conversationId }

    override suspend fun upsertAll(sources: List<MemoryFactSourceEntity>) {
        sources.forEach { source ->
            rows.removeAll {
                it.assistantId == source.assistantId && it.path == source.path &&
                    it.factHash == source.factHash && it.conversationId == source.conversationId &&
                    it.messageId == source.messageId
            }
            rows += source
        }
    }

    override suspend fun deleteFact(assistantId: String, path: String, factHash: String) {
        rows.removeAll { it.assistantId == assistantId && it.path == path && it.factHash == factHash }
    }

    override suspend fun deleteForConversation(assistantId: String, conversationId: String) {
        rows.removeAll { it.assistantId == assistantId && it.conversationId == conversationId }
    }

    override suspend fun deleteForMessage(assistantId: String, conversationId: String, messageId: String) {
        rows.removeAll {
            it.assistantId == assistantId && it.conversationId == conversationId && it.messageId == messageId
        }
    }

    override suspend fun deleteForFile(assistantId: String, path: String) {
        rows.removeAll { it.assistantId == assistantId && it.path == path }
    }

    override suspend fun deleteForAssistant(assistantId: String) {
        rows.removeAll { it.assistantId == assistantId }
    }
}
