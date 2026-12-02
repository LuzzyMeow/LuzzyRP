package com.luzzymeow.luzzyrp.web

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Binder
import androidx.annotation.Keep
import java.io.File
import java.io.FileNotFoundException

/**
 * 只读快照接口：LuzzyRi 直接读取，不需要“所有文件访问”。
 * 只暴露 RP-Hub 自动生成的交接文件，不开放 WebView 私有数据。
 */
@Keep
class MigrationSnapshotProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        requireTrustedCaller()
        val columns = projection ?: arrayOf(COLUMN_NAME, COLUMN_SIZE, COLUMN_LAST_MODIFIED)
        val cursor = MatrixCursor(columns)
        val file = snapshotFile() ?: return cursor
        cursor.newRow().apply {
            columns.forEach { column ->
                when (column) {
                    COLUMN_NAME -> add(COLUMN_NAME, file.name)
                    COLUMN_SIZE -> add(COLUMN_SIZE, file.length())
                    COLUMN_LAST_MODIFIED -> add(COLUMN_LAST_MODIFIED, file.lastModified())
                }
            }
        }
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        requireTrustedCaller()
        require(mode == "r") { "read_only" }
        val file = snapshotFile() ?: throw FileNotFoundException("snapshot_missing")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "application/json"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun snapshotFile(): File? {
        val context = context ?: return null
        val directory = context.getExternalFilesDir(null) ?: return null
        return File(File(directory, "LuzzyRP"), "luzzyrp_snapshot.json").takeIf { it.isFile }
    }

    private fun requireTrustedCaller() {
        val context = context ?: error("no_context")
        val packages = context.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
        val allowed = packages.any { it == TRUSTED_PACKAGE || it == "$TRUSTED_PACKAGE.debug" }
        if (!allowed) throw SecurityException("untrusted_caller:${packages.joinToString()}")
    }

    private companion object {
        const val TRUSTED_PACKAGE = "com.luzzymeow.luzzyrp.rikkahub"
        const val COLUMN_NAME = "name"
        const val COLUMN_SIZE = "size"
        const val COLUMN_LAST_MODIFIED = "last_modified"
    }
}
