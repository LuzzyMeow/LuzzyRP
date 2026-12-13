package me.rerere.rikkahub.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "memory_fact_sources",
    primaryKeys = ["assistant_id", "path", "fact_hash", "conversation_id", "message_id"],
    indices = [Index("conversation_id"), Index("assistant_id", "path")],
)
data class MemoryFactSourceEntity(
    @ColumnInfo("assistant_id") val assistantId: String,
    @ColumnInfo("path") val path: String,
    @ColumnInfo("fact_hash") val factHash: String,
    @ColumnInfo("fact_text") val factText: String,
    @ColumnInfo("conversation_id") val conversationId: String,
    @ColumnInfo("node_id") val nodeId: String,
    @ColumnInfo("message_id") val messageId: String,
    @ColumnInfo("source_text_hash") val sourceTextHash: String,
)
