package me.rerere.rikkahub.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "import_batch")
data class ImportBatchEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo("source")
    val source: String,
    @ColumnInfo("fingerprint")
    val fingerprint: String,
    @ColumnInfo("imported_at")
    val importedAt: Long,
    @ColumnInfo("summary")
    val summary: String,
)
