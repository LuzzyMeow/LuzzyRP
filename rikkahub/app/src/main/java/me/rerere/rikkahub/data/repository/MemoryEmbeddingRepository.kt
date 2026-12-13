package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.db.dao.MemoryEmbeddingDAO
import me.rerere.rikkahub.data.db.entity.MemoryEmbeddingEntity

class MemoryEmbeddingRepository(
    private val dao: MemoryEmbeddingDAO,
) {
    suspend fun getForMemory(memoryId: String): List<MemoryEmbeddingEntity> =
        dao.getForMemory(memoryId)

    suspend fun upsertAll(embeddings: List<MemoryEmbeddingEntity>) {
        if (embeddings.isNotEmpty()) dao.upsertAll(embeddings)
    }

    suspend fun delete(memoryId: String, path: String) = dao.delete(memoryId, path)

    suspend fun deleteForMemory(memoryId: String) = dao.deleteForMemory(memoryId)
}
