package me.rerere.rikkahub.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/** 普通模式记忆文件的向量缓存，按角色记忆库与文件路径唯一。 */
@Entity(
    tableName = "memory_embeddings",
    primaryKeys = ["memory_id", "path"],
    indices = [Index("memory_id")],
)
data class MemoryEmbeddingEntity(
    @ColumnInfo("memory_id")
    val memoryId: String,
    @ColumnInfo("path")
    val path: String,
    @ColumnInfo("content_hash")
    val contentHash: String,
    @ColumnInfo("model_id")
    val modelId: String,
    @ColumnInfo("embedding_q")
    val embeddingQ: String,
    @ColumnInfo("embedding_scale")
    val embeddingScale: Float,
    @ColumnInfo("embedding_dims")
    val embeddingDims: Int,
    @ColumnInfo("updated_at")
    val updatedAt: Long,
)
