package me.rerere.rikkahub.ui.pages.assistant.detail

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.uiscript.UiScriptImporter
import me.rerere.rikkahub.ui.components.message.cardImageNameMetadata
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantMemoryMode
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.InjectionPosition
import me.rerere.rikkahub.data.model.Lorebook
import me.rerere.rikkahub.data.model.PromptInjection
import me.rerere.rikkahub.data.model.UiScript
import me.rerere.rikkahub.data.model.withRpCardDefaults
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.utils.PngCharacterCardReader
import me.rerere.rikkahub.utils.jsonPrimitiveOrNull
import me.rerere.ui.toast.ToastType
import org.koin.compose.koinInject
import java.util.Base64
import kotlin.uuid.Uuid

@Composable
fun AssistantImporter(
    modifier: Modifier = Modifier,
    onUpdate: (Assistant) -> Unit,
) {
    var pendingImport by remember { mutableStateOf<((AssistantMemoryMode) -> Unit)?>(null) }
    var pendingChoice by remember { mutableStateOf<AssistantMemoryMode?>(null) }

    MemoryChoiceDialog(
        show = pendingImport != null,
        selected = pendingChoice,
        onSelect = { pendingChoice = it },
        onConfirm = {
            pendingImport?.invoke(pendingChoice ?: return@MemoryChoiceDialog)
            pendingImport = null
            pendingChoice = null
        },
        onDismiss = {
            pendingImport = null
            pendingChoice = null
        },
    )

    fun chooseMemoryThenImport(onResult: (Assistant, AssistantMemoryMode) -> Unit): (Assistant) -> Unit = { assistant ->
        pendingChoice = null
        pendingImport = { mode ->
            onResult(assistant.copy(memoryMode = mode, memoryModeChosen = true), mode)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        SillyTavernImporter(
            onImport = chooseMemoryThenImport { assistant, _ ->
                onUpdate(assistant)
            },
        )
    }
}

@Composable
private fun SillyTavernImporter(
    onImport: (Assistant) -> Unit
) {
    val context = LocalContext.current
    val filesManager: FilesManager = koinInject()
    val settingsStore: SettingsStore = koinInject()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    var isLoading by remember { mutableStateOf(false) }

    fun handleUri(uri: Uri) {
        isLoading = true
        scope.launch {
            try {
                runCatching {
                    importAssistantFromUri(
                        context = context,
                        uri = uri,
                        onImport = onImport,
                        filesManager = filesManager,
                        settingsStore = settingsStore,
                    )
                }.onFailure { exception ->
                    exception.printStackTrace()
                    toaster.show(
                        message = exception.message ?: context.getString(R.string.assistant_importer_import_failed),
                        type = ToastType.Error,
                    )
                }
            } finally {
                isLoading = false
            }
        }
    }

    val pngPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(::handleUri) }

    val jsonPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(::handleUri) }

    val charxPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(::handleUri) }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = {
                pngPickerLauncher.launch(arrayOf("image/png"))
            },
            enabled = !isLoading
        ) {
            AutoAIIcon(name = "tavern", modifier = Modifier.padding(end = 8.dp))
            Text(
                text = if (isLoading) {
                    stringResource(R.string.assistant_importer_importing)
                } else {
                    stringResource(R.string.assistant_importer_import_tavern_png)
                }
            )
        }

        OutlinedButton(
            onClick = {
                jsonPickerLauncher.launch(arrayOf("application/json"))
            },
            enabled = !isLoading
        ) {
            AutoAIIcon(name = "tavern", modifier = Modifier.padding(end = 8.dp))
            Text(
                text = if (isLoading) {
                    stringResource(R.string.assistant_importer_importing)
                } else {
                    stringResource(R.string.assistant_importer_import_tavern_json)
                }
            )
        }

        OutlinedButton(
            onClick = {
                charxPickerLauncher.launch(
                    arrayOf("image/jpeg", "image/jpg", "application/zip", "application/octet-stream")
                )
            },
            enabled = !isLoading
        ) {
            AutoAIIcon(name = "tavern", modifier = Modifier.padding(end = 8.dp))
            Text(
                text = if (isLoading) {
                    stringResource(R.string.assistant_importer_importing)
                } else {
                    stringResource(R.string.assistant_importer_import_charx_jpeg)
                }
            )
        }
    }
}

private data class ImportResult(
    val assistant: Assistant,
    val lorebooks: List<Lorebook>,
    val uiScript: UiScript? = null,
)

private suspend fun importAssistantFromUri(
    context: Context,
    uri: Uri,
    onImport: (Assistant) -> Unit,
    filesManager: FilesManager,
    settingsStore: SettingsStore,
) {
    val mime = withContext(Dispatchers.IO) { filesManager.getFileMimeType(uri) }
    // CharX 的 mime 不可信：zip 形态是 application/octet-stream，普通照片也是 image/jpeg，只能看包里有没有 card.json
    val isCharxCandidate = mime != "image/png" && mime != "application/json" &&
        mime != "text/json" && mime != "text/plain"
    if (isCharxCandidate) {
        if (importCharx(context, uri, onImport, filesManager, settingsStore)) return
        if (mime != null && mime.startsWith("image/")) {
            importPlainImage(context, uri, onImport, filesManager)
            return
        }
    }
    val (jsonString, background, imageAssets) = withContext(Dispatchers.IO) {
        when (mime) {
            "image/png" -> {
                val card = PngCharacterCardReader.readCard(context, uri)
                val copied = filesManager.createChatFilesByContents(listOf(uri)).firstOrNull()?.toString()
                val root = Json.parseToJsonElement(card.json).jsonObject
                val assets = saveCardImageAssets(root, card.textChunks, filesManager)
                Triple(card.json, copied, assets)
            }

            "application/json", "text/json", "text/plain" -> {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()
                    ?.use { it.readText() }
                    ?: error(context.getString(R.string.assistant_importer_read_json_failed))
                Triple(json, null, emptyMap())
            }

            else -> error(context.getString(R.string.assistant_importer_unsupported_file_type, mime ?: "unknown"))
        }
    }

    val root = Json.parseToJsonElement(jsonString).jsonObject
    val result = parseAssistant(context, root, background, imageAssets)
    persistImport(settingsStore, result)
    onImport(result.assistant)
}

/** 不带 card.json 的普通图片按普通角色导入：图片即头像 */
private suspend fun importPlainImage(
    context: Context,
    uri: Uri,
    onImport: (Assistant) -> Unit,
    filesManager: FilesManager,
) {
    val (avatar, name) = withContext(Dispatchers.IO) {
        val copied = filesManager.createChatFilesByContents(listOf(uri)).firstOrNull()?.toString()
        val fileName = filesManager.getFileNameFromUri(uri)?.substringBeforeLast('.').orEmpty()
        copied to fileName.ifBlank { "Character" }
    }
    if (avatar == null) {
        error(context.getString(R.string.assistant_importer_import_failed))
    }
    onImport(
        Assistant(
            name = name,
            avatar = Avatar.Image(avatar),
            background = avatar,
        ).withRpCardDefaults()
    )
}

/** 返回 false 表示这个文件不是 CharX，调用方继续按 mime 走普通导入 */
private suspend fun importCharx(
    context: Context,
    uri: Uri,
    onImport: (Assistant) -> Unit,
    filesManager: FilesManager,
    settingsStore: SettingsStore,
): Boolean {
    val imported = UiScriptImporter.importCharx(context, uri, filesManager) ?: return false
    val root = Json.parseToJsonElement(imported.cardJson).jsonObject
    val result = parseAssistant(
        context = context,
        root = root,
        background = imported.avatarUri,
        imageAssets = imported.imageAssets,
    )
    // card.json 的 character_book 与 module.risum 的 lorebook 是同一份内容，优先用前者，避免导入出两本重复世界书
    val lorebooks = if (result.lorebooks.isNotEmpty()) {
        result.lorebooks
    } else {
        imported.lorebook?.let { listOf(it) } ?: emptyList()
    }
    val script = imported.uiScript
    val assistant = result.assistant.copy(
        lorebookIds = result.assistant.lorebookIds + lorebooks.map { it.id },
        uiScriptIds = script?.let { result.assistant.uiScriptIds + it.id } ?: result.assistant.uiScriptIds,
    )
    val bound = result.copy(assistant = assistant, lorebooks = lorebooks, uiScript = script)
    persistImport(settingsStore, bound)
    onImport(bound.assistant)
    return true
}

private suspend fun persistImport(settingsStore: SettingsStore, result: ImportResult) {
    val script = result.uiScript
    if (result.lorebooks.isEmpty() && script == null) return
    settingsStore.update { settings ->
        val existingLorebookIds = settings.lorebooks.mapTo(HashSet()) { it.id }
        val existingScriptIds = settings.uiScripts.mapTo(HashSet()) { it.id }
        settings.copy(
            lorebooks = settings.lorebooks + result.lorebooks.filter { it.id !in existingLorebookIds },
            uiScripts = if (script != null && script.id !in existingScriptIds) {
                settings.uiScripts + script
            } else {
                settings.uiScripts
            },
        )
    }
}

private fun parseAssistant(
    context: Context,
    root: JsonObject,
    background: String?,
    imageAssets: Map<String, String>,
): ImportResult {
    val data = root["data"]?.jsonObject ?: root
    val name = data.text("name")
        ?: error(context.getString(R.string.assistant_importer_missing_name_field))
    val description = data.text("description")
    val firstMessage = data.text("first_mes")
    val system = data.text("system_prompt")
    val personality = data.text("personality")
    val scenario = data.text("scenario")
    val exampleDialogue = data.text("mes_example")
    val postHistory = data.text("post_history_instructions")

    val prompt = buildString {
        appendLine("You are roleplaying as $name.")
        appendLine()
        if (!system.isNullOrBlank()) {
            appendLine(system)
            appendLine()
        }
        appendLine("## Description of the character")
        appendLine(description ?: "Empty")
        appendLine()
        appendLine("## Personality of the character")
        appendLine(personality ?: "Empty")
        appendLine()
        appendLine("## Scenario")
        appendLine(scenario ?: "Empty")
        if (!exampleDialogue.isNullOrBlank()) {
            appendLine()
            appendLine("## Example dialogue")
            appendLine(exampleDialogue)
        }
        if (!postHistory.isNullOrBlank()) {
            appendLine()
            appendLine("## Post-history instructions")
            appendLine(postHistory)
        }
    }

    val lorebooks = parseLorebooks(data, name)
    val assistant = Assistant(
        name = name,
        avatar = background?.let { Avatar.Image(it) } ?: Avatar.Dummy,
        systemPrompt = prompt,
        presetMessages = buildPresetMessages(firstMessage, imageAssets, background),
        background = background,
        imageAssets = imageAssets,
        lorebookIds = lorebooks.mapTo(linkedSetOf()) { it.id },
    ).withRpCardDefaults()
    return ImportResult(assistant = assistant, lorebooks = lorebooks)
}

private val CARD_IMAGE_PLACEHOLDER = Regex("""<img\s*=\s*"([^"]+)"\s*/?>""", RegexOption.IGNORE_CASE)

private fun buildPresetMessages(
    text: String?,
    imageAssets: Map<String, String>,
    fallbackImage: String?,
): List<UIMessage> {
    if (text.isNullOrBlank()) return emptyList()

    val parts = buildList {
        var cursor = 0
        CARD_IMAGE_PLACEHOLDER.findAll(text).forEach { match ->
            val before = text.substring(cursor, match.range.first)
            if (before.isNotBlank()) add(UIMessagePart.Text(before))
            val name = match.groupValues[1]
            val url = imageAssets[name] ?: fallbackImage
            if (url != null) {
                add(UIMessagePart.Image(url, cardImageNameMetadata(name)))
            } else {
                add(UIMessagePart.Text(match.value))
            }
            cursor = match.range.last + 1
        }
        val tail = text.substring(cursor)
        if (tail.isNotBlank()) add(UIMessagePart.Text(tail))
    }

    return if (parts.isEmpty()) emptyList() else {
        listOf(UIMessage(role = MessageRole.ASSISTANT, parts = parts))
    }
}

private fun saveCardImageAssets(
    root: JsonObject,
    chunks: Map<String, String>,
    filesManager: FilesManager,
): Map<String, String> {
    val data = root["data"]?.jsonObject ?: root
    val references = mutableSetOf<String>()
    collectImageReferences(data, references)
    if (references.isEmpty()) return emptyMap()

    val assets = data["assets"]?.jsonArray ?: return emptyMap()
    val result = linkedMapOf<String, String>()
    assets.mapNotNull { it as? JsonObject }.forEach { asset ->
        val name = asset.text("name")?.takeIf { it in references } ?: return@forEach
        val uri = asset.text("uri") ?: return@forEach
        val ext = asset.text("ext")?.takeIf { it.isNotBlank() } ?: "webp"
        val index = uri.substringAfter("__asset:", "").takeIf { it.isNotBlank() } ?: return@forEach
        val encoded = chunks["chara-ext-asset_:$index"] ?: return@forEach
        val bytes = decodeAsset(encoded) ?: return@forEach
        val saved = filesManager.createChatFilesByByteArrays(
            byteArrays = listOf(bytes),
            displayName = "$name.$ext",
            mimeType = "image/$ext",
        ).firstOrNull()?.toString() ?: return@forEach
        result[name] = saved
    }
    return result
}

private fun collectImageReferences(element: JsonElement, output: MutableSet<String>) {
    when (element) {
        is JsonObject -> element.values.forEach { collectImageReferences(it, output) }
        is JsonArray -> element.forEach { collectImageReferences(it, output) }
        is JsonPrimitive -> if (element.isString) {
            CARD_IMAGE_PLACEHOLDER.findAll(element.content).forEach { output += it.groupValues[1] }
        }
    }
}

private fun decodeAsset(value: String): ByteArray? {
    val encoded = value.trim()
        .substringAfter("base64,", value.trim())
        .filterNot { it.isWhitespace() }
    if (encoded.isEmpty()) return null
    return runCatching {
        Base64.getDecoder().decode(encoded)
    }.getOrNull()
}

internal fun parseLorebooks(data: JsonObject, assistantName: String): List<Lorebook> {
    val book = data["character_book"]?.jsonObject ?: return emptyList()
    val entries = when (val rawEntries = book["entries"]) {
        is JsonArray -> rawEntries.mapNotNull { it as? JsonObject }
        is JsonObject -> rawEntries.values.mapNotNull { it as? JsonObject }
        else -> emptyList()
    }.mapIndexedNotNull { index, entry ->
        parseLorebookEntry(entry, index)
    }
    if (entries.isEmpty()) return emptyList()

    val bookName = book.text("name")?.takeIf { it.isNotBlank() } ?: "$assistantName 世界书"
    return listOf(
        Lorebook(
            id = Uuid.random(),
            name = bookName,
            description = book.text("description").orEmpty(),
            enabled = true,
            entries = entries,
        )
    )
}

private fun parseLorebookEntry(entry: JsonObject, index: Int): PromptInjection.RegexInjection? {
    val content = entry.text("content")?.takeIf { it.isNotBlank() } ?: return null
    val keys = entry.stringList("keys") + entry.stringList("key")
    val enabled = (entry.boolean("enabled") ?: true) && !(entry.boolean("disable") ?: false)
    val extension = entry["extensions"] as? JsonObject
    val name = entry.text("comment")?.takeIf { it.isNotBlank() }
        ?: entry.text("name")?.takeIf { it.isNotBlank() }
        ?: keys.firstOrNull()
        ?: "Entry ${index + 1}"

    return PromptInjection.RegexInjection(
        id = Uuid.random(),
        name = name,
        enabled = enabled,
        priority = entry.int("insertion_order") ?: entry.int("order") ?: 100,
        position = mapPosition(entry["position"] ?: extension?.get("position")),
        content = content,
        injectDepth = entry.int("depth") ?: 4,
        role = MessageRole.SYSTEM,
        keywords = keys,
        useRegex = false,
        caseSensitive = entry.boolean("case_sensitive") ?: entry.boolean("caseSensitive") ?: false,
        scanDepth = entry.int("scan_depth") ?: entry.int("scanDepth") ?: 4,
        constantActive = entry.boolean("constant") ?: false,
    )
}

private fun mapPosition(value: JsonElement?): InjectionPosition {
    val text = (value as? JsonPrimitive)?.contentOrNull
    return when {
        text?.toIntOrNull() == 0 -> InjectionPosition.BEFORE_SYSTEM_PROMPT
        text?.toIntOrNull() == 1 -> InjectionPosition.AFTER_SYSTEM_PROMPT
        text?.toIntOrNull() == 2 || text?.toIntOrNull() == 3 -> InjectionPosition.TOP_OF_CHAT
        text?.toIntOrNull() == 4 -> InjectionPosition.AT_DEPTH
        text?.contains("before", ignoreCase = true) == true -> InjectionPosition.BEFORE_SYSTEM_PROMPT
        text?.contains("after", ignoreCase = true) == true -> InjectionPosition.AFTER_SYSTEM_PROMPT
        text?.contains("top", ignoreCase = true) == true -> InjectionPosition.TOP_OF_CHAT
        text?.contains("bottom", ignoreCase = true) == true -> InjectionPosition.BOTTOM_OF_CHAT
        text?.contains("depth", ignoreCase = true) == true -> InjectionPosition.AT_DEPTH
        else -> InjectionPosition.AFTER_SYSTEM_PROMPT
    }
}

private fun JsonObject.text(key: String): String? =
    this[key]?.jsonPrimitiveOrNull?.contentOrNull

private fun JsonObject.int(key: String): Int? =
    this[key]?.jsonPrimitiveOrNull?.intOrNull
        ?: this[key]?.jsonPrimitiveOrNull?.contentOrNull?.toIntOrNull()

private fun JsonObject.boolean(key: String): Boolean? =
    this[key]?.jsonPrimitiveOrNull?.booleanOrNull
        ?: this[key]?.jsonPrimitiveOrNull?.contentOrNull?.toBooleanStrictOrNull()

private fun JsonObject.stringList(key: String): List<String> {
    return when (val value = this[key]) {
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> listOfNotNull(value.contentOrNull)
        else -> emptyList()
    }.filter { it.isNotBlank() }
}
