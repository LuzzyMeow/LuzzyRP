package me.rerere.rikkahub.data.ai.tools

import android.net.Uri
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
import java.io.File

const val SHOW_IMAGE_TOOL_NAME = "show_image"

fun createShowImageTool(
    workspaceRepository: WorkspaceRepository? = null,
    preferredWorkspaceId: String? = null,
): Tool = Tool(
    name = SHOW_IMAGE_TOOL_NAME,
    description = """
        Display an image to the user in the chat. Use this when the user should see a picture,
        illustration, screenshot, or generated asset. The source may be an http(s) URL, a data:image URL,
        a content:// URI, a file:// URI, a /workspace/... path, or an absolute local file path.
        Do not use this tool for analysis; it only presents the image.
    """.trimIndent(),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("url", buildJsonObject {
                    put("type", "string")
                    put("description", "Image URL, data URI, content URI, file URI, /workspace/... path, or absolute local path.")
                })
                put("alt", buildJsonObject {
                    put("type", "string")
                    put("description", "Optional short description for accessibility.")
                })
            },
            required = listOf("url"),
        )
    },
    needsApproval = { false },
    execute = { input ->
        val arguments = input.jsonObject
        val raw = arguments["url"]?.jsonPrimitiveOrNull?.contentOrNull.orEmpty().trim()
        val url = normalizeImageSource(raw, workspaceRepository, preferredWorkspaceId)
        if (url == null) {
            listOf(
                UIMessagePart.Text(
                    buildJsonObject {
                        put("success", false)
                        put("error", "INVALID_IMAGE_SOURCE")
                        put("message", "Expected an http(s), data:image, content://, existing file:// URI, /workspace/... path, or existing local path.")
                    }.toString()
                )
            )
        } else {
            val alt = arguments["alt"]?.jsonPrimitiveOrNull?.contentOrNull
            listOf(
                UIMessagePart.Image(
                    url = url,
                    metadata = alt?.takeIf { it.isNotBlank() }?.let {
                        buildJsonObject { put("alt", it) }
                    },
                ),
                UIMessagePart.Text(
                    buildJsonObject {
                        put("success", true)
                        put("message", "Image displayed to the user.")
                    }.toString()
                ),
            )
        }
    },
)

private suspend fun normalizeImageSource(
    raw: String,
    workspaceRepository: WorkspaceRepository?,
    preferredWorkspaceId: String?,
): String? {
    if (raw.isBlank()) return null
    if (raw.startsWith("data:image/", ignoreCase = true)) return raw

    val uri = runCatching { Uri.parse(raw) }.getOrNull()
    return when (uri?.scheme?.lowercase()) {
        "http", "https", "content" -> raw
        "file" -> {
            val path = uri.path ?: return null
            resolveLocalOrWorkspaceImage(path, workspaceRepository, preferredWorkspaceId)
        }
        null -> resolveLocalOrWorkspaceImage(raw, workspaceRepository, preferredWorkspaceId)
        else -> null
    }
}

private suspend fun resolveLocalOrWorkspaceImage(
    path: String,
    workspaceRepository: WorkspaceRepository?,
    preferredWorkspaceId: String?,
): String? {
    if (path.startsWith("/workspace/") && workspaceRepository != null) {
        val workspaceId = preferredWorkspaceId?.takeIf { it.isNotBlank() }
            ?: workspaceRepository.listFlow().first().firstOrNull()?.id
        if (workspaceId != null) {
            val resolved = workspaceRepository.resolveAbsoluteFile(workspaceId, path)
            if (resolved != null && resolved.isFile) {
                return Uri.fromFile(resolved).toString()
            }
        }
    }
    return File(path).takeIf { it.isAbsolute && it.isFile }?.let { Uri.fromFile(it).toString() }
}
