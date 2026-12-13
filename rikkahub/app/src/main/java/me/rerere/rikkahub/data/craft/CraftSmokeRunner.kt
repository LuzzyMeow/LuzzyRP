package me.rerere.rikkahub.data.craft

import kotlinx.coroutines.flow.first
import me.rerere.rikkahub.data.db.entity.WorkspaceEntity
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.workspace.WorkspaceShellStatus
import java.io.File

data class CraftProbeResult(
    val versionOk: Boolean,
    val commandCount: Int,
    val skipped: Boolean,
)

class CraftSmokeRunner(private val workspaceRepository: WorkspaceRepository) {
    suspend fun run(app: CraftApp, cli: File, preferredWorkspaceId: String?): CraftProbeResult {
        val workspace = pickWorkspace(preferredWorkspaceId)
            ?: return CraftProbeResult(versionOk = false, commandCount = 0, skipped = true)
        val cliPath = "/craft/${app.id}/${app.version}/${app.archiveEntry}"
        val version = workspaceRepository.executeCommand(
            id = workspace,
            command = "${cliPath.shellQuote()} --version",
            timeoutMillis = 60_000,
        )
        check(version.exitCode == 0) {
            "${app.name} 冒烟失败: ${version.stderr.ifBlank { version.stdout }.take(500)}"
        }
        val catalog = workspaceRepository.executeCommand(
            id = workspace,
            command = (listOf(cliPath) + catalogArgs(app)).joinToString(" ") { it.shellQuote() },
            timeoutMillis = 120_000,
        )
        check(catalog.exitCode == 0) {
            "${app.name} 命令表读取失败: ${catalog.stderr.ifBlank { catalog.stdout }.take(500)}"
        }
        val commandCount = parseCraftCatalog(catalog.stdout, app).size
        check(commandCount > 0) { "${app.name} 命令表为空或无法解析: ${catalog.stdout.take(200)}" }
        return CraftProbeResult(versionOk = true, commandCount = commandCount, skipped = false)
    }

    private fun catalogArgs(app: CraftApp): List<String> = when (app.adapter) {
        CraftAdapter.Pdf -> listOf("tools")
        CraftAdapter.Deck -> listOf("commands")
        else -> listOf("commands", "--json")
    }

    private suspend fun pickWorkspace(preferredWorkspaceId: String?): String? {
        val workspaces = workspaceRepository.listFlow().first()
        fun isReadyRootfs(workspace: WorkspaceEntity) =
            workspace.shellStatus == WorkspaceShellStatus.READY.name && workspace.capabilities().rootfs

        preferredWorkspaceId?.let { id ->
            val preferred = workspaceRepository.getById(id)
            if (preferred != null && isReadyRootfs(preferred)) return preferred.id
        }
        return workspaces.firstOrNull(::isReadyRootfs)?.id
    }
}
