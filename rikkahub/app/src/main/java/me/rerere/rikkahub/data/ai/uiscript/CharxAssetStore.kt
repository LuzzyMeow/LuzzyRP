package me.rerere.rikkahub.data.ai.uiscript

import android.content.Context
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.utils.CharxJpegArchive
import me.rerere.rikkahub.utils.SimpleCache
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid

/**
 * CharX 卡里 600 多个资源加起来上百 MB，导入时只落盘头像与立绘，
 * 其余按名称从保留的原始包里解出来并缓存到磁盘。
 */
object CharxAssetStore {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())

    private val indexCache = SimpleCache.builder<String, Map<String, String>>()
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build()

    // 上百 MB 的包每取一个资源都重读中央目录会把聊天页拖垮，按文件指纹缓存句柄
    private val archiveCache = SimpleCache.builder<String, CharxJpegArchive>()
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build()

    // SimpleCache 只能按键失效，这里记下每张卡用过哪些键，删脚本时一并清掉
    private val indexKeys = ConcurrentHashMap<Uuid, MutableSet<String>>()
    private val archiveKeys = ConcurrentHashMap<Uuid, MutableSet<String>>()

    private const val READABLE_PREFIX_LENGTH = 24
    private const val FILENAME_HASH_LENGTH = 16

    fun scriptDir(context: Context, scriptId: Uuid): File =
        File(File(context.filesDir, UiScriptFolders.UI_SCRIPTS), scriptId.toString()).apply { mkdirs() }

    fun writeIndex(context: Context, scriptId: Uuid, index: Map<String, String>): String {
        val file = File(scriptDir(context, scriptId), "asset_index.json")
        file.writeText(json.encodeToString(mapSerializer, index))
        return file.relativeTo(context.filesDir).path
    }

    fun readIndex(context: Context, script: UiScript): Map<String, String> {
        val path = script.assetIndexPath ?: return emptyMap()
        indexCache.getIfPresent(path)?.let { return it }
        val file = File(context.filesDir, path)
        if (!file.isFile) return emptyMap()
        val parsed = runCatching { json.decodeFromString(mapSerializer, file.readText()) }
            .getOrDefault(emptyMap())
        indexCache.put(path, parsed)
        indexKeys.getOrPut(script.id) { ConcurrentHashMap.newKeySet() } += path
        return parsed
    }

    /**
     * 脚本换包或被删除时调用，丢掉它名下的归档句柄与索引缓存。
     */
    fun invalidate(scriptId: Uuid) {
        indexKeys.remove(scriptId)?.forEach { indexCache.invalidate(it) }
        archiveKeys.remove(scriptId)?.forEach { archiveCache.invalidate(it) }
    }

    /** 解出脚本资源；已解过的直接返回磁盘文件 */
    fun resolve(context: Context, script: UiScript, name: String): File? {
        val key = CharxImporter.assetKey(name)
        (script.asset(key) ?: script.asset(name))?.relativePath?.takeIf { it.isNotBlank() }?.let { relative ->
            val file = File(context.filesDir, relative)
            if (file.isFile) return file
        }
        if (script.sourceArchivePath == null) return null
        val index = readIndex(context, script)
        val canonical = CharxImporter.assetKey(name)
        // 旧导入的索引键带扩展名，按规范化名再兜底匹配一次
        val entryPath = index[name]
            ?: index[canonical]
            ?: index.entries.firstOrNull { CharxImporter.assetKey(it.key) == canonical }?.value
            ?: return null
        val archive = openArchive(context, script) ?: return null
        val bytes = archive.read(entryPath) ?: return null
        // 用原名而不是去掉扩展名的 key，file:// 引用要靠扩展名判断类型
        return File(File(scriptDir(context, script.id), "assets"), assetFileName(name)).apply {
            parentFile?.mkdirs()
            writeBytes(bytes)
        }
    }

    /**
     * 资源名可以是中文/日文，直接过滤成下划线会让「背景」「人物」这类名字互相覆盖，
     * 所以只保留可读的 ASCII 前缀，后面接名字哈希保证唯一，扩展名照原样带上。
     */
    fun assetFileName(key: String): String {
        val extension = CharxImporter.extensionOf(key).lowercase()
        val prefix = key.dropLast(extension.length)
            .map { if (it.isAsciiLetterOrDigit()) it.lowercaseChar() else '_' }
            .joinToString("")
            .trim('_')
            .take(READABLE_PREFIX_LENGTH)
            .ifBlank { "asset" }
        return prefix + "_" + key.sha256Hex().take(FILENAME_HASH_LENGTH) + extension
    }

    private fun openArchive(context: Context, script: UiScript): CharxJpegArchive? {
        val archivePath = script.sourceArchivePath ?: return null
        val file = File(context.filesDir, archivePath)
        if (!file.isFile) return null
        // 键里必须带路径：不同卡的文件长度和修改时间可能撞在一起，取错包会解出别的卡的资源
        val key = "$archivePath:${file.length()}:${file.lastModified()}"
        archiveCache.getIfPresent(key)?.let { return it }
        val archive = CharxJpegArchive.open(file) ?: return null
        archiveCache.put(key, archive)
        archiveKeys.getOrPut(script.id) { ConcurrentHashMap.newKeySet() } += key
        return archive
    }

    private fun Char.isAsciiLetterOrDigit(): Boolean =
        this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

    private fun String.sha256Hex(): String =
        MessageDigest.getInstance("SHA-256")
            .digest(toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
