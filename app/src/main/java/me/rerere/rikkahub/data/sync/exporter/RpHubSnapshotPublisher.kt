package me.rerere.rikkahub.data.sync.exporter

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.RpMemoryRepository
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File

/**
 * 把 LuzzyRi 的数据写成 LuzzyRP 可直读的交接文件；写外部私有目录不需要存储权限。
 */
object RpHubSnapshotPublisher {
    private const val MAX_SNAPSHOT_CHARS = 96 * 1024 * 1024
    private const val WRITE_DELAY_MS = 2_500L
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var scheduled: Job? = null

    fun schedule(
        context: Context,
        settingsStore: SettingsStore,
        conversationRepository: ConversationRepository,
        memoryRepository: RpMemoryRepository,
    ) {
        synchronized(this) {
            scheduled?.cancel()
            scheduled = scope.launch {
                delay(WRITE_DELAY_MS)
                publish(context, settingsStore, conversationRepository, memoryRepository)
            }
        }
    }

    suspend fun publish(
        context: Context,
        settingsStore: SettingsStore,
        conversationRepository: ConversationRepository,
        memoryRepository: RpMemoryRepository,
    ): File? = mutex.withLock {
        val settings = settingsStore.awaitLoaded()
        val json = RpHubSnapshotWriter.build(
            json = JsonInstant,
            settings = settings,
            conversationRepository = conversationRepository,
            memoryRepository = memoryRepository,
        )
        require(json.length <= MAX_SNAPSHOT_CHARS) { "snapshot_too_large" }
        val directory = File(context.getExternalFilesDir(null) ?: context.filesDir, "LuzzyRi")
        check(directory.isDirectory || directory.mkdirs()) { "cannot_create_snapshot_dir" }
        val target = File(directory, RpHubSnapshotWriter.FILE_NAME)
        val staging = File(directory, "${RpHubSnapshotWriter.FILE_NAME}.tmp")
        staging.writeText(json, Charsets.UTF_8)
        if (target.exists() && !target.delete()) error("cannot_replace_snapshot")
        check(staging.renameTo(target)) { "cannot_publish_snapshot" }
        target
    }

    fun snapshotFile(context: Context): File? {
        val directory = context.getExternalFilesDir(null) ?: return null
        return File(File(directory, "LuzzyRi"), RpHubSnapshotWriter.FILE_NAME).takeIf { it.isFile }
    }
}
