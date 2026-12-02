package com.luzzymeow.luzzyrp.web

import android.content.Context
import android.net.Uri
import android.webkit.JavascriptInterface
import androidx.annotation.Keep
import org.json.JSONObject

/**
 * 只读读取 LuzzyRi 的交接快照，不需要“所有文件访问”。
 */
@Keep
class LuzzyRiSnapshotBridge(private val context: Context) {

    @Keep
    @JavascriptInterface
    fun isAvailable(): Boolean = readSnapshotInfo().contains("\"available\":true")

    @Keep
    @JavascriptInterface
    fun readSnapshot(): String? {
        return AUTHORITIES.firstNotNullOfOrNull { authority ->
            runCatching {
                val uri = Uri.parse("content://$authority/snapshot")
                val available = context.contentResolver.query(uri, arrayOf("size"), null, null, null)
                    ?.use { cursor -> cursor.moveToFirst() && cursor.getLong(0) > 0L }
                    ?: false
                if (!available) return@runCatching null
                context.contentResolver.openInputStream(uri)?.use { input ->
                    input.readBytes().decodeToString()
                }
            }.getOrNull()
        }
    }

    @Keep
    @JavascriptInterface
    fun readSnapshotInfo(): String {
        val info = AUTHORITIES.firstNotNullOfOrNull { authority ->
            runCatching {
                val uri = Uri.parse("content://$authority/snapshot")
                context.contentResolver.query(
                    uri,
                    arrayOf("name", "size", "last_modified"),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    JSONObject()
                        .put("available", true)
                        .put("name", cursor.getString(0))
                        .put("size", cursor.getLong(1))
                        .put("lastModified", cursor.getLong(2))
                        .toString()
                }
            }.getOrNull()
        }
        return info ?: JSONObject().put("available", false).toString()
    }

    private companion object {
        val AUTHORITIES = listOf(
            "com.luzzymeow.luzzyrp.rikkahub.debug.migration",
            "com.luzzymeow.luzzyrp.rikkahub.migration",
        )
    }
}
