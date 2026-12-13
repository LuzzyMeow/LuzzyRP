package me.rerere.rikkahub.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import me.rerere.rikkahub.data.db.entity.MemoryEmbeddingEntity

@Dao
interface MemoryEmbeddingDAO {
    @Query("SELECT * FROM memory_embeddings WHERE memory_id = :memoryId")
    suspend fun getForMemory(memoryId: String): List<MemoryEmbeddingEntity>

    @Upsert
    suspend fun upsertAll(embeddings: List<MemoryEmbeddingEntity>)

    @Query("DELETE FROM memory_embeddings WHERE memory_id = :memoryId AND path = :path")
    suspend fun delete(memoryId: String, path: String)

    @Query("DELETE FROM memory_embeddings WHERE memory_id = :memoryId")
    suspend fun deleteForMemory(memoryId: String)
}
