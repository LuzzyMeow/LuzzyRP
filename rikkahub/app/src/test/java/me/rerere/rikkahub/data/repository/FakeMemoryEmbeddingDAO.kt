package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.db.dao.MemoryEmbeddingDAO
import me.rerere.rikkahub.data.db.entity.MemoryEmbeddingEntity

internal class FakeMemoryEmbeddingDAO : MemoryEmbeddingDAO {
    private val rows = mutableListOf<MemoryEmbeddingEntity>()

    override suspend fun getForMemory(memoryId: String): List<MemoryEmbeddingEntity> =
        rows.filter { it.memoryId == memoryId }

    override suspend fun upsertAll(embeddings: List<MemoryEmbeddingEntity>) {
        val keys = embeddings.map { it.memoryId to it.path }.toSet()
        rows.removeAll { (it.memoryId to it.path) in keys }
        rows += embeddings
    }

    override suspend fun delete(memoryId: String, path: String) {
        rows.removeAll { it.memoryId == memoryId && it.path == path }
    }

    override suspend fun deleteForMemory(memoryId: String) {
        rows.removeAll { it.memoryId == memoryId }
    }
}
