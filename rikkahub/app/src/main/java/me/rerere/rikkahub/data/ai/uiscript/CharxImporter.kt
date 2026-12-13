package me.rerere.rikkahub.data.ai.uiscript

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.UiScriptAsset
import me.rerere.rikkahub.data.model.UiScriptRegexRule
import me.rerere.rikkahub.utils.CharxJpegArchive

/**
 * CharX（.charx / .jpeg）里除角色卡外还带 module.risum（正则 + Lua）与几百个资源。
 * 这里只做解析，落盘交给调用方：几百 MB 的包不能整体读进内存。
 */
object CharxImporter {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val MAX_PRELOADED_ASSETS = 64
    private const val MAX_PRELOADED_BYTES = 48L * 1024 * 1024

    data class PreloadedImage(val bytes: ByteArray, val mimeType: String)

    data class ParsedCard(
        val cardJson: String,
        val avatarBytes: ByteArray?,
        /** 首条消息引用到的立绘，导入时直接落盘，其余按需从原包解 */
        val preloadedImages: Map<String, PreloadedImage>,
        val script: ParsedScript?,
        /** module.risum 自带的 RisuAI 世界书，导入时和角色一起入库 */
        val lorebook: Lorebook? = null,
    )

    data class ParsedScript(
        val name: String,
        val description: String,
        val backgroundHtml: String,
        val defaultVariables: Map<String, String>,
        val regexRules: List<UiScriptRegexRule>,
        val triggerLua: String,
        val assets: List<UiScriptAsset>,
        /** 资源名 -> 包内路径 */
        val assetIndex: Map<String, String>,
    )

    fun parse(context: Context, archive: CharxJpegArchive): ParsedCard? {
        val cardBytes = archive.read("card.json") ?: return null
        val cardJson = String(cardBytes, Charsets.UTF_8)
        val root = runCatching { json.parseToJsonElement(cardJson).jsonObject }.getOrNull() ?: return null
        val data = root["data"]?.jsonObject ?: root

        val module = archive.read("module.risum")?.let { RisuModuleCodec.decodeModule(context, it) }
        val extensions = data["extensions"]?.jsonObject?.get("risuai")?.jsonObject
        val backgroundHtml = extensions?.text("backgroundHTML").orEmpty()
        val defaultVariables = extensions?.text("defaultVariables").orEmpty()
        val virtualScript = extensions?.text("virtualscript").orEmpty()

        val assetEntries = data["assets"]?.jsonArray.orEmpty().mapNotNull { element ->
            val asset = element as? JsonObject ?: return@mapNotNull null
            val uri = asset.text("uri") ?: return@mapNotNull null
            val name = asset.text("name") ?: return@mapNotNull null
            assetKey(name) to uri.removePrefix("embeded://")
        }
        val index = linkedMapOf<String, String>()
        assetEntries.forEach { (name, entryPath) -> index.putIfAbsent(name, entryPath) }

        // main.png 在 data.assets 里没有对应条目，头像只能按包内路径取
        val avatarBytes = archive.read("assets/icon/image/main.png")
            ?: index["main"]?.let { archive.read(it) }

        val referenced = collectImageReferences(data).mapTo(mutableSetOf()) { assetKey(it) }
        val preloaded = linkedMapOf<String, PreloadedImage>()
        var budget = MAX_PRELOADED_BYTES
        for ((name, entryPath) in assetEntries) {
            if (preloaded.size >= MAX_PRELOADED_ASSETS || budget <= 0) break
            if (name !in referenced) continue
            val bytes = archive.read(entryPath) ?: continue
            if (bytes.size > budget) continue
            preloaded[name] = PreloadedImage(bytes, mimeTypeOf(entryPath))
            budget -= bytes.size
        }

        val cardName = data.text("name").orEmpty().ifBlank { "CharX" }
        val lorebook = module?.lorebookEntries.orEmpty()
            .takeIf { it.isNotEmpty() }
            ?.let { Lorebook(name = "$cardName 世界书", enabled = true, entries = it) }
        val script = if (backgroundHtml.isBlank() && module == null && index.isEmpty()) {
            null
        } else {
            ParsedScript(
                name = "$cardName UI",
                description = buildString {
                    append(module?.description.orEmpty().ifBlank { "从 CharX 角色卡导入" })
                    // virtualscript 是 Lua 虚拟脚本，不是变量提示词，只能标注出来，不能塞进 variablePrompt
                    if (virtualScript.isNotBlank()) append("（含 Lua 虚拟脚本，未导入）")
                },
                backgroundHtml = backgroundHtml,
                defaultVariables = parseDefaultVariables(defaultVariables),
                regexRules = module?.regexRules.orEmpty(),
                triggerLua = module?.triggerLua.orEmpty(),
                assets = index.map { (name, entryPath) ->
                    UiScriptAsset(name = name, mimeType = mimeTypeOf(entryPath))
                },
                assetIndex = index,
            )
        }

        return ParsedCard(
            cardJson = cardJson,
            avatarBytes = avatarBytes,
            preloadedImages = preloaded,
            script = script,
            lorebook = lorebook,
        )
    }

    private fun parseDefaultVariables(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return emptyMap()
        return root.mapNotNull { (key, value) ->
            val text = (value as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            key to text
        }.toMap()
    }

    private fun collectImageReferences(data: JsonObject): Set<String> {
        val output = mutableSetOf<String>()
        val placeholder = Regex("""<img\s*=\s*"([^"]+)"\s*/?>""", RegexOption.IGNORE_CASE)
        fun walk(element: JsonElement) {
            when (element) {
                is JsonObject -> element.values.forEach(::walk)
                is JsonArray -> element.forEach(::walk)
                is JsonPrimitive -> if (element.isString) {
                    placeholder.findAll(element.content).forEach { output += it.groupValues[1] }
                }
            }
        }
        walk(data)
        return output
    }

    private val ASSET_EXTENSIONS = listOf(
        ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg",
        ".mp3", ".ogg", ".wav", ".flac",
        ".mp4", ".webm",
        ".woff2",
    )

    /** 卡里资源名带扩展名，正文与 Lua 里只写不带扩展名的名字 */
    fun assetKey(name: String): String {
        val extension = extensionOf(name)
        return if (extension.isEmpty()) name else name.dropLast(extension.length)
    }

    internal fun extensionOf(name: String): String =
        ASSET_EXTENSIONS.firstOrNull { name.endsWith(it, true) }.orEmpty()

    fun mimeTypeOf(name: String): String = when {
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) -> "image/jpeg"
        name.endsWith(".webp", true) -> "image/webp"
        name.endsWith(".gif", true) -> "image/gif"
        name.endsWith(".svg", true) -> "image/svg+xml"
        name.endsWith(".mp3", true) -> "audio/mpeg"
        name.endsWith(".ogg", true) -> "audio/ogg"
        name.endsWith(".wav", true) -> "audio/wav"
        name.endsWith(".flac", true) -> "audio/flac"
        name.endsWith(".mp4", true) -> "video/mp4"
        name.endsWith(".webm", true) -> "video/webm"
        name.endsWith(".woff2", true) -> "font/woff2"
        else -> "application/octet-stream"
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}
