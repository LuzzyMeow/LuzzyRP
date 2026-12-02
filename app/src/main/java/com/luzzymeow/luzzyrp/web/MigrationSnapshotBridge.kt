package com.luzzymeow.luzzyrp.web

import android.content.Context
import android.os.Environment
import android.webkit.JavascriptInterface
import androidx.annotation.Keep
import org.json.JSONObject
import java.io.File

/**
 * 把 RP-Hub 的完整数据写成 LuzzyRi 可扫描的交接文件。
 * 写外部私有目录不需要存储权限，LuzzyRi 读取时走同一路径。
 */
@Keep
class MigrationSnapshotBridge(private val context: Context) {

    @Keep
    @JavascriptInterface
    fun writeSnapshot(json: String): String {
        return try {
            require(json.length <= MAX_SNAPSHOT_CHARS) { "snapshot_too_large" }
            val directory = snapshotDirectory()
            check(directory.isDirectory || directory.mkdirs()) { "cannot_create_snapshot_dir" }
            val target = File(directory, SNAPSHOT_FILE)
            val staging = File(directory, "$SNAPSHOT_FILE.tmp")
            staging.writeText(json, Charsets.UTF_8)
            check(staging.length() > 0) { "snapshot_empty" }
            if (target.exists() && !target.delete()) error("cannot_replace_snapshot")
            check(staging.renameTo(target)) { "cannot_publish_snapshot" }
            JSONObject()
                .put("ok", true)
                .put("path", target.absolutePath)
                .put("bytes", target.length())
                .toString()
        } catch (error: Exception) {
            JSONObject()
                .put("ok", false)
                .put("error", error.message ?: "snapshot_failed")
                .toString()
        }
    }

    private fun snapshotDirectory(): File {
        val external = context.getExternalFilesDir(null)
        if (external != null) {
            return File(external, "LuzzyRP")
        }
        return File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "LuzzyRP"
        )
    }

    private companion object {
        const val SNAPSHOT_FILE = "luzzyrp_snapshot.json"
        const val MAX_SNAPSHOT_CHARS = 96 * 1024 * 1024
    }
}
