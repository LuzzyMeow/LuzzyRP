package me.rerere.rikkahub.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
enum class UiScriptVariableMode {
    @SerialName("main_model")
    MAIN_MODEL,

    @SerialName("analysis_model")
    ANALYSIS_MODEL,
}

@Serializable
data class UiScriptSettings(
    val enabled: Boolean = true,
    val variableSystemEnabled: Boolean = true,
    val variableMode: UiScriptVariableMode = UiScriptVariableMode.MAIN_MODEL,
    val variableAnalysisModelId: Uuid? = null,
    val autoRetryOnParseError: Boolean = true,
    val maxAutoRetryCount: Int = 1,
    val enableBackgroundEmbed: Boolean = true,
    val enableAudioAssets: Boolean = true,
    val enableLuaTriggers: Boolean = true,
    val enableInteractiveHtml: Boolean = true,
) {
    fun normalized(): UiScriptSettings = copy(
        maxAutoRetryCount = maxAutoRetryCount.coerceIn(0, 3),
    )
}

@Serializable
enum class UiScriptRegexType {
    @SerialName("editinput")
    EDIT_INPUT,

    @SerialName("editoutput")
    EDIT_OUTPUT,

    @SerialName("editprocess")
    EDIT_PROCESS,

    @SerialName("editdisplay")
    EDIT_DISPLAY,
}

@Serializable
data class UiScriptRegexRule(
    val id: Uuid = Uuid.random(),
    val name: String = "",
    val enabled: Boolean = true,
    val type: UiScriptRegexType = UiScriptRegexType.EDIT_DISPLAY,
    val pattern: String = "",
    val replacement: String = "",
    val flags: String = "g",
    val ableFlag: Boolean = false,
)

@Serializable
data class UiScriptVariableField(
    val key: String,
    val label: String = "",
    val type: String = "string",
    val defaultValue: String = "",
    val description: String = "",
)

@Serializable
data class UiScriptAsset(
    val name: String,
    val mimeType: String = "image/webp",
    // 相对于 filesDir 的路径，导入时把角色卡里的资源解出来落盘
    val relativePath: String = "",
)

@Serializable
data class UiScript(
    val id: Uuid = Uuid.random(),
    val name: String = "",
    val description: String = "",
    val enabled: Boolean = true,
    // 注入聊天背景的 HTML/CSS，支持 {{raw::资源名}} / {{img::资源名}} / {{audio::资源名}} / {{bg::资源名}}
    val backgroundHtml: String = "",
    val variablePrompt: String = "",
    val variableSchemaJson: String = "",
    val defaultVariables: Map<String, String> = emptyMap(),
    val variableFields: List<UiScriptVariableField> = emptyList(),
    val regexRules: List<UiScriptRegexRule> = emptyList(),
    val triggerLuaCode: String = "",
    val triggerLuaStoragePath: String? = null,
    val assets: List<UiScriptAsset> = emptyList(),
    // CharX 原始包与资源索引，几百 MB 的立绘不能全部解压，按需从这里取
    val sourceArchivePath: String? = null,
    val assetIndexPath: String? = null,
    val sourceFormat: String = "custom",
) {
    fun asset(name: String): UiScriptAsset? = assets.firstOrNull { it.name == name }
}
