package me.rerere.rikkahub.utils

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.InflaterInputStream

object PngCharacterCardReader {
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )
    private const val MAX_CHUNK_BYTES = 32 * 1024 * 1024

    data class CardData(
        val json: String,
        val textChunks: Map<String, String>,
    )

    fun readCard(context: Context, uri: Uri): CardData =
        context.contentResolver.openInputStream(uri)?.use { input ->
            readCard(input)
        } ?: error("cannot_open_character_card")

    fun readCardJson(context: Context, uri: Uri): String {
        return readCard(context, uri).json
    }

    internal fun readCardJson(input: java.io.InputStream): String {
        return readCard(input).json
    }

    internal fun readCard(input: java.io.InputStream): CardData {
        return readCard(input) { true }
    }

    internal fun readCard(
        input: java.io.InputStream,
        keepChunk: (String) -> Boolean,
    ): CardData {
        val chunks = readTextChunks(input, keepChunk)

        val preferredKeys = listOf("ccv3", "chara", "chara_card_v3")
        preferredKeys.forEach { key ->
            chunks[key]?.let { return CardData(decodePayload(it), chunks) }
        }
        chunks.entries
            .firstOrNull { it.key.startsWith("chara", ignoreCase = true) }
            ?.let { return CardData(decodePayload(it.value), chunks) }

        error("no_character_data")
    }

    internal fun readTextChunks(
        input: java.io.InputStream,
        keepChunk: (String) -> Boolean = { true },
    ): Map<String, String> {
        val stream = DataInputStream(BufferedInputStream(input))
        val signature = ByteArray(PNG_SIGNATURE.size)
        stream.readFully(signature)
        require(signature.contentEquals(PNG_SIGNATURE)) { "not_a_png" }

        val chunks = linkedMapOf<String, String>()
        while (true) {
            val length = try {
                stream.readInt()
            } catch (_: EOFException) {
                break
            }
            require(length in 0..MAX_CHUNK_BYTES) { "invalid_png_chunk" }
            val typeBytes = ByteArray(4)
            stream.readFully(typeBytes)
            val payload = ByteArray(length)
            stream.readFully(payload)
            stream.skipFully(4)

            when (String(typeBytes, StandardCharsets.US_ASCII)) {
                "tEXt" -> {
                    if (keepChunk(textChunkKey(payload) ?: "")) {
                        readTextChunk(payload)?.let { (key, value) -> chunks[key] = value }
                    }
                }

                "zTXt" -> {
                    if (keepChunk(textChunkKey(payload) ?: "")) {
                        readCompressedTextChunk(payload)?.let { (key, value) -> chunks[key] = value }
                    }
                }

                "iTXt" -> {
                    if (keepChunk(textChunkKey(payload) ?: "")) {
                        readInternationalTextChunk(payload)?.let { (key, value) -> chunks[key] = value }
                    }
                }
            }
        }
        return chunks
    }

    private fun textChunkKey(payload: ByteArray): String? {
        val separator = payload.indexOf(0)
        if (separator <= 0) return null
        return String(payload, 0, separator, StandardCharsets.ISO_8859_1)
    }

    private fun readTextChunk(payload: ByteArray): Pair<String, String>? {
        val separator = payload.indexOf(0)
        if (separator <= 0) return null
        val key = String(payload, 0, separator, StandardCharsets.ISO_8859_1)
        val value = String(payload, separator + 1, payload.size - separator - 1, StandardCharsets.ISO_8859_1)
        return key to value
    }

    private fun readCompressedTextChunk(payload: ByteArray): Pair<String, String>? {
        val separator = payload.indexOf(0)
        if (separator <= 0 || separator + 2 > payload.size) return null
        val key = String(payload, 0, separator, StandardCharsets.ISO_8859_1)
        require(payload[separator + 1].toInt() == 0) { "unsupported_png_compression" }
        val compressed = payload.copyOfRange(separator + 2, payload.size)
        val value = inflate(compressed).toString(StandardCharsets.ISO_8859_1)
        return key to value
    }

    private fun readInternationalTextChunk(payload: ByteArray): Pair<String, String>? {
        var cursor = 0
        fun readUntilZero(): String {
            val start = cursor
            while (cursor < payload.size && payload[cursor].toInt() != 0) cursor++
            val value = String(payload, start, cursor - start, StandardCharsets.UTF_8)
            if (cursor < payload.size) cursor++
            return value
        }

        val key = readUntilZero()
        if (key.isEmpty() || cursor + 2 > payload.size) return null
        val compressed = payload[cursor].toInt() == 1
        val compressionMethod = payload[cursor + 1].toInt()
        cursor += 2
        require(!compressed || compressionMethod == 0) { "unsupported_png_compression" }
        readUntilZero()
        readUntilZero()
        val textBytes = payload.copyOfRange(cursor, payload.size)
        val value = if (compressed) {
            inflate(textBytes).toString(StandardCharsets.UTF_8)
        } else {
            String(textBytes, StandardCharsets.UTF_8)
        }
        return key to value
    }

    private fun inflate(bytes: ByteArray): ByteArray {
        InflaterInputStream(ByteArrayInputStream(bytes)).use { input ->
            ByteArrayOutputStream().use { output ->
                input.copyTo(output)
                return output.toByteArray()
            }
        }
    }

    private fun decodePayload(raw: String): String {
        var value = raw.trim()
        if (value.startsWith("[chara:", ignoreCase = true)) {
            value = value.substringAfter(':').substringBeforeLast(']').trim()
        }
        if (value.startsWith("{")) return value

        val compact = value.filterNot { it.isWhitespace() }
        val padded = compact + "=".repeat((4 - compact.length % 4).mod(4))
        val decoders = listOf(
            Base64.getDecoder(),
            Base64.getUrlDecoder(),
            Base64.getMimeDecoder(),
        )
        decoders.forEach { decoder ->
            runCatching {
                String(decoder.decode(padded), StandardCharsets.UTF_8)
            }.getOrNull()
                ?.takeIf { it.trimStart().startsWith("{") }
                ?.let { return it }
        }

        val start = value.indexOf('{')
        val end = value.lastIndexOf('}')
        if (start in 0 until end) return value.substring(start, end + 1)
        error("no_character_json")
    }

    private fun ByteArray.indexOf(value: Int): Int {
        for (index in indices) {
            if (this[index].toInt() == value) return index
        }
        return -1
    }

    private fun DataInputStream.skipFully(count: Int) {
        var remaining = count
        val buffer = ByteArray(minOf(remaining, 256).coerceAtLeast(1))
        while (remaining > 0) {
            val read = read(buffer, 0, minOf(buffer.size, remaining))
            if (read < 0) throw EOFException()
            remaining -= read
        }
    }
}
