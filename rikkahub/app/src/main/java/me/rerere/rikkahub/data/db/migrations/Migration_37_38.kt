package me.rerere.rikkahub.data.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val Migration_37_38 = object : Migration(37, 38) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS memory_fact_sources (
                assistant_id TEXT NOT NULL,
                path TEXT NOT NULL,
                fact_hash TEXT NOT NULL,
                fact_text TEXT NOT NULL,
                conversation_id TEXT NOT NULL,
                node_id TEXT NOT NULL,
                message_id TEXT NOT NULL,
                source_text_hash TEXT NOT NULL,
                PRIMARY KEY(assistant_id, path, fact_hash, conversation_id, message_id)
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_fact_sources_conversation_id ON memory_fact_sources(conversation_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_memory_fact_sources_assistant_id_path ON memory_fact_sources(assistant_id, path)")
    }
}
