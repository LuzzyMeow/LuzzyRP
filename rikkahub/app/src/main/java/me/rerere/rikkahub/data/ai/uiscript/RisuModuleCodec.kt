package me.rerere.rikkahub.data.ai.uiscript

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.core.MessageRole
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.UiScriptRegexRule
import me.rerere.rikkahub.data.model.UiScriptRegexType

/** module.risum 解码后的内容 */
data class RisuModule(
    val name: String = "",
    val description: String = "",
    val regexRules: List<UiScriptRegexRule> = emptyList(),
    val triggerLua: String = "",
    val lorebookEntryCount: Int = 0,
    val lorebookEntries: List<PromptInjection.RegexInjection> = emptyList(),
)

/**
 * RisuAI 的 module.risum 是 RPack 编码的 JSON：magic 0x6f 0x00、uint32le 主体长度、
 * 之后每个字节用 assets/risu/rpack_map.bin 的后 256 字节表替换。
 */
object RisuModuleCodec {
    private const val MAGIC_FIRST = 0x6F
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun decodeRpack(bytes: ByteArray, decodeMap: ByteArray): String? {
        if (bytes.size < 6) return null
        if (bytes[0].toInt() and 0xFF != MAGIC_FIRST) return null
        val length = (bytes[2].toInt() and 0xFF) or
            ((bytes[3].toInt() and 0xFF) shl 8) or
            ((bytes[4].toInt() and 0xFF) shl 16) or
            ((bytes[5].toInt() and 0xFF) shl 24)
        if (length <= 0 || 6 + length > bytes.size) return null
        val decoded = ByteArray(length)
        for (index in 0 until length) {
            decoded[index] = decodeMap[bytes[6 + index].toInt() and 0xFF]
        }
        return String(decoded, Charsets.UTF_8)
    }

    fun loadDecodeMap(context: Context): ByteArray? = runCatching {
        context.assets.open("risu/rpack_map.bin").use { it.readBytes() }
    }.getOrNull()?.takeIf { it.size >= 512 }?.copyOfRange(256, 512)

    fun decodeModule(context: Context, bytes: ByteArray): RisuModule? {
        val map = loadDecodeMap(context) ?: return null
        val text = decodeRpack(bytes, map) ?: return null
        return parse(text)
    }

    fun parse(text: String): RisuModule? = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        val module = root["module"]?.jsonObject ?: return null
        val regexRules = module["regex"]?.jsonArray.orEmpty().mapNotNull { element ->
            val rule = element as? JsonObject ?: return@mapNotNull null
            val pattern = rule.text("in").orEmpty()
            if (pattern.isEmpty()) return@mapNotNull null
            UiScriptRegexRule(
                name = rule.text("comment").orEmpty(),
                enabled = rule.boolean("ableFlag") ?: true,
                type = mapRegexType(rule.text("type")),
                pattern = pattern,
                replacement = rule.text("out").orEmpty(),
                flags = rule.text("flag").orEmpty(),
                ableFlag = rule.boolean("ableFlag") ?: true,
            )
        }
        val lua = buildString {
            module["trigger"]?.jsonArray.orEmpty().forEach { trigger ->
                val effects = (trigger as? JsonObject)?.get("effect")?.jsonArray ?: return@forEach
                effects.forEach { effect ->
                    val item = effect as? JsonObject ?: return@forEach
                    if (item.text("type") == "triggerlua") {
                        append(item.text("code").orEmpty())
                    }
                }
            }
        }
        val lorebookEntries = parseLorebookEntries(module)
        RisuModule(
            name = module.text("name").orEmpty(),
            description = module.text("description").orEmpty(),
            regexRules = regexRules,
            triggerLua = lua,
            lorebookEntryCount = lorebookEntries.size,
            lorebookEntries = lorebookEntries,
        )
    }.getOrNull()

    /** module.lorebook 既可能是条目数组，也可能是 { entries: [...] }；两种形态都要吃下 */
    private fun parseLorebookEntries(module: JsonObject): List<PromptInjection.RegexInjection> {
        val raw = module["lorebook"] ?: return emptyList()
        val entries = when (raw) {
            is JsonArray -> raw
            is JsonObject -> raw["entries"] as? JsonArray ?: return emptyList()
            else -> return emptyList()
        }
        return entries.mapIndexedNotNull { index, element ->
            val entry = element as? JsonObject ?: return@mapIndexedNotNull null
            val content = entry.text("content")?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val keys = entry.stringList("keys") + entry.stringList("key") +
                entry.stringList("secondkey") + entry.stringList("secondKey") + entry.stringList("secondaryKeys")
            val name = entry.text("comment")?.takeIf { it.isNotBlank() }
                ?: entry.text("name")?.takeIf { it.isNotBlank() }
                ?: keys.firstOrNull()
                ?: "Entry ${index + 1}"
            PromptInjection.RegexInjection(
                name = name,
                enabled = (entry.boolean("enabled") ?: true) && !(entry.boolean("disable") ?: false),
                priority = entry.int("insertorder") ?: entry.int("insertOrder") ?: entry.int("order") ?: 100,
                content = content,
                role = MessageRole.SYSTEM,
                keywords = keys,
                useRegex = entry.boolean("useRegex") ?: false,
                constantActive = entry.boolean("constant") ?: entry.boolean("alwaysActive")
                    ?: (entry.text("mode") == "constant"),
            )
        }
    }

    private fun mapRegexType(value: String?): UiScriptRegexType = when (value?.lowercase()) {
        "editinput" -> UiScriptRegexType.EDIT_INPUT
        "editprocess" -> UiScriptRegexType.EDIT_PROCESS
        "editdisplay" -> UiScriptRegexType.EDIT_DISPLAY
        else -> UiScriptRegexType.EDIT_OUTPUT
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.boolean(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
            ?: (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()

    private fun JsonObject.stringList(key: String): List<String> = when (val value = this[key]) {
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> listOfNotNull(value.contentOrNull)
        else -> emptyList()
    }.filter { it.isNotBlank() }

    private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
}
