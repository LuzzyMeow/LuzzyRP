package me.rerere.rikkahub.data.ai.uiscript

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.UsageRecorder
import me.rerere.rikkahub.data.ai.UsageSource
import me.rerere.rikkahub.data.ai.UsageTag
import me.rerere.rikkahub.data.ai.backgroundTextGenerationParams
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.firstAvailableChatModel
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.data.model.UiScriptVariableMode
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.io.File
import kotlin.uuid.Uuid

private const val TAG = "UiScriptVariables"
private const val VARIABLE_TRANSCRIPT_MESSAGES = 12

/** 一次变量分析的结果：本轮要写回聊天变量的键值 */
typealias UiScriptVariableUpdates = Map<String, String>

/**
 * UI 脚本的变量系统。
 *
 * 分析模型模式在每轮回复结束后单独发一次请求，让模型按脚本给的提示词输出 JSON；
 * 主模型模式不额外发请求，改为在系统提示词末尾要求主模型在回复里带一段 JSON 块，
 * 渲染时由 [extractMainModelVariables] 摘掉并写回变量。
 */
object UiScriptVariableEngine : KoinComponent {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun variableScripts(settings: Settings, assistant: Assistant?): List<UiScript> {
        if (!settings.uiScriptSettings.variableSystemEnabled) return emptyList()
        return settings.activeUiScriptsOf(assistant).filter {
            it.variablePrompt.isNotBlank() || it.variableSchemaJson.isNotBlank()
        }
    }

    /** 分析模型模式下每轮结束调用；返回写回的变量，没有变化时返回 null */
    suspend fun analyze(
        settings: Settings,
        assistant: Assistant,
        conversation: Conversation,
    ): UiScriptVariableUpdates? {
        val scripts = variableScripts(settings, assistant)
        if (scripts.isEmpty()) return null
        if (settings.uiScriptSettings.variableMode != UiScriptVariableMode.ANALYSIS_MODEL) return null
        val prompt = scripts.joinToString("\n\n") { it.variablePrompt }.trim()
        if (prompt.isEmpty()) return null

        val model = settings.findModelById(
            settings.uiScriptSettings.variableAnalysisModelId,
            settings.chatModelId,
        ) ?: settings.firstAvailableChatModel ?: return null
        val providerSetting = model.findProvider(settings.providers) ?: return null
        val provider = get<UsageRecorder>().wrap(
            get<ProviderManager>().getProviderByType(providerSetting),
            UsageTag(UsageSource.CHAT, assistant.id, conversation.id),
        )

        val transcript = conversation.currentMessages
            .takeLast(VARIABLE_TRANSCRIPT_MESSAGES)
            .joinToString("\n\n") { message ->
                val role = if (message.role == MessageRole.USER) "用户" else "角色"
                role + "：" + message.parts.filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n") { it.text }
            }
        val schema = scripts.joinToString("\n") { it.variableSchemaJson }.trim()
        val request = buildString {
            appendLine(prompt)
            if (schema.isNotEmpty()) {
                appendLine()
                appendLine("变量结构：")
                appendLine(schema)
            }
            appendLine()
            appendLine("只输出一个 JSON 对象，键是变量名，值是字符串。没有需要更新的变量就输出 {}。")
            appendLine()
            appendLine("对话记录：")
            append(transcript)
        }

        val maxAttempts = if (settings.uiScriptSettings.autoRetryOnParseError) {
            1 + settings.uiScriptSettings.maxAutoRetryCount.coerceIn(0, 3)
        } else {
            1
        }
        var attempt = 0
        while (attempt < maxAttempts) {
            attempt++
            val text = runCatching {
                withContext(Dispatchers.IO) {
                    provider.generateText(
                        providerSetting = providerSetting,
                        messages = listOf(
                            UIMessage(
                                role = MessageRole.USER,
                                parts = listOf(UIMessagePart.Text(request)),
                            )
                        ),
                        params = backgroundTextGenerationParams(
                            model = model,
                            sessionId = Uuid.random(),
                        ).copy(temperature = 0.2f, maxTokens = null),
                    ).message.toText()
                }
            }.onFailure { Log.w(TAG, "变量分析请求失败", it) }.getOrNull()
            val parsed = text?.let { parseVariables(it) }
            if (parsed != null) return parsed
        }
        return null
    }

    /**
     * Lua 的 axLLM 调用：同步拿不到协程，只能阻塞等这一次补全。
     * 失败返回空串，脚本自己决定怎么处理空回复。
     */
    suspend fun complete(prompt: String): String {
        if (prompt.isBlank()) return ""
        val settings = get<SettingsStore>().settingsFlow.value
        val model = settings.findModelById(
            settings.uiScriptSettings.variableAnalysisModelId,
            settings.chatModelId,
        ) ?: settings.firstAvailableChatModel ?: return ""
        val providerSetting = model.findProvider(settings.providers) ?: return ""
        val provider = get<UsageRecorder>().wrap(
            get<ProviderManager>().getProviderByType(providerSetting),
            UsageTag(UsageSource.CHAT),
        )
        return runCatching {
            withContext(Dispatchers.IO) {
                provider.generateText(
                    providerSetting = providerSetting,
                    messages = listOf(
                        UIMessage(
                            role = MessageRole.USER,
                            parts = listOf(UIMessagePart.Text(prompt)),
                        )
                    ),
                    params = backgroundTextGenerationParams(
                        model = model,
                        sessionId = Uuid.random(),
                    ).copy(temperature = 0.7f, maxTokens = null),
                ).message.toText()
            }
        }.onFailure { Log.w(TAG, "脚本 LLM 请求失败", it) }.getOrDefault("")
    }

    /** 从模型输出里取 JSON 对象；容忍围栏和前后废话 */
    fun parseVariables(text: String): UiScriptVariableUpdates? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val element = runCatching {
            json.parseToJsonElement(text.substring(start, end + 1))
        }.getOrNull() as? JsonObject ?: return null
        return element.entries.mapNotNull { (key, value) ->
            val primitive = value as? JsonPrimitive ?: return@mapNotNull null
            key to primitive.content
        }.toMap()
    }

    /** 主模型模式下追加到系统提示词末尾的指令 */
    fun mainModelInstruction(settings: Settings, assistant: Assistant?): String {
        if (!settings.uiScriptSettings.variableSystemEnabled) return ""
        if (settings.uiScriptSettings.variableMode != UiScriptVariableMode.MAIN_MODEL) return ""
        val scripts = variableScripts(settings, assistant)
        if (scripts.isEmpty()) return ""
        return buildString {
            appendLine()
            appendLine("<ui_variables>")
            scripts.forEach { script ->
                if (script.variablePrompt.isNotBlank()) appendLine(script.variablePrompt.trim())
                if (script.variableSchemaJson.isNotBlank()) {
                    appendLine("变量结构：")
                    appendLine(script.variableSchemaJson.trim())
                }
            }
            appendLine("在回复的最末尾输出一个 json 代码块，键是变量名、值是字符串，只写需要更新的变量；")
            appendLine("没有变化就省略这个代码块。代码块不会展示给用户。")
            appendLine("</ui_variables>")
        }
    }

    private val JSON_BLOCK = Regex(
        "```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```",
        RegexOption.IGNORE_CASE,
    )

    /** 摘掉主模型回复里的变量代码块，返回剩下的正文与解析出的变量 */
    fun extractMainModelVariables(text: String): Pair<String, UiScriptVariableUpdates> {
        val match = JSON_BLOCK.find(text) ?: return text to emptyMap()
        val updates = parseVariables(match.groupValues[1]).orEmpty()
        return text.removeRange(match.range).trimEnd() to updates
    }

    /** 把变量写进会话变量文件，供 Lua 的 getChatVar 读取 */
    suspend fun persist(context: Context, conversationId: Uuid, updates: UiScriptVariableUpdates) {
        if (updates.isEmpty()) return
        withContext(Dispatchers.IO) {
            UiScriptFolders.varsMutex.withLock {
                runCatching {
                    val file: File = UiScriptFolders.varsFile(context, conversationId)
                    val existing = LinkedHashMap<String, String>()
                    if (file.isFile) {
                        val element = runCatching { Json.parseToJsonElement(file.readText()) }.getOrNull()
                        (element as? JsonObject)?.forEach { (key, value) ->
                            if (value is JsonPrimitive) existing[key] = value.content
                        }
                    }
                    existing.putAll(updates)
                    file.parentFile?.mkdirs()
                    file.writeText(JsonObject(existing.mapValues { JsonPrimitive(it.value) }).toString())
                }.onFailure { Log.w(TAG, "变量落盘失败", it) }
            }
        }
    }
}
