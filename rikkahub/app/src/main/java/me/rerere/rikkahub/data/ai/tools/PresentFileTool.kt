package me.rerere.rikkahub.data.ai.tools

import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.utils.jsonPrimitiveOrNull
import me.rerere.workspace.WorkspaceShellStatus
import java.io.File

const val PRESENT_FILE_TOOL_NAME = "present_file"

fun createPresentFileTool(
    workspaceRepository: WorkspaceRepository,
    preferredWorkspaceId: String?,
): Tool = Tool(
    name = PRESENT_FILE_TOOL_NAME,
    description = """
        将工作区或本地生成的文件正式交付给用户，在聊天界面渲染可点击预览、下载保存与分享的文件卡片。
        当你完成文档、表格、PPT、PDF、图片、音频、视频或代码归档等最终产物时，必须调用本工具交付给用户。
    """.trimIndent().replace('\n', ' '),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("path", buildJsonObject {
                    put("type", "string")
                    put("description", "文件路径，支持工作区路径（如 /workspace/report.xlsx 或 report.xlsx）或本机绝对路径。")
                })
                put("title", buildJsonObject {
                    put("type", "string")
                    put("description", "可选，展示给用户的文件名；留空则使用原文件名。")
                })
                put("description", buildJsonObject {
                    put("type", "string")
                    put("description", "可选，对该文件的简短说明。")
                })
            },
            required = listOf("path"),
        )
    },
    needsApproval = { false },
    execute = { input ->
        val args = input.jsonObject
        val rawPath = args["path"]?.jsonPrimitiveOrNull?.contentOrNull?.trim().orEmpty()
        if (rawPath.isEmpty()) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("status", "error")
                        put("error", "path 不能为空")
                    }.toString()
                )
            )
        }
        val file = resolvePresentableFile(workspaceRepository, preferredWorkspaceId, rawPath)
        if (file == null || !file.isFile) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("status", "error")
                        put("error", "找不到文件: $rawPath")
                    }.toString()
                )
            )
        }
        val title = args["title"]?.jsonPrimitiveOrNull?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: file.name
        val description = args["description"]?.jsonPrimitiveOrNull?.contentOrNull?.trim().orEmpty()
        val mime = guessMimeType(title.ifEmpty { file.name })
        val uri = file.toUri().toString()
        listOf(
            UIMessagePart.Document(
                url = uri,
                fileName = title,
                mime = mime,
            ),
            UIMessagePart.Text(
                buildJsonObject {
                    put("status", "ok")
                    put("fileName", title)
                    put("mime", mime)
                    put("sizeBytes", file.length())
                    put("path", rawPath)
                    if (description.isNotEmpty()) put("description", description)
                }.toString()
            ),
        )
    },
)

private suspend fun resolvePresentableFile(
    workspaceRepository: WorkspaceRepository,
    preferredWorkspaceId: String?,
    rawPath: String,
): File? {
    if (rawPath.startsWith("file://")) {
        return runCatching { Uri.parse(rawPath).path?.let(::File) }.getOrNull()
    }
    val direct = File(rawPath)
    if (direct.isFile) return direct

    val workspacePath = if (rawPath.startsWith("/")) rawPath else "/workspace/$rawPath"
    val candidates = buildList {
        preferredWorkspaceId?.takeIf { it.isNotBlank() }?.let { add(it) }
        val all = workspaceRepository.listFlow().first()
        all.filter { it.shellStatus == WorkspaceShellStatus.READY.name }
            .map { it.id }
            .forEach { if (it !in this) add(it) }
    }
    for (wsId in candidates) {
        val resolved = workspaceRepository.resolveAbsoluteFile(wsId, workspacePath)
        if (resolved != null && resolved.isFile) return resolved
    }
    return null
}

private fun guessMimeType(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "xls" -> "application/vnd.ms-excel"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "doc" -> "application/msword"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pdf" -> "application/pdf"
        "csv" -> "text/csv"
        "md" -> "text/markdown"
        "json" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "zip" -> "application/zip"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}
