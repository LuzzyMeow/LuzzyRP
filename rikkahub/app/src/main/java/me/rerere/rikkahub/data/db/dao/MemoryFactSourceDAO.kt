package me.rerere.rikkahub.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import me.rerere.rikkahub.data.db.entity.MemoryFactSourceEntity

@Dao
interface MemoryFactSourceDAO {
    @Query("SELECT * FROM memory_fact_sources WHERE assistant_id = :assistantId")
    suspend fun getForAssistant(assistantId: String): List<MemoryFactSourceEntity>

    @Query("SELECT * FROM memory_fact_sources WHERE assistant_id = :assistantId AND path = :path")
    suspend fun getForFile(assistantId: String, path: String): List<MemoryFactSourceEntity>

    @Upsert
    suspend fun upsertAll(sources: List<MemoryFactSourceEntity>)

    @Query("DELETE FROM memory_fact_sources WHERE assistant_id = :assistantId AND path = :path AND fact_hash = :factHash")
    suspend fun deleteFact(assistantId: String, path: String, factHash: String)

    @Query("SELECT * FROM memory_fact_sources WHERE assistant_id = :assistantId AND conversation_id = :conversationId")
    suspend fun getForConversation(assistantId: String, conversationId: String): List<MemoryFactSourceEntity>

    @Query("DELETE FROM memory_fact_sources WHERE assistant_id = :assistantId AND conversation_id = :conversationId")
    suspend fun deleteForConversation(assistantId: String, conversationId: String)

    @Query("DELETE FROM memory_fact_sources WHERE assistant_id = :assistantId AND conversation_id = :conversationId AND message_id = :messageId")
    suspend fun deleteForMessage(assistantId: String, conversationId: String, messageId: String)

    @Query("DELETE FROM memory_fact_sources WHERE assistant_id = :assistantId AND path = :path")
    suspend fun deleteForFile(assistantId: String, path: String)

    @Query("DELETE FROM memory_fact_sources WHERE assistant_id = :assistantId")
    suspend fun deleteForAssistant(assistantId: String)
}
