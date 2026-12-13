package me.rerere.rikkahub.data.ai.uiscript

import android.content.Context
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.data.model.UiScriptRegexRule
import me.rerere.rikkahub.data.model.UiScriptRegexType
import kotlinx.coroutines.sync.Mutex
import me.rerere.rikkahub.utils.SimpleCache
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid

object UiScriptFolders {
    // 相对 filesDir，UI 脚本自带的图片/音频落在这里
    const val UI_SCRIPTS = "ui_scripts"

    // 同一个变量文件有脚本引擎和 UI 会话两个写入方，读-合并-写必须串行
    val varsMutex = Mutex()

    fun root(context: Context): File = File(context.filesDir, UI_SCRIPTS)

    fun scriptDir(context: Context, scriptId: Uuid): File = File(root(context), scriptId.toString())

    // 聊天变量按会话存，重启后能接着用
    fun varsDir(context: Context): File = File(root(context), "vars")

    fun varsFile(context: Context, conversationId: Uuid): File =
        File(varsDir(context), conversationId.toString() + ".json")
}

/** 角色卡当前生效的 UI 脚本：全局开关打开、脚本自身启用、并且已绑定到该角色 */
fun Settings.activeUiScriptsOf(assistant: Assistant?): List<UiScript> {
    if (assistant == null) return emptyList()
    if (!uiScriptSettings.enabled) return emptyList()
    if (assistant.uiScriptIds.isEmpty()) return emptyList()
    return uiScripts.filter { it.enabled && it.id in assistant.uiScriptIds }
}

fun UiScript.assetFile(context: Context, name: String): File? =
    CharxAssetStore.resolve(context, this, name)

/** 面板 WebView 不开文件访问，资源统一走这个虚拟地址由 shouldInterceptRequest 提供 */
fun UiScript.assetUrl(name: String): String = ASSET_URL_PREFIX + android.net.Uri.encode(name)

const val UI_ASSET_BASE = "https://luzzy.local"
const val ASSET_URL_PREFIX = "$UI_ASSET_BASE/uiasset/"

fun assetNameFromUrl(url: String): String? =
    if (url.startsWith(ASSET_URL_PREFIX)) {
        android.net.Uri.decode(url.removePrefix(ASSET_URL_PREFIX)).substringBefore('?')
    } else {
        null
    }

/**
 * 把 RisuAI 资源宏换成可加载的地址。
 *
 * 支持 {{raw::名}} / {{img::名}} / {{image::名}} / {{asset::名}} / {{path::名}} 与
 * {{bg::名}} / {{bgm::名}} / {{audio::名}}；后三个在背景嵌入里表示"设成背景"或"播声音"，
 * 由渲染层解释，这里只负责把名字换成 file:// URI。
 */
fun UiScript.expandAssetMacros(context: Context, html: String): String {
    if (!html.contains("{{")) return html
    return ASSET_MACRO.replace(html) { match ->
        val kind = match.groupValues[1].lowercase()
        val name = match.groupValues[2].trim()
        val file = assetFile(context, name)
        if (file == null) {
            match.value
        } else if (kind == "path") {
            file.absolutePath
        } else {
            assetUrl(name)
        }
    }
}

private val ASSET_MACRO = Regex(
    """\{\{\s*(raw|img|image|asset|path|bg|bgm|audio)\s*::\s*([^{}]+?)\s*\}\}""",
    RegexOption.IGNORE_CASE,
)

/** 从背景 HTML 里找出需要播放的音频资源名 */
fun UiScript.backgroundAudioNames(): List<String> =
    Regex("""\{\{\s*(?:bgm|audio)\s*::\s*([^{}]+?)\s*\}\}""", RegexOption.IGNORE_CASE)
        .findAll(backgroundHtml)
        .map { it.groupValues[1].trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()

/** 从背景 HTML 里找出要作为背景图的资源名 */
fun UiScript.backgroundImageNames(): List<String> =
    Regex("""\{\{\s*bg\s*::\s*([^{}]+?)\s*\}\}""", RegexOption.IGNORE_CASE)
        .findAll(backgroundHtml)
        .map { it.groupValues[1].trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()

private val uiRegexCache = SimpleCache.builder<String, Result<Regex>>()
    .expireAfterWrite(10, TimeUnit.MINUTES)
    .build()

private fun compileUiRegex(pattern: String, flags: String): Regex? {
    val key = flags + '\u0000' + pattern
    uiRegexCache.getIfPresent(key)?.let { return it.getOrNull() }
    val options = buildSet {
        if (flags.contains('i')) add(RegexOption.IGNORE_CASE)
        if (flags.contains('m')) add(RegexOption.MULTILINE)
        if (flags.contains('s')) add(RegexOption.DOT_MATCHES_ALL)
    }
    // 脚本里的正则来自 RisuAI（JS 语法），字面量花括号在 Java 里要先转义
    val result = runCatching { Regex(pattern, options) }
        .recoverCatching { Regex(escapeLiteralBraces(pattern), options) }
        .onFailure { it.printStackTrace() }
    uiRegexCache.put(key, result)
    return result.getOrNull()
}

private val QUANTIFIER_BRACE = Regex("""\{\d+(?:,\d*)?\}""")

private fun escapeLiteralBraces(pattern: String): String {
    if (!pattern.contains('{')) return pattern
    val out = StringBuilder(pattern.length + 8)
    var i = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c == '\\' && i + 1 < pattern.length) {
            out.append(c).append(pattern[i + 1])
            i += 2
            continue
        }
        if (c == '{') {
            val quantifier = QUANTIFIER_BRACE.matchAt(pattern, i)
            if (quantifier != null) {
                out.append(quantifier.value)
                i += quantifier.value.length
                continue
            }
            out.append("\\{")
            i++
            continue
        }
        // 只转义 { 不够：卡片里 "{{getvar::x}}" 这类宏字面量还有孤立的 }，
        // Java/ICU 正则会把它当量词结尾直接抛 PatternSyntaxException
        if (c == '}') {
            out.append("\\}")
            i++
            continue
        }
        out.append(c)
        i++
    }
    return out.toString()
}

/**
 * 按 RisuAI 的 type 应用 UI 脚本正则。
 *
 * editinput 作用于用户输入，editoutput 作用于模型输出，editprocess 也作用于输出但在
 * editoutput 之前，editdisplay 只在渲染时生效、不写回存储。
 */
fun String.applyUiScriptRules(
    scripts: List<UiScript>,
    type: UiScriptRegexType,
): String {
    if (scripts.isEmpty()) return this
    var acc = this
    for (script in scripts) {
        if (!script.enabled) continue
        for (rule in script.regexRules) {
            if (!rule.enabled || rule.type != type) continue
            acc = acc.applyUiScriptRule(rule)
        }
    }
    return acc
}

fun String.applyUiScriptRule(rule: UiScriptRegexRule): String {
    if (rule.pattern.isEmpty()) return this
    val compiled = compileUiRegex(rule.pattern, rule.flags) ?: return this
    return try {
        // 卡片里的替换串是 JS 语法（$& 表示整段匹配、$12 表示第 12 组），
        // 直接交给 Regex.replace 会抛 Illegal group reference 或把 $12 当成第 1 组加字面量 2
        if (!rule.replacement.contains('$')) {
            compiled.replace(this, rule.replacement)
        } else {
            val source = this
            compiled.replace(source) { match -> expandJsReplacement(match, source, rule.replacement) }
        }
    } catch (e: Exception) {
        e.printStackTrace()
        this
    }
}

/** 按 JavaScript 的 String.replace 语义展开替换串里的 $ 引用。 */
private fun expandJsReplacement(match: MatchResult, input: String, replacement: String): String {
    val out = StringBuilder(replacement.length + 16)
    var i = 0
    while (i < replacement.length) {
        val c = replacement[i]
        if (c != '$' || i == replacement.lastIndex) {
            out.append(c)
            i++
            continue
        }
        when (val next = replacement[i + 1]) {
            '$' -> {
                out.append('$')
                i += 2
            }
            '&' -> {
                out.append(match.value)
                i += 2
            }
            '`' -> {
                out.append(input, 0, match.range.first)
                i += 2
            }
            '\'' -> {
                out.append(input, match.range.last + 1, input.length)
                i += 2
            }
            in '0'..'9' -> {
                val two = if (i + 2 < replacement.length && replacement[i + 2] in '0'..'9') {
                    replacement.substring(i + 1, i + 3).toInt()
                } else {
                    -1
                }
                val single = next - '0'
                val (group, width) = when {
                    two > 0 && two <= match.groups.size - 1 -> two to 3
                    single <= match.groups.size - 1 -> single to 2
                    else -> -1 to 0
                }
                if (group < 0) {
                    out.append('$')
                    i++
                } else {
                    out.append(match.groups[group]?.value.orEmpty())
                    i += width
                }
            }
            else -> {
                out.append('$')
                i++
            }
        }
    }
    return out.toString()
}

fun Uuid.shortName(): String = toString().take(8)
