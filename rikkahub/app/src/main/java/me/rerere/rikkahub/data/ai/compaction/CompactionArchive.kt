package me.rerere.rikkahub.data.ai.compaction

import kotlinx.serialization.Serializable
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Serializable
data class CompactionArchiveEntry(
    val checkpointId: String,
    val startNodeIndex: Int,
    val endNodeIndex: Int,
    val messageCount: Int,
    val createdAt: Long,
)

@Serializable
data class CompactionArchiveManifest(
    val entries: List<CompactionArchiveEntry> = emptyList(),
)

class CompactionArchive(private val baseDir: File) {
    fun deleteConversation(conversationId: String) {
        conversationDir(conversationId).deleteRecursively()
    }

    fun delete(conversationId: String, checkpointId: String) {
        val dir = conversationDir(conversationId)
        File(dir, "$checkpointId.jsonl.gz").delete()
        val manifest = readManifest(conversationId)
        writeManifest(
            conversationId,
            manifest.copy(entries = manifest.entries.filterNot { it.checkpointId == checkpointId }),
        )
        if (readManifest(conversationId).entries.isEmpty()) dir.deleteRecursively()
    }

    fun write(
        conversationId: String,
        checkpointId: String,
        startNodeIndex: Int,
        endNodeIndex: Int,
        nodes: List<MessageNode>,
    ): CompactionArchiveEntry? {
        if (nodes.isEmpty()) return null
        return runCatching {
            val dir = conversationDir(conversationId).apply { mkdirs() }
            val target = File(dir, "$checkpointId.jsonl.gz")
            val temp = File(dir, "$checkpointId.jsonl.gz.tmp")
            GZIPOutputStream(FileOutputStream(temp)).use { output ->
                nodes.forEach { node ->
                    output.write(JsonInstant.encodeToString(node).toByteArray(Charsets.UTF_8))
                    output.write('\n'.code)
                }
            }
            if (!temp.renameTo(target)) {
                target.delete()
                require(temp.renameTo(target)) { "Failed to move compaction archive" }
            }
            val entry = CompactionArchiveEntry(
                checkpointId = checkpointId,
                startNodeIndex = startNodeIndex,
                endNodeIndex = endNodeIndex,
                messageCount = nodes.size,
                createdAt = System.currentTimeMillis(),
            )
            val manifest = readManifest(conversationId)
            val updated = manifest.copy(entries = manifest.entries.filterNot { it.checkpointId == checkpointId } + entry)
            writeManifest(conversationId, updated)
            entry
        }.getOrNull()
    }

    fun read(conversationId: String, checkpointId: String): List<MessageNode>? {
        if (checkpointId !in readManifest(conversationId).entries.map { it.checkpointId }) return null
        val file = File(conversationDir(conversationId), "$checkpointId.jsonl.gz")
        if (!file.isFile) return null
        return runCatching {
            GZIPInputStream(file.inputStream()).bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.filter { it.isNotBlank() }
                    .map { JsonInstant.decodeFromString<MessageNode>(it) }
                    .toList()
            }
        }.getOrNull()
    }

    fun list(conversationId: String): List<CompactionArchiveEntry> =
        readManifest(conversationId).entries.sortedBy { it.createdAt }

    fun lineText(conversationId: String, checkpointId: String, pattern: String? = null): String? {
        val nodes = read(conversationId, checkpointId) ?: return null
        val lines = buildList {
            nodes.forEachIndexed { nodeIndex, node ->
                node.messages.forEachIndexed { messageIndex, message ->
                    message.parts.forEachIndexed { partIndex, part ->
                        val texts = when (part) {
                            is UIMessagePart.Text -> listOf(part.text)
                            is UIMessagePart.Tool -> part.output
                                .filterIsInstance<UIMessagePart.Text>()
                                .map { it.text }
                            else -> emptyList()
                        }
                        texts.forEachIndexed { textIndex, text ->
                            val prefix = "N${nodeIndex + 1}/M${messageIndex + 1}/P${partIndex + 1}" +
                                if (texts.size > 1) "/T${textIndex + 1}" else ""
                            text.split('\n').forEachIndexed { lineIndex, line ->
                                add("[$prefix L${lineIndex + 1}] $line")
                            }
                        }
                    }
                }
            }
        }
        if (pattern.isNullOrBlank()) return lines.joinToString("\n")
        return lines.filter { it.contains(pattern, ignoreCase = true) }.joinToString("\n")
    }

    private fun conversationDir(conversationId: String): File = File(baseDir, conversationId)

    private fun readManifest(conversationId: String): CompactionArchiveManifest {
        val file = File(conversationDir(conversationId), "manifest.json")
        if (!file.isFile) return CompactionArchiveManifest()
        return runCatching {
            JsonInstant.decodeFromString<CompactionArchiveManifest>(file.readText())
        }.getOrDefault(CompactionArchiveManifest())
    }

    private fun writeManifest(conversationId: String, manifest: CompactionArchiveManifest) {
        val dir = conversationDir(conversationId).apply { mkdirs() }
        val file = File(dir, "manifest.json")
        val temp = File(dir, "manifest.json.tmp")
        temp.writeText(JsonInstant.encodeToString(manifest))
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }
}
