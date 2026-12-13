package me.rerere.rikkahub.ui.pages.preview

import android.content.Context
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.rikkahub.data.craft.CraftApps
import me.rerere.rikkahub.data.craft.CraftCommandSpec
import me.rerere.rikkahub.data.craft.CraftRunner
import me.rerere.rikkahub.data.craft.CraftStore
import me.rerere.rikkahub.data.craft.shellQuote
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.workspace.WorkspaceShellStatus
import me.rerere.workspace.WorkspaceStorageArea
import java.io.File
import java.util.UUID

internal data class OfficePreviewPlan(
    val appId: String,
    val commands: List<CraftCommandSpec>,
    val exportPath: String?,
    val exportParams: JsonElement?,
)

internal fun officePreviewAppId(extension: String): String? = when (extension.lowercase()) {
    "doc", "docx", "odt", "rtf", "md" -> CraftApps.WORDCRAFT
    "xls", "xlsx", "ods", "csv", "tsv" -> CraftApps.GRIDCRAFT
    "ppt", "pptx", "odp" -> CraftApps.DECKCRAFT
    else -> null
}

internal fun buildOfficePreviewPlan(appId: String, inputPath: String, outputPath: String): OfficePreviewPlan =
    when (appId) {
        CraftApps.WORDCRAFT -> OfficePreviewPlan(
            appId = appId,
            commands = emptyList(),
            exportPath = outputPath,
            exportParams = null,
        )

        CraftApps.GRIDCRAFT -> OfficePreviewPlan(
            appId = appId,
            commands = listOf(
                CraftCommandSpec(
                    "file.exportPdf",
                    buildJsonObject { put("path", outputPath); put("sheets", "all") },
                ),
            ),
            exportPath = null,
            exportParams = null,
        )

        CraftApps.DECKCRAFT -> OfficePreviewPlan(
            appId = appId,
            commands = emptyList(),
            exportPath = outputPath,
            exportParams = buildJsonObject { put("all", JsonPrimitive(true)) },
        )

        else -> error("当前格式不支持 Craft 版式预览")
    }

class CraftOfficeLayoutPreview(
    private val context: Context,
    private val store: CraftStore,
    private val runner: CraftRunner,
    private val workspaceRepository: WorkspaceRepository,
) : OfficeLayoutPreview {
    override suspend fun convertToPdf(source: PreviewSource, file: File): File? {
        val appId = officePreviewAppId(file.extension) ?: error("当前格式不支持 Craft 版式预览")
        val app = store.installedApp(appId) ?: error("请先安装对应 Craft 后再使用版式预览")
        val workspaceId = when (source) {
            is PreviewSource.Workspace -> source.id
            is PreviewSource.Local -> workspaceRepository.listFlow().first()
                .firstOrNull {
                    it.shellStatus == WorkspaceShellStatus.READY.name && it.capabilities().rootfs
                }?.id ?: error("Craft 需要先安装并启动一个本地工作区 Rootfs")
        }
        val workspace = workspaceRepository.getById(workspaceId) ?: error("工作区不存在")
        require(workspace.shellStatus == WorkspaceShellStatus.READY.name && workspace.capabilities().rootfs) {
            "Craft 需要先安装并启动一个本地工作区 Rootfs"
        }

        val jobId = UUID.randomUUID().toString()
        val jobDir = "/workspace/.preview/$jobId"
        val inputPath = "$jobDir/input.${file.extension.lowercase().ifBlank { "bin" }}"
        val outputPath = "$jobDir/output.pdf"
        val plan = buildOfficePreviewPlan(appId, inputPath, outputPath)
        try {
            file.inputStream().use { input ->
                workspaceRepository.importFile(
                    id = workspaceId,
                    area = WorkspaceStorageArea.FILES,
                    destinationPath = ".preview/$jobId",
                    fileName = "input.${file.extension.lowercase().ifBlank { "bin" }}",
                    inputStream = input,
                )
            }
            val result = runner.runScript(
                workspaceId = workspaceId,
                app = app,
                commands = plan.commands,
                openPath = inputPath,
                savePath = null,
                exportPath = plan.exportPath,
                exportParams = plan.exportParams,
                printRange = null,
                timeoutSeconds = 300,
            )
            check(result.exitCode == 0) {
                "Craft 版式转换失败：${result.stderr.ifBlank { result.stdout }.take(500)}"
            }
            val output = workspaceRepository.resolveAbsoluteFile(workspaceId, outputPath)
                ?: error("Craft 版式转换未生成 PDF")
            withIo { cleanupPreviewCaches(context.cacheDir) }
            val cacheDir = File(context.cacheDir, "office-preview").apply { mkdirs() }
            val cached = File(cacheDir, "${PreviewPaths.key(file)}-${app.version}.pdf")
            val temporary = File(cacheDir, "${UUID.randomUUID()}.part")
            try {
                output.copyTo(temporary)
                if (!temporary.renameTo(cached)) temporary.copyTo(cached, overwrite = true)
                return cached
            } finally {
                temporary.delete()
            }
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                runCatching {
                    workspaceRepository.executeCommand(
                        id = workspaceId,
                        command = "rm -rf ${jobDir.shellQuote()}",
                        timeoutMillis = 15_000,
                    )
                }
            }
        }
    }
}
