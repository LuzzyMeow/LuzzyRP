package me.rerere.rikkahub.data.sync.exporter

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.runBlocking
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.sync.provider.applyProviderPatch
import me.rerere.rikkahub.data.sync.provider.encodeProvidersForSync
import me.rerere.rikkahub.utils.JsonInstant
import org.koin.core.context.GlobalContext
import java.io.File
import java.io.FileNotFoundException

/**
 * 只读快照接口：LuzzyRP 直接读取，不需要“所有文件访问”。
 */
class LuzzyRiSnapshotProvider : ContentProvider() {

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
        val file = RpHubSnapshotPublisher.snapshotFile(context ?: return cursor) ?: return cursor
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
        val file = RpHubSnapshotPublisher.snapshotFile(context ?: throw FileNotFoundException("snapshot_missing"))
            ?: throw FileNotFoundException("snapshot_missing")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "application/json"

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        requireTrustedCaller()
        val store = GlobalContext.get().get<SettingsStore>()
        return when (method) {
            "get_providers" -> {
                val json = runBlocking {
                    encodeProvidersForSync(JsonInstant, store.awaitLoaded().providers)
                }
                Bundle().apply { putString("json", json) }
            }

            "set_providers" -> {
                val payload = extras?.getString("json") ?: arg
                    ?: return Bundle().apply { putString("error", "missing_payload") }
                runCatching {
                    runBlocking {
                        store.update { settings ->
                            settings.copy(
                                providers = applyProviderPatch(
                                    json = JsonInstant,
                                    current = settings.providers,
                                    payload = payload,
                                )
                            )
                        }
                    }
                }.fold(
                    onSuccess = { Bundle().apply { putBoolean("ok", true) } },
                    onFailure = { error ->
                        Bundle().apply { putString("error", error.message ?: error.toString()) }
                    },
                )
            }

            else -> super.call(method, arg, extras)
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun requireTrustedCaller() {
        val context = context ?: error("no_context")
        val packages = context.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
        val allowed = packages.any { it == TRUSTED_PACKAGE || it == "$TRUSTED_PACKAGE.debug" }
        if (!allowed) throw SecurityException("untrusted_caller:${packages.joinToString()}")
    }

    private companion object {
        const val TRUSTED_PACKAGE = "com.luzzymeow.luzzyrp"
        const val COLUMN_NAME = "name"
        const val COLUMN_SIZE = "size"
        const val COLUMN_LAST_MODIFIED = "last_modified"
    }
}
