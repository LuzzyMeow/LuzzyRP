package me.rerere.rikkahub.data.craft

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class CraftCommandEntry(
    val id: String,
    val label: String,
    val params: String,
)

/** params 是 JSON Schema 字符串时才能判断参数是否存在; 无法解析时按"声明了"处理, 保持原有注入行为 */
internal fun CraftCommandEntry.declaresParam(name: String): Boolean {
    val schema = runCatching { Json.parseToJsonElement(params) as? JsonObject }.getOrNull() ?: return true
    val properties = schema["properties"] as? JsonObject ?: return true
    return name in properties
}

class CraftCatalog(
    private val store: CraftStore,
    private val runner: CraftRunner,
) {
    private val parsed = ConcurrentHashMap<String, List<CraftCommandEntry>>()

    fun invalidate(appId: String) {
        parsed.keys.removeAll { it == appId || it.startsWith("$appId-") }
    }

    suspend fun commands(workspaceId: String, app: CraftApp): List<CraftCommandEntry> {
        val key = "${app.id}-${app.version}-$CATALOG_CACHE_VERSION"
        parsed[key]?.let { return it }
        val cacheFile = File(store.cacheDir(), "$key.json")
        val cached = readCache(cacheFile, app)
        if (cached != null) {
            parsed[key] = cached
            return cached
        }
        val raw = runner.commandCatalog(workspaceId, app)
        val entries = parseCraftCatalog(raw, app)
        if (entries.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                runCatching { cacheFile.writeText(encode(entries)) }
            }
            parsed[key] = entries
        }
        return entries
    }

    fun peek(app: CraftApp): List<CraftCommandEntry>? = parsed["${app.id}-${app.version}-$CATALOG_CACHE_VERSION"]

    fun idOf(option: String): String? = when (option) {
        "craft_gridcraft" -> CraftApps.GRIDCRAFT
        "craft_wordcraft" -> CraftApps.WORDCRAFT
        "craft_pdfcraft" -> CraftApps.PDFCRAFT
        "craft_deckcraft" -> CraftApps.DECKCRAFT
        "craft_photocraft" -> CraftApps.PHOTOCRAFT
        "craft_filmcraft" -> CraftApps.FILMCRAFT
        "craft_soundcraft" -> CraftApps.SOUNDCRAFT
        else -> null
    }

    private fun readCache(file: File, app: CraftApp): List<CraftCommandEntry>? {
        if (!file.isFile) return null
        if (System.currentTimeMillis() - file.lastModified() > CACHE_TTL_MS) return null
        return runCatching {
            val array = Json.parseToJsonElement(file.readText()) as JsonArray
            array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                CraftCommandEntry(
                    id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    label = obj["label"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    params = obj["params"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun encode(entries: List<CraftCommandEntry>): String = kotlinx.serialization.json.buildJsonArray {
        entries.forEach { entry ->
            add(kotlinx.serialization.json.buildJsonObject {
                put("id", JsonPrimitive(entry.id))
                put("label", JsonPrimitive(entry.label))
                put("params", JsonPrimitive(entry.params))
            })
        }
    }.toString()

    internal fun parse(raw: String, app: CraftApp): List<CraftCommandEntry> = parseCraftCatalog(raw, app)

    private companion object {
        const val CACHE_TTL_MS = 24L * 60 * 60 * 1000
        const val CATALOG_CACHE_VERSION = "v2"
    }
}

internal fun parseCraftCatalog(raw: String, app: CraftApp): List<CraftCommandEntry> {
    if (app.adapter == CraftAdapter.Deck) return parseDeckCatalog(raw)
    val element = parseJsonPayload(raw)
    val array = when (element) {
        is JsonArray -> element
        is JsonObject -> element["commands"] as? JsonArray ?: element["tools"] as? JsonArray
        else -> null
    }
    if (array != null) {
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val id = resolveCatalogCommandId(obj, app) ?: return@mapNotNull null
            if (id.isBlank() || !id.matches(Regex("[A-Za-z0-9_.-]+"))) return@mapNotNull null
            CraftCommandEntry(
                id = id,
                label = obj.string("label") ?: obj.string("description")?.take(80).orEmpty(),
                params = obj.string("params")
                    ?: obj["params"]?.takeIf { it !is JsonPrimitive }?.toString()
                    ?: obj["input_schema"]?.toString()
                    ?: obj["parameters"]?.toString().orEmpty(),
            )
        }.distinctBy { it.id }
    }
    val partialJson = parseTruncatedJsonArray(raw, app)
    if (partialJson.isNotEmpty()) return partialJson
    return raw.lineSequence().mapNotNull { line ->
        val columns = line.trim().split(Regex("\\s{2,}"))
        val id = columns.firstOrNull().orEmpty()
        if (columns.size < 2 || id.isEmpty() || !id.matches(Regex("[A-Za-z0-9_.-]+"))) null
        else CraftCommandEntry(id, columns.getOrNull(1).orEmpty(), "")
    }.distinctBy { it.id }.toList()
}

private fun resolveCatalogCommandId(obj: JsonObject, app: CraftApp): String? =
    if (app.adapter == CraftAdapter.Pdf) {
        obj.string("name") ?: obj.string("id") ?: obj.string("command")
    } else {
        obj.string("command") ?: obj.string("id") ?: obj.string("name")
    }

private fun parseTruncatedJsonArray(raw: String, app: CraftApp): List<CraftCommandEntry> {
    val start = raw.indexOf('[')
    if (start < 0) return emptyList()
    var depth = 0
    var inString = false
    var escaped = false
    var lastClose = -1
    for (i in (start + 1) until raw.length) {
        val ch = raw[i]
        if (inString) {
            if (escaped) {
                escaped = false
            } else if (ch == '\\') {
                escaped = true
            } else if (ch == '"') {
                inString = false
            }
            continue
        }
        when (ch) {
            '"' -> inString = true
            '{' -> depth++
            '}' -> {
                if (depth > 0) depth--
                if (depth == 0) lastClose = i
            }
        }
    }
    if (lastClose <= start) return emptyList()
    val candidate = raw.substring(start, lastClose + 1) + "]"
    val array = runCatching { Json.parseToJsonElement(candidate) as? JsonArray }.getOrNull() ?: return emptyList()
    return array.mapNotNull { item ->
        val obj = item as? JsonObject ?: return@mapNotNull null
        val id = resolveCatalogCommandId(obj, app) ?: return@mapNotNull null
        if (id.isBlank() || !id.matches(Regex("[A-Za-z0-9_.-]+"))) return@mapNotNull null
        CraftCommandEntry(
            id = id,
            label = obj.string("label") ?: obj.string("description")?.take(80).orEmpty(),
            params = obj.string("params")
                ?: obj["params"]?.takeIf { it !is JsonPrimitive }?.toString()
                ?: obj["input_schema"]?.toString()
                ?: obj["parameters"]?.toString().orEmpty(),
        )
    }.distinctBy { it.id }
}

private fun parseJsonPayload(raw: String): JsonElement? {
    val trimmed = raw.removePrefix("\uFEFF").trim()
    runCatching { Json.parseToJsonElement(trimmed) }.getOrNull()?.let { return it }
    val arrStart = trimmed.indexOf('[')
    val arrEnd = trimmed.lastIndexOf(']')
    if (arrStart >= 0 && arrEnd > arrStart) {
        runCatching { Json.parseToJsonElement(trimmed.substring(arrStart, arrEnd + 1)) }.getOrNull()?.let { return it }
    }
    val objStart = trimmed.indexOf('{')
    val objEnd = trimmed.lastIndexOf('}')
    if (objStart >= 0 && objEnd > objStart) {
        runCatching { Json.parseToJsonElement(trimmed.substring(objStart, objEnd + 1)) }.getOrNull()?.let { return it }
    }
    return null
}

private fun parseDeckCatalog(raw: String): List<CraftCommandEntry> = raw.removePrefix("\uFEFF").lineSequence()
    .mapNotNull { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return@mapNotNull null
        val match = DECK_LINE.matchEntire(trimmed) ?: return@mapNotNull null
        val id = match.groupValues[1].trim()
        if (id.isEmpty()) null else CraftCommandEntry(id, match.groupValues[2].trim(), match.groupValues[3].trim())
    }
    .toList()

private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun nearestCraftCommandIds(id: String, known: List<CraftCommandEntry>, limit: Int = 3): List<String> {
    if (known.isEmpty()) return emptyList()
    val namespace = id.substringBefore('.')
    return known.mapNotNull { entry ->
        val distance = editDistance(id, entry.id)
        val sameNamespace = entry.id.substringBefore('.') == namespace
        if (sameNamespace || distance <= maxOf(3, id.length / 3)) entry.id to distance else null
    }.sortedBy { it.second }.map { it.first }.distinct().take(limit)
}

private fun editDistance(left: String, right: String): Int {
    var previous = IntArray(right.length + 1) { it }
    left.forEachIndexed { i, a ->
        val current = IntArray(right.length + 1)
        current[0] = i + 1
        right.forEachIndexed { j, b ->
            current[j + 1] = minOf(
                current[j] + 1,
                previous[j + 1] + 1,
                previous[j] + if (a == b) 0 else 1,
            )
        }
        previous = current
    }
    return previous[right.length]
}

private val DECK_LINE = Regex("""^([A-Za-z0-9_.-]+)\s+[—–-]\s+(.+?)(?::\s*(.*))?$""")
