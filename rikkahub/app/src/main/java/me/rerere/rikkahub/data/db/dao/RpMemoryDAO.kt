package me.rerere.rikkahub.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import me.rerere.rikkahub.data.db.entity.RpMemoryEntity

data class AssistantMemoryCount(
    val assistantId: String,
    val count: Int,
)

@Dao
interface RpMemoryDAO {
    @Query("SELECT * FROM rp_memory_entries WHERE conversation_id = :conversationId ORDER BY sort_turn, updated_at")
    suspend fun getForConversation(conversationId: String): List<RpMemoryEntity>

    @Query("SELECT * FROM rp_memory_entries WHERE conversation_id = :conversationId ORDER BY sort_turn, updated_at")
    fun observeForConversation(conversationId: String): Flow<List<RpMemoryEntity>>

    @Query("SELECT assistant_id AS assistantId, COUNT(*) AS count FROM rp_memory_entries GROUP BY assistant_id")
    fun observeCountsByAssistant(): Flow<List<AssistantMemoryCount>>

    @Query("SELECT * FROM rp_memory_entries ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<RpMemoryEntity>>

    @Query("SELECT * FROM rp_memory_entries ORDER BY updated_at DESC")
    suspend fun getAll(): List<RpMemoryEntity>

    @Query("SELECT * FROM rp_memory_entries WHERE id = :id")
    suspend fun getById(id: String): RpMemoryEntity?

    @Upsert
    suspend fun upsert(entity: RpMemoryEntity)

    @Upsert
    suspend fun upsertAll(entities: List<RpMemoryEntity>)

    @Query("DELETE FROM rp_memory_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM rp_memory_entries WHERE conversation_id = :conversationId")
    suspend fun deleteForConversation(conversationId: String)

    @Query("DELETE FROM rp_memory_entries WHERE assistant_id = :assistantId")
    suspend fun deleteForAssistant(assistantId: String)

    @Query("DELETE FROM rp_memory_entries")
    suspend fun deleteAll()
}
