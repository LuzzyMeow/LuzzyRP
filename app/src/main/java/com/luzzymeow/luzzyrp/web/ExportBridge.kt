package com.luzzymeow.luzzyrp.web

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import androidx.annotation.Keep
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File

@Keep
class ExportBridge(private val context: Context) {

    @Keep
    @JavascriptInterface
    fun saveBase64(fileName: String, mimeType: String, base64Data: String): String {
        return try {
            val safeName = sanitizeFileName(fileName)
            val safeMime = sanitizeMimeType(mimeType)
            val bytes = Base64.decode(base64Data, Base64.DEFAULT)
            require(bytes.size <= MAX_EXPORT_BYTES) { "file_too_large" }
            require(bytes.isNotEmpty()) { "empty_export" }
            val saved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToMediaStore(safeName, safeMime, bytes)
            } else {
                saveToLegacyStorage(safeName, bytes)
            }
            JSONObject()
                .put("ok", true)
                .put("displayName", saved.first)
                .put("path", saved.second)
                .toString()
        } catch (error: Exception) {
            JSONObject()
                .put("ok", false)
                .put("error", error.message ?: "export_failed")
                .toString()
        }
    }

    private fun saveToMediaStore(fileName: String, mimeType: String, bytes: ByteArray): Pair<String, String> {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOWNLOADS}/$EXPORT_FOLDER"
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: error("cannot_create_download")
        try {
            resolver.openOutputStream(uri)?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: error("cannot_open_download")
            val publish = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            check(resolver.update(uri, publish, null, null) > 0) { "cannot_publish_download" }
            val stored = resolver.query(
                uri,
                arrayOf(MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                cursor.getString(0) to cursor.getLong(1)
            } ?: error("download_not_visible")
            check(stored.second == bytes.size.toLong()) { "download_size_mismatch" }
            return stored.first to "${Environment.DIRECTORY_DOWNLOADS}/$EXPORT_FOLDER/${stored.first}"
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    @Suppress("DEPRECATION")
    private fun saveToLegacyStorage(fileName: String, bytes: ByteArray): Pair<String, String> {
        val publicDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            EXPORT_FOLDER
        )
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        val directory = if (hasPermission) {
            publicDir
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), EXPORT_FOLDER)
        }
        check(directory.isDirectory || directory.mkdirs()) { "cannot_create_download_dir" }
        val target = uniqueFile(directory, fileName)
        target.writeBytes(bytes)
        check(target.length() == bytes.size.toLong()) { "download_size_mismatch" }
        return target.name to target.absolutePath
    }

    private fun uniqueFile(directory: File, fileName: String): File {
        val candidate = File(directory, fileName)
        if (!candidate.exists()) return candidate
        val stem = fileName.substringBeforeLast('.', fileName)
        val suffix = fileName.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var index = 1
        while (true) {
            val next = File(directory, "$stem ($index)$suffix")
            if (!next.exists()) return next
            index++
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .filter { !it.isISOControl() }
            .replace("..", "_")
            .trim()
            .take(MAX_FILE_NAME_LENGTH)
        return base.ifBlank { "luzzyrp_export.bin" }
    }

    private fun sanitizeMimeType(raw: String): String {
        val value = raw.trim().take(MAX_MIME_LENGTH)
        return value.takeIf { it.matches(MIME_PATTERN) } ?: "application/octet-stream"
    }

    private companion object {
        const val EXPORT_FOLDER = "LuzzyRP"
        const val MAX_EXPORT_BYTES = 128 * 1024 * 1024
        const val MAX_FILE_NAME_LENGTH = 160
        const val MAX_MIME_LENGTH = 128
        val MIME_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9!#$&^_.+-]*/[A-Za-z0-9][A-Za-z0-9!#$&^_.+-]*$")
    }
}
