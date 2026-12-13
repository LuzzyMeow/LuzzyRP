package me.rerere.rikkahub.ui.pages.preview

import android.content.Context
import android.net.Uri
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.rikkahub.ui.pages.extensions.workspace.WorkspaceFileType
import me.rerere.rikkahub.ui.pages.extensions.workspace.previewFileType
import me.rerere.workspace.WorkspaceStorageArea
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

const val READ_ONLY_THRESHOLD_BYTES = 2L * 1024 * 1024

sealed interface PreviewSource {
    data class Workspace(val id: String, val area: WorkspaceStorageArea, val path: String) : PreviewSource
    data class Local(val path: String, val displayName: String, val mime: String = "") : PreviewSource
}

data class PreviewFile(
    val file: File,
    val displayName: String,
    val mime: String,
    val type: WorkspaceFileType,
    val sizeBytes: Long,
    val readOnly: Boolean,
    val uri: Uri? = null,
)

class PreviewRepository(
    private val context: Context,
    private val workspaceRepository: WorkspaceRepository,
) {
    suspend fun materialize(source: PreviewSource): PreviewFile = withIo {
        cleanupCache()
        when (source) {
            is PreviewSource.Workspace -> materializeWorkspace(source)
            is PreviewSource.Local -> materializeLocal(source)
        }
    }

    private suspend fun materializeWorkspace(source: PreviewSource.Workspace): PreviewFile {
        val name = PreviewPaths.safeName(source.path.substringAfterLast('/'))
        val type = name.previewFileType()
        val direct = workspaceRepository.resolveFile(source.id, source.area, source.path)
        val file = if (direct != null && type != WorkspaceFileType.PDF) direct else copyWorkspace(source, name)
        check(file.isFile) { "文件不存在或无法读取" }
        checkSize(file, type)
        return PreviewFile(
            file = file,
            displayName = name,
            mime = mimeOf(name),
            type = name.previewFileType(),
            sizeBytes = file.length(),
            readOnly = file.length() > READ_ONLY_THRESHOLD_BYTES,
        )
    }

    private suspend fun copyWorkspace(source: PreviewSource.Workspace, name: String): File {
        val root = File(context.cacheDir, "preview").apply { mkdirs() }
        val sourceKey = PreviewPaths.key("workspace:${source.id}:${source.area.name}:${source.path}")
        val directory = File(root, sourceKey).apply { mkdirs() }
        val target = File(directory, name)
        val temporary = File(directory, "${UUID.randomUUID()}.part")
        try {
            temporary.outputStream().use { raw ->
                val limit = maxBytes(name.previewFileType())
                val output = object : java.io.OutputStream() {
                    private var total = 0L
                    override fun write(value: Int) {
                        if (++total > limit) throw IOException("文件超过应用内预览大小上限")
                        raw.write(value)
                    }
                    override fun write(buffer: ByteArray, offset: Int, length: Int) {
                        total += length
                        if (total > limit) throw IOException("文件超过应用内预览大小上限")
                        raw.write(buffer, offset, length)
                    }
                    override fun flush() = raw.flush()
                    override fun close() = raw.close()
                }
                workspaceRepository.exportFile(source.id, source.area, source.path, output)
            }
            if (!temporary.renameTo(target)) temporary.copyTo(target, overwrite = true)
            return target
        } finally {
            temporary.delete()
        }
    }

    private suspend fun materializeLocal(source: PreviewSource.Local): PreviewFile {
        val uri = Uri.parse(source.path)
        val extensionType = source.displayName.previewFileType()
        val type = if (extensionType == WorkspaceFileType.OTHER) {
            when {
                source.mime.startsWith("audio/") -> WorkspaceFileType.AUDIO
                source.mime.startsWith("video/") -> WorkspaceFileType.VIDEO
                source.mime.startsWith("image/") -> WorkspaceFileType.IMAGE
                source.mime == "application/pdf" -> WorkspaceFileType.PDF
                source.mime.contains("wordprocessingml") || source.mime == "application/msword" ||
                    source.mime == "application/rtf" || source.mime == "application/vnd.oasis.opendocument.text" -> WorkspaceFileType.WORD
                source.mime.contains("spreadsheetml") || source.mime == "application/vnd.ms-excel" ||
                    source.mime == "text/csv" || source.mime == "text/tab-separated-values" ||
                    source.mime == "application/vnd.oasis.opendocument.spreadsheet" -> WorkspaceFileType.SPREADSHEET
                source.mime.contains("presentationml") || source.mime == "application/vnd.ms-powerpoint" ||
                    source.mime == "application/vnd.oasis.opendocument.presentation" -> WorkspaceFileType.PRESENTATION
                source.mime.startsWith("text/") -> WorkspaceFileType.TEXT
                else -> WorkspaceFileType.OTHER
            }
        } else extensionType
        val roots = listOfNotNull(context.filesDir, context.cacheDir, context.externalCacheDir)
        val local = PreviewPaths.resolveLocal(source.path, roots)
        if (local != null) {
            val file = if (type == WorkspaceFileType.PDF) {
                copyLocal(local, nameFor(local, source.displayName), type, PreviewPaths.key(local))
            } else local
            check(file.isFile) { "本地文件不存在" }
            checkSize(file, type)
            val name = nameFor(file, source.displayName)
            return PreviewFile(file, name, source.mime.ifBlank { mimeOf(name) }, type, file.length(), file.length() > READ_ONLY_THRESHOLD_BYTES, Uri.fromFile(file))
        }
        when (uri.scheme) {
            "content" -> {
                val name = PreviewPaths.safeName(source.displayName.ifBlank { queryName(uri) ?: "attachment" })
                    .withMimeExtension(source.mime, type)
                val file = copyLocal(null, name, type, PreviewPaths.key("content:$uri"), uri)
                return PreviewFile(file, name, source.mime.ifBlank { mimeOf(name) }, type, file.length(), file.length() > READ_ONLY_THRESHOLD_BYTES, uri)
            }

            "http", "https" -> throw IOException("远程文档不下载；远程音视频请用其他应用打开")

            else -> throw IOException("本地文件不在应用允许的目录内，或地址格式不受支持")
        }
    }

    private fun nameFor(file: File, displayName: String): String =
        PreviewPaths.safeName(displayName.ifBlank { file.name })
            .let { if (it.substringAfterLast('.', "") == it) file.name else it }

    private fun copyLocal(file: File?, name: String, type: WorkspaceFileType, key: String, uri: Uri? = null): File {
        val directory = File(File(context.cacheDir, "preview"), key).apply { mkdirs() }
        val target = File(directory, name)
        val temporary = File(directory, "${UUID.randomUUID()}.part")
        try {
            val input = file?.inputStream() ?: context.contentResolver.openInputStream(requireNotNull(uri))
            requireNotNull(input) { "无法读取附件" }
            input.use { raw -> temporary.outputStream().use { output -> raw.copyBounded(output, maxBytes(type)) } }
            checkSize(temporary, type)
            if (!temporary.renameTo(target)) temporary.copyTo(target, overwrite = true)
            return target
        } finally {
            temporary.delete()
        }
    }

    private fun cleanupCache() = cleanupPreviewCaches(context.cacheDir)

    private fun queryName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun checkSize(file: File, type: WorkspaceFileType) {
        if (file.length() > maxBytes(type)) throw IOException("文件超过应用内预览大小上限")
    }

    private fun maxBytes(type: WorkspaceFileType): Long = PreviewLimits.maxBytes(type)

    private fun mimeOf(name: String): String = android.webkit.MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
}

internal fun String.withMimeExtension(mime: String, type: WorkspaceFileType): String {
    val existingExtension = substringAfterLast('.', "")
    if (existingExtension.isNotEmpty() && existingExtension != this) return this
    val extension = when {
        mime == "application/pdf" -> "pdf"
        mime.contains("wordprocessingml") -> "docx"
        mime == "application/msword" -> "doc"
        mime == "application/rtf" -> "rtf"
        mime.contains("spreadsheetml") -> "xlsx"
        mime == "application/vnd.ms-excel" -> "xls"
        mime == "text/csv" -> "csv"
        mime == "text/tab-separated-values" -> "tsv"
        mime.contains("presentationml") -> "pptx"
        mime == "application/vnd.ms-powerpoint" -> "ppt"
        mime.startsWith("image/svg") -> "svg"
        type == WorkspaceFileType.AUDIO || type == WorkspaceFileType.VIDEO -> mime.substringAfter('/').substringBefore(';')
        else -> "txt"
    }
    return "$this.$extension"
}

internal const val MAX_PREVIEW_CACHE_BYTES = 300L * 1024 * 1024

internal fun cleanupPreviewCaches(cacheDir: File, now: Long = System.currentTimeMillis()) {
    val roots = listOf(File(cacheDir, "preview"), File(cacheDir, "office-preview"))
    val cutoff = now - 7L * 24 * 60 * 60 * 1000
    val directories = roots.flatMap { it.listFiles().orEmpty().toList() }.filter { it.isDirectory }
    directories.filter { it.lastModified() < cutoff }.forEach { it.deleteRecursively() }
    val remaining = directories.filter { it.isDirectory }.sortedBy { it.lastModified() }
    var total = remaining.sumOf { dir -> dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
    for (directory in remaining) {
        if (total <= MAX_PREVIEW_CACHE_BYTES) break
        val size = directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        if (directory.deleteRecursively()) total -= size
    }
}

internal object PreviewLimits {
    fun maxBytes(type: WorkspaceFileType): Long = when (type) {
        WorkspaceFileType.PDF -> 100L * 1024 * 1024
        WorkspaceFileType.WORD, WorkspaceFileType.SPREADSHEET, WorkspaceFileType.PRESENTATION -> 50L * 1024 * 1024
        WorkspaceFileType.TEXT -> 4L * 1024 * 1024
        WorkspaceFileType.AUDIO, WorkspaceFileType.VIDEO -> 500L * 1024 * 1024
        WorkspaceFileType.IMAGE, WorkspaceFileType.OTHER -> 100L * 1024 * 1024
    }
}

internal object PreviewPaths {
    fun resolveLocal(path: String, allowedRoots: List<File>): File? {
        if (path.contains('\u0000')) return null
        val file = runCatching {
            if (path.startsWith("file:", ignoreCase = true)) File(java.net.URI(path))
            else File(path)
        }.getOrNull() ?: return null
        if (!file.isAbsolute) return null
        val canonical = file.canonicalFile
        val parent = allowedRoots.map { it.canonicalFile }.any { root ->
            canonical.path.startsWith(root.path + File.separator)
        }
        return canonical.takeIf { parent }
    }

    fun key(file: File): String = key("${file.canonicalPath}\u0000${file.length()}\u0000${file.lastModified()}")

    fun key(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun safeName(name: String): String = name.substringAfterLast('/').substringAfterLast('\\')
        .replace('\u0000', '_').takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "attachment"
}

internal fun java.io.InputStream.copyBounded(output: java.io.OutputStream, limit: Long) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        total += count
        if (total > limit) throw IOException("文件超过应用内预览大小上限")
        output.write(buffer, 0, count)
    }
}

internal suspend fun <T> withIo(block: suspend () -> T): T = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { block() }
