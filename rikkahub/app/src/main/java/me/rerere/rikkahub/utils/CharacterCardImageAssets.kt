package me.rerere.rikkahub.utils

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

private data class CardAssetRef(
    val name: String,
    val index: String?,
    val embedded: String?,
    val ext: String,
)

private data class CardAssetDescriptor(
    val assets: Map<String, CardAssetRef>,
)

object CharacterCardImageAssets {
    private val descriptors = ConcurrentHashMap<String, CardAssetDescriptor>()
    private val resolved = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

    suspend fun resolve(
        context: Context,
        source: String,
        requestedNames: Set<String>,
    ): Map<String, String> = withContext(Dispatchers.IO) {
        if (source.isBlank() || requestedNames.isEmpty()) return@withContext emptyMap()

        val result = linkedMapOf<String, String>()
        val cache = resolved[source]
        requestedNames.forEach { name ->
            cache?.get(name)
                ?.takeIf(::isUsableFileUrl)
                ?.let { result[name] = it }
        }
        val missing = requestedNames.filterNot(result::containsKey)
        if (missing.isEmpty()) return@withContext result

        val descriptor = descriptors[source]
            ?: readDescriptor(context, source)?.also { descriptors[source] = it }
            ?: return@withContext result
        val refs = missing.mapNotNull { descriptor.assets[it] }
        if (refs.isEmpty()) return@withContext result

        val directory = File(context.filesDir, "card-image-assets").apply { mkdirs() }
        val newFiles = extractAssets(context, source, refs)
        if (newFiles.isEmpty()) return@withContext result

        val sourceCache = resolved.computeIfAbsent(source) { ConcurrentHashMap() }
        val cacheExt = source.hashCode().toString().replace('-', 'n')
        newFiles.forEach { (name, asset) ->
            val fileName = "${cacheExt}_${asset.index ?: name.hashCode()}.${asset.ext}"
            val file = File(directory, fileName)
            if (!file.exists() || file.length() == 0L) {
                runCatching { file.writeBytes(asset.bytes) }.getOrNull() ?: return@forEach
            }
            val url = Uri.fromFile(file).toString()
            sourceCache[name] = url
            result[name] = url
        }
        result
    }

    private data class ExtractedAsset(
        val index: String?,
        val bytes: ByteArray,
        val ext: String,
    )

    private fun extractAssets(
        context: Context,
        source: String,
        refs: List<CardAssetRef>,
    ): Map<String, ExtractedAsset> {
        val indexedRefs = refs.filter { it.index != null }
        val chunkKeys = indexedRefs.mapTo(HashSet()) { "chara-ext-asset_:${it.index}" }
        val chunks = if (chunkKeys.isEmpty()) {
            emptyMap()
        } else {
            openImage(context, source)?.use { input ->
                PngCharacterCardReader.readTextChunks(input) { it in chunkKeys }
            }.orEmpty()
        }

        return refs.mapNotNull { ref ->
            val bytes = ref.embedded?.let(::decodeAsset)
                ?: ref.index?.let { chunks["chara-ext-asset_:$it"] }?.let(::decodeAsset)
            bytes?.takeIf { it.isNotEmpty() }?.let {
                ref.name to ExtractedAsset(ref.index, it, ref.ext)
            }
        }.toMap()
    }

    private fun readDescriptor(context: Context, source: String): CardAssetDescriptor? {
        val input = openImage(context, source) ?: return null
        val card = runCatching {
            input.use {
                PngCharacterCardReader.readCard(it) { key ->
                    key == "ccv3" || (key.startsWith("chara") && !key.startsWith("chara-ext-"))
                }
            }
        }.getOrNull() ?: return null
        val root = runCatching {
            Json.parseToJsonElement(card.json).jsonObject
        }.getOrNull() ?: return null
        val data = root["data"]?.jsonObject ?: root
        val assets = data["assets"] as? JsonArray ?: return CardAssetDescriptor(emptyMap())

        val refs = assets.mapNotNull { element ->
            val asset = element as? JsonObject ?: return@mapNotNull null
            val name = asset.text("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val uri = asset.text("uri")?.trim().orEmpty()
            val index = uri.substringAfter("__asset:", "")
                .takeIf { it.isNotBlank() && it.all { character -> character in '0'..'9' } }
            val embedded = uri.takeIf { it.startsWith("data:image/", ignoreCase = true) }
            if (index == null && embedded == null) return@mapNotNull null
            val ext = asset.text("ext")
                ?.takeIf { it.isNotBlank() }
                ?.replace(Regex("[^A-Za-z0-9]"), "")
                ?.takeIf { it.isNotBlank() }
                ?: "webp"
            name to CardAssetRef(name, index, embedded, ext)
        }.toMap()

        return CardAssetDescriptor(refs)
    }

    private fun openImage(context: Context, source: String): java.io.InputStream? {
        val uri = runCatching { Uri.parse(source) }.getOrNull() ?: return null
        return when (uri.scheme?.lowercase()) {
            "content" -> context.contentResolver.openInputStream(uri)
            "file" -> uri.path?.let { runCatching { File(it).inputStream() }.getOrNull() }
            null -> runCatching { File(source).inputStream() }.getOrNull()
            else -> null
        }
    }

    private fun isUsableFileUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (uri.scheme != "file") return true
        val file = uri.path?.let(::File) ?: return false
        return file.isFile && file.length() > 0L
    }

    private fun decodeAsset(value: String): ByteArray? {
        val encoded = value.trim()
            .substringAfter("base64,", value.trim())
            .filterNot { it.isWhitespace() }
        if (encoded.isEmpty()) return null
        return runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
    }
}

private fun JsonObject.text(key: String): String? =
    (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
