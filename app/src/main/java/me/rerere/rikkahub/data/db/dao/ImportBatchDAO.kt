package me.rerere.rikkahub.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import me.rerere.rikkahub.data.db.entity.ImportBatchEntity

@Dao
interface ImportBatchDAO {
    @Query("SELECT * FROM import_batch WHERE fingerprint = :fingerprint AND source = :source LIMIT 1")
    suspend fun find(source: String, fingerprint: String): ImportBatchEntity?

    @Query("SELECT * FROM import_batch ORDER BY imported_at DESC")
    suspend fun getAll(): List<ImportBatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(batch: ImportBatchEntity)
}
