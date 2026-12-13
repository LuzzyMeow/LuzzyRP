package me.rerere.rikkahub.data.craft

import kotlinx.coroutines.flow.first
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.workspace.WorkspaceManager
import java.io.File

class CraftWorkspaceCleanup(
    private val workspaceRepository: WorkspaceRepository,
    private val workspaceManager: WorkspaceManager,
) {
    suspend fun cleanupAll() {
        workspaceRepository.listFlow().first().forEach { workspace ->
            runCatching {
                cleanupCraftDirectory(File(workspaceManager.filesDir(workspace.root), ".craft"), System.currentTimeMillis())
            }
        }
    }
}

internal fun cleanupCraftDirectory(directory: File, now: Long) {
    if (!directory.isDirectory) return
    val cutoff = now - STALE_AFTER_MS
    directory.listFiles()?.forEach { child ->
        if (child.lastModified() < cutoff) child.deleteRecursively()
    }
}

private const val STALE_AFTER_MS = 24L * 60 * 60 * 1000
