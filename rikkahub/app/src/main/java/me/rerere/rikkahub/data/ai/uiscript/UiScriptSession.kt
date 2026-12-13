package me.rerere.rikkahub.data.ai.uiscript

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.data.model.UiScriptRegexType
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/** 聊天页提供给脚本运行时的只读上下文。 */
interface UiScriptSessionHost {
    /** 按顺序返回全部聊天行，索引与 RisuAI 的 getChat 一致。 */
    fun chatRows(): List<RisuLuaChatRow>

    /** 消息 ID 在 chatRows 里的下标，找不到返回 null。 */
    fun indexOf(messageId: String): Int?

    fun reloadDisplay()
    fun alert(message: String)

    /** 屏幕宽度（dp），供 {{screen_width}} 与 {{? }} 判断使用。 */
    fun screenWidth(): Int = 0
}

/**
 * 一次会话里的 UI 脚本运行时：持有各脚本的 Lua 虚拟机与聊天变量。
 * 变量按会话落盘，重启后能接着用。
 */
class UiScriptSession(
    private val context: Context,
    private val conversationId: Uuid,
    initialScripts: List<UiScript>,
    private val luaEnabled: Boolean,
    private val scope: CoroutineScope,
    private val host: UiScriptSessionHost,
) {
    private val engines = mutableMapOf<Uuid, RisuLuaEngine>()
    private var scripts: List<UiScript> = initialScripts
    // Lua 在 Default 线程写、组合在主线程序列化读，必须用并发容器避免 CME 与撕裂读
    private val vars = ConcurrentHashMap<String, String>()
    private val varsMutex = Mutex()
    private val transforming = java.util.concurrent.atomic.AtomicBoolean(false)
    private var started = false
    private var varsStamp = 0L

    // RisuAI 的脚本把 triggerId 当聊天 ID 传，这里固定用会话 ID
    private val triggerId: String = conversationId.toString()

    private val varsFile: File
        get() = UiScriptFolders.varsFile(context, conversationId)

    suspend fun ensureStarted() {
        if (started) return
        started = true
        withContext(Dispatchers.IO) { loadVars() }
        seedDefaults()
        if (!luaEnabled) return
        for (script in scripts) startEngine(script)
    }

    /** 脚本列表变化时原地同步，避免整会话重建把 Lua 状态与变量全部丢掉。 */
    suspend fun updateScripts(next: List<UiScript>) {
        val previous = scripts
        if (next == previous) return
        scripts = next
        seedDefaults()
        if (!started || !luaEnabled) return
        val nextIds = next.mapTo(mutableSetOf()) { it.id }
        for (id in engines.keys.toList()) {
            if (id !in nextIds) {
                engines.remove(id)?.close()
            }
        }
        for (script in next) {
            val old = previous.firstOrNull { it.id == script.id }
            if (old != null &&
                old.triggerLuaCode == script.triggerLuaCode &&
                old.triggerLuaStoragePath == script.triggerLuaStoragePath
            ) {
                continue
            }
            engines.remove(script.id)?.close()
            startEngine(script)
        }
    }

    private suspend fun startEngine(script: UiScript) {
        val code = script.triggerLuaCode.ifBlank {
            script.triggerLuaStoragePath?.let { path ->
                runCatching {
                    File(context.filesDir, path).takeIf { it.isFile }?.readText()
                }.getOrNull()
            }.orEmpty()
        }
        if (code.isBlank()) return
        val engine = RisuLuaEngine(scope, luaHost)
        engines[script.id] = engine
        engine.load(code)
        engine.start(triggerId)
    }

    /** 依次跑各脚本的 editdisplay 正则与 Lua listenEdit("editDisplay") */
    suspend fun transformDisplay(messageId: String, text: String): String {
        // 卡片在 editDisplay 里调 reloadDisplay 会让所有消息立刻重跑一遍，这里丢弃重入请求
        if (!transforming.compareAndSet(false, true)) return text
        try {
            return computeDisplay(messageId, text)
        } finally {
            transforming.set(false)
        }
    }

    private suspend fun computeDisplay(messageId: String, text: String): String {
        ensureStarted()
        // 变量可能刚被后台的变量分析写盘，重新渲染前同步一次
        withContext(Dispatchers.IO) { refreshVarsIfChanged() }
        val rows = host.chatRows()
        val index = host.indexOf(messageId)
        val chatIndex = index ?: -1
        val lastMessageId = rows.size - 1
        var current = RisuMacros.expand(
            text = text,
            vars = vars.toMap(),
            screenWidth = host.screenWidth(),
            chatIndex = chatIndex,
            lastMessageId = lastMessageId,
        )
        for (script in scripts) {
            current = current.applyUiScriptRules(listOf(script), UiScriptRegexType.EDIT_DISPLAY)
        }
        for (engine in engines.values) {
            current = engine.runEdit("editDisplay", triggerId, current, index)
        }
        // 卡片的 editdisplay 正则与 Lua 会把宏写进替换串（历史消息折叠、图片地址），
        // 这些宏必须在规则跑完之后再展开一次，否则会原样显示在面板里
        current = RisuMacros.expand(
            text = current,
            vars = vars.toMap(),
            screenWidth = host.screenWidth(),
            chatIndex = chatIndex,
            lastMessageId = lastMessageId,
        )
        for (script in scripts) {
            current = script.expandAssetMacros(context, current)
        }
        return current
    }

    /** 当前聊天变量的只读快照，供模板宏展开使用。 */
    suspend fun variables(): Map<String, String> {
        ensureStarted()
        withContext(Dispatchers.IO) { refreshVarsIfChanged() }
        return vars.toMap()
    }

    suspend fun onButtonClick(buttonId: String) {
        ensureStarted()
        for (engine in engines.values) {
            engine.runButtonClick(triggerId, buttonId)
        }
        host.reloadDisplay()
    }

    fun close() {
        engines.values.forEach { it.close() }
        engines.clear()
    }

    private val luaHost = object : RisuLuaHost {
        override fun getChatVar(triggerId: String, key: String): String? = vars[key]

        override fun setChatVar(triggerId: String, key: String, value: String) {
            vars[key] = value
            scope.launch {
                UiScriptVariableEngine.persist(context, conversationId, mapOf(key to value))
                varsStamp = runCatching { varsFile.lastModified() }.getOrDefault(varsStamp)
            }
        }

        override fun getChatRow(triggerId: String, index: Int): RisuLuaChatRow? =
            host.chatRows().getOrNull(index)

        override fun getChatLength(triggerId: String): Int = host.chatRows().size

        override fun reloadDisplay(triggerId: String) {
            if (transforming.get()) return
            host.reloadDisplay()
        }

        override fun reloadChat(triggerId: String, index: Int) {
            host.reloadDisplay()
        }

        override fun alert(kind: String, message: String): Boolean {
            if (message.isNotBlank()) host.alert(message)
            return kind != "confirm"
        }

        override suspend fun requestLlm(triggerId: String, prompt: String): String =
            UiScriptVariableEngine.complete(prompt)
    }

    // 只在一个地方整体替换变量表，读完文件再一次性换内容，避免读到半张表
    private suspend fun refreshVarsIfChanged() {
        varsMutex.withLock {
            val stamp = runCatching { varsFile.lastModified() }.getOrDefault(0L)
            if (stamp == varsStamp) return@withLock
            varsStamp = stamp
            val loaded = LinkedHashMap<String, String>()
            loadVars(loaded)
            for (script in scripts) {
                for ((key, value) in script.defaultVariables) loaded.putIfAbsent(key, value)
            }
            vars.clear()
            vars.putAll(loaded)
        }
    }

    private fun seedDefaults() {
        for (script in scripts) {
            for ((key, value) in script.defaultVariables) vars.putIfAbsent(key, value)
        }
    }

    private fun loadVars(target: MutableMap<String, String> = vars) {
        val file = varsFile
        if (!file.isFile) return
        runCatching {
            val element = Json.parseToJsonElement(file.readText())
            (element as? JsonObject)?.forEach { (key, value) ->
                if (value is JsonPrimitive) target[key] = value.content
            }
        }
    }
}
