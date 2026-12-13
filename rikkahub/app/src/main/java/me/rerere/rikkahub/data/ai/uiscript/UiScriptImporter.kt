package me.rerere.rikkahub.data.ai.uiscript

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.utils.CharxJpegArchive
import org.koin.core.context.GlobalContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlin.uuid.Uuid

/**
 * 把 CharX 包落成一条 UI 脚本：原始包留在应用目录里按需解压，
 * 头像与首条消息用到的立绘走 FilesManager，和普通角色卡导入保持一致。
 */
object UiScriptImporter {
    data class Result(
        val cardJson: String,
        val avatarUri: String?,
        val imageAssets: Map<String, String>,
        val uiScript: UiScript?,
        val lorebook: Lorebook? = null,
    )

    // 一张卡连同追加的 zip 通常几十到两百 MB，超过这个量级基本是选错了文件
    private const val MAX_ARCHIVE_BYTES = 512L * 1024 * 1024
    private const val SOURCE_ARCHIVE_NAME = "source.charx"
    private const val SOURCE_HASH_NAME = "source.sha256"

    suspend fun importCharx(
        context: Context,
        uri: Uri,
        filesManager: FilesManager,
    ): Result? = withContext(Dispatchers.IO) {
        val scriptId = Uuid.random()
        val dir = CharxAssetStore.scriptDir(context, scriptId)
        val archiveFile = File(dir, SOURCE_ARCHIVE_NAME)
        val copiedHash = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                archiveFile.outputStream().use { output -> copyHashing(input, output) }
            }
        }.getOrNull()
        if (copiedHash == null) {
            dir.deleteRecursively()
            return@withContext null
        }

        // 同一张卡重复导入不该再占一份几百 MB：包内容相同就复用已有脚本与目录
        findDuplicate(context, copiedHash)?.let { existing ->
            dir.deleteRecursively()
            return@withContext reopenExisting(context, existing, filesManager)
        }
        File(dir, SOURCE_HASH_NAME).writeText(copiedHash)

        val archive = CharxJpegArchive.open(archiveFile)
        if (archive == null || !archive.isCharx) {
            dir.deleteRecursively()
            return@withContext null
        }
        val parsed = CharxImporter.parse(context, archive)
        if (parsed == null) {
            dir.deleteRecursively()
            return@withContext null
        }

        val createdFiles = mutableListOf<Uri>()
        return@withContext try {
            val avatarUri = parsed.avatarBytes?.let { bytes ->
                filesManager.createChatFilesByByteArrays(
                    byteArrays = listOf(bytes),
                    displayName = "avatar.png",
                    mimeType = "image/png",
                ).firstOrNull()?.also { createdFiles += it }?.toString()
            }

            val imageAssets = linkedMapOf<String, String>()
            parsed.preloadedImages.forEach { (name, image) ->
                val saved = filesManager.createChatFilesByByteArrays(
                    byteArrays = listOf(image.bytes),
                    displayName = name,
                    mimeType = image.mimeType,
                ).firstOrNull()?.also { createdFiles += it }?.toString()
                if (saved != null) imageAssets[name] = saved
            }

            val script = parsed.script?.let { spec ->
                val luaPath = spec.triggerLua.takeIf { it.isNotBlank() }?.let { code ->
                    File(dir, "trigger.lua").apply { writeText(code) }
                        .relativeTo(context.filesDir).path
                }
                UiScript(
                    id = scriptId,
                    name = spec.name,
                    description = spec.description,
                    backgroundHtml = spec.backgroundHtml,
                    defaultVariables = spec.defaultVariables,
                    regexRules = spec.regexRules,
                    triggerLuaStoragePath = luaPath,
                    assets = spec.assets,
                    sourceArchivePath = archiveFile.relativeTo(context.filesDir).path,
                    assetIndexPath = CharxAssetStore.writeIndex(context, scriptId, spec.assetIndex),
                    sourceFormat = "charx",
                )
            }

            if (script == null) dir.deleteRecursively()

            Result(
                cardJson = parsed.cardJson,
                avatarUri = avatarUri,
                imageAssets = imageAssets,
                uiScript = script,
                lorebook = parsed.lorebook,
            )
        } catch (e: Exception) {
            // 目录之外，本轮写进 FilesManager 的头像/立绘也要收回，否则成为孤儿文件
            filesManager.deleteChatFiles(createdFiles)
            dir.deleteRecursively()
            null
        }
    }

    /** 边写边算 SHA-256，超过上限直接放弃，返回哈希 */
    private fun copyHashing(input: InputStream, output: OutputStream): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_ARCHIVE_BYTES) return null
            digest.update(buffer, 0, read)
            output.write(buffer, 0, read)
        }
        return digest.digest().toHex()
    }

    /** 旧脚本没有落哈希，宁可重新导入一次也不去重读它的整包 */
    private suspend fun findDuplicate(context: Context, hash: String): UiScript? {
        val scripts = runCatching { settingsStore()?.awaitLoaded()?.uiScripts }.getOrNull().orEmpty()
        return scripts.firstOrNull { script ->
            if (script.sourceFormat != "charx") return@firstOrNull false
            val archive = script.sourceArchivePath?.let { File(context.filesDir, it) } ?: return@firstOrNull false
            if (!archive.isFile) return@firstOrNull false
            val stored = File(archive.parentFile, SOURCE_HASH_NAME)
            if (!stored.isFile) return@firstOrNull false
            runCatching { stored.readText().trim() }.getOrNull() == hash
        }
    }

    private fun settingsStore(): SettingsStore? =
        runCatching { GlobalContext.get().get<SettingsStore>() }.getOrNull()

    private fun reopenExisting(context: Context, script: UiScript, filesManager: FilesManager): Result? {
        val archiveFile = script.sourceArchivePath?.let { File(context.filesDir, it) } ?: return null
        val archive = CharxJpegArchive.open(archiveFile) ?: return null
        val parsed = CharxImporter.parse(context, archive) ?: return null
        val createdFiles = mutableListOf<Uri>()
        return try {
            val avatarUri = parsed.avatarBytes?.let { bytes ->
                filesManager.createChatFilesByByteArrays(
                    byteArrays = listOf(bytes),
                    displayName = "avatar.png",
                    mimeType = "image/png",
                ).firstOrNull()?.also { createdFiles += it }?.toString()
            }
            val imageAssets = linkedMapOf<String, String>()
            parsed.preloadedImages.forEach { (name, image) ->
                val saved = filesManager.createChatFilesByByteArrays(
                    byteArrays = listOf(image.bytes),
                    displayName = name,
                    mimeType = image.mimeType,
                ).firstOrNull()?.also { createdFiles += it }?.toString()
                if (saved != null) imageAssets[name] = saved
            }
            Result(
                cardJson = parsed.cardJson,
                avatarUri = avatarUri,
                imageAssets = imageAssets,
                uiScript = script,
                lorebook = parsed.lorebook,
            )
        } catch (e: Exception) {
            filesManager.deleteChatFiles(createdFiles)
            null
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
