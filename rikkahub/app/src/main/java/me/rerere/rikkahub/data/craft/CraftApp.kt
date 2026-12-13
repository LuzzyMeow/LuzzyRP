package me.rerere.rikkahub.data.craft

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CraftManifest(
    val schemaVersion: Int = 1,
    val generatedAt: String = "",
    val apps: List<CraftApp> = emptyList(),
) {
    fun validate() {
        check(schemaVersion == 1) { "不支持的 Craft 清单 schemaVersion: $schemaVersion" }
        val ids = apps.map { it.id }
        check(ids.size == CraftApps.all.size && ids.toSet() == CraftApps.all.toSet()) {
            "Craft 清单必须包含全部 7 个 app"
        }
        apps.forEach { app ->
            check(app.adapter == expectedAdapter(app.id)) { "${app.id} 的 adapter 不合法" }
            check(app.name.isNotBlank() && app.cli.isNotBlank() && app.archiveEntry.isNotBlank()) {
                "${app.id} 缺少 name/cli/archiveEntry"
            }
            check(VERSION.matches(app.version)) { "${app.id} 的 version 不合法" }
            check(!app.archiveEntry.startsWith('/') && app.archiveEntry.split('/').none { it == ".." }) {
                "${app.id} 的 archiveEntry 不合法"
            }
            check(app.timeoutSeconds in 1..900) { "${app.id} 的 timeoutSeconds 不合法" }
            check(app.extractedBytes >= 0) { "${app.id} 的 extractedBytes 不能为负数" }
            check(app.formatsRead.isNotEmpty() && app.formatsWrite.isNotEmpty()) {
                "${app.id} 必须声明 formatsRead/formatsWrite"
            }
            check(app.assets.isNotEmpty()) { "${app.id} 缺少安装包" }
            app.assets.forEach { (abi, asset) ->
                check(abi.isNotBlank() && asset.size > 0) { "${app.id} 的 $abi 安装包不合法" }
                check(SHA256.matches(asset.sha256)) { "${app.id} 的 SHA256 不合法" }
                check(asset.url.startsWith("https://")) { "${app.id} 的下载地址必须使用 HTTPS" }
                (asset.mirrorUrls + asset.mirrors + app.mirrorUrls).forEach { url ->
                    check(url.startsWith("https://")) { "${app.id} 的镜像地址必须使用 HTTPS" }
                }
            }
        }
    }

    private fun expectedAdapter(id: String): CraftAdapter = when (id) {
        CraftApps.GRIDCRAFT -> CraftAdapter.Grid
        CraftApps.WORDCRAFT -> CraftAdapter.Word
        CraftApps.PDFCRAFT -> CraftAdapter.Pdf
        CraftApps.DECKCRAFT -> CraftAdapter.Deck
        CraftApps.PHOTOCRAFT -> CraftAdapter.Photo
        CraftApps.FILMCRAFT -> CraftAdapter.Film
        CraftApps.SOUNDCRAFT -> CraftAdapter.Sound
        else -> error("未知 Craft app: $id")
    }

    companion object {
        val SHA256 = Regex("^[0-9a-fA-F]{64}$")
        val VERSION = Regex("^\\d+\\.\\d+\\.\\d+(?:-[0-9A-Za-z.-]+)?(?:\\+[0-9A-Za-z.-]+)?$")
    }
}

@Serializable
data class CraftApp(
    val id: String,
    val name: String,
    val summary: String = "",
    val capabilities: List<String> = emptyList(),
    val formatsRead: List<String> = emptyList(),
    val formatsWrite: List<String> = emptyList(),
    val adapter: CraftAdapter,
    val scriptMode: CraftScriptMode,
    /** CLI 可执行文件名, 不含路径 */
    val cli: String,
    /** 归档内的 CLI 相对路径, 用于安装时定位 */
    val archiveEntry: String,
    val version: String,
    val commonCommands: List<String> = emptyList(),
    val openCommand: String? = null,
    val saveCommand: String? = null,
    val exportCommand: String? = null,
    val supportsStdin: Boolean = false,
    val experimental: Boolean = false,
    val timeoutSeconds: Int = 300,
    val extractedBytes: Long = 0,
    val mirrorUrls: List<String> = emptyList(),
    val minGlbc: String? = null,
    val assets: Map<String, CraftAsset> = emptyMap(),
) {
    fun assetFor(abi: String): CraftAsset? = assets[abi]

    fun effectiveMirrors(asset: CraftAsset): List<String> =
        (asset.mirrorUrls + asset.mirrors + mirrorUrls).filter { it.isNotBlank() }.distinct()
}

@Serializable
data class CraftAsset(
    val url: String,
    val sha256: String,
    val size: Long,
    val mirrorUrls: List<String> = emptyList(),
    val mirrors: List<String> = emptyList(),
    val extractedBytes: Long = 0,
)

@Serializable
enum class CraftAdapter {
    @SerialName("grid")
    Grid,

    @SerialName("word")
    Word,

    @SerialName("pdf")
    Pdf,

    @SerialName("deck")
    Deck,

    @SerialName("photo")
    Photo,

    @SerialName("film")
    Film,

    @SerialName("sound")
    Sound,
}

@Serializable
enum class CraftScriptMode {
    /** WordCraft: {"commands":[...],"save":[...]} 写入 --script */
    @SerialName("json_object")
    JsonObject,

    /** GridCraft: 每行 `id={json}`, 写入 --script */
    @SerialName("jsonl_eq")
    JsonlEq,

    /** DeckCraft: 每行 `id=json`, 写入 --cmd-file */
    @SerialName("cmd_file")
    CmdFile,

    /** PdfCraft: `[{"tool":..,"args":..}]` 写入 --script */
    @SerialName("json_array")
    JsonArray,

    /** SoundCraft `script`: 每行 `id json` */
    @SerialName("lines_id_json")
    LinesIdJson,

    /** FilmCraft `run`: 每行 `{"id":..,"params":..}` */
    @SerialName("jsonl_id_params")
    JsonlIdParams,

    /** PhotoCraft 没有脚本入口, 逐条起进程 */
    @SerialName("argv")
    Argv,
}

/** 七款 Craft 工具的稳定 id, 与清单和 LocalToolOption 对齐 */
object CraftApps {
    const val GRIDCRAFT = "gridcraft"
    const val WORDCRAFT = "wordcraft"
    const val PDFCRAFT = "pdfcraft"
    const val DECKCRAFT = "deckcraft"
    const val PHOTOCRAFT = "photocraft"
    const val FILMCRAFT = "filmcraft"
    const val SOUNDCRAFT = "soundcraft"

    val all = listOf(GRIDCRAFT, WORDCRAFT, PDFCRAFT, DECKCRAFT, PHOTOCRAFT, FILMCRAFT, SOUNDCRAFT)
}

/** 能力标签到常见格式的兜底映射; 清单里显式写了 formats 时以清单为准 */
val CraftCapabilityFormats: Map<String, List<String>> = mapOf(
    "document" to listOf("docx", "odt", "rtf", "md", "pdf"),
    "spreadsheet" to listOf("xlsx", "xls", "csv", "tsv", "ods"),
    "presentation" to listOf("pptx", "ppt", "odp", "pdf"),
    "pdf" to listOf("pdf"),
    "image" to listOf("png", "jpg", "jpeg", "psd", "tiff", "webp"),
    "video" to listOf("mp4", "mov", "mkv", "webm"),
    "audio" to listOf("wav", "mp3", "flac", "aac", "m4a"),
)
