package me.rerere.rikkahub.ui.pages.assistant.detail

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import me.rerere.rikkahub.utils.PngCharacterCardReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

class MilianCardImportTest {
    private val cardFile = listOf(
        File("../documents/Milian.png"),
        File("documents/Milian.png"),
    ).firstOrNull { it.exists() }

    @Test
    fun readsCcv3AndMapsWorldBookEntries() {
        assumeTrue("documents/Milian.png is not available", cardFile != null)

        val json = cardFile!!.inputStream().use { PngCharacterCardReader.readCardJson(it) }
        val data = Json.parseToJsonElement(json).jsonObject["data"]!!.jsonObject

        assertEquals("Milian", data["name"]!!.toString().trim('"'))

        val books = parseLorebooks(data, "Milian")
        assertEquals(1, books.size)
        assertTrue(books.single().enabled)
        val entries = books.single().entries
        assertEquals(2, entries.size)
        assertEquals(listOf("세계관", "어머니 필모그래피"), entries.map { it.name })
        assertTrue(entries.all { it.enabled })
        assertTrue(entries.all { it.constantActive })
        assertTrue(entries.all { it.priority == 100 })
    }

    @Test
    fun readsOnlyRequestedCardAssetChunk() {
        assumeTrue("documents/Milian.png is not available", cardFile != null)

        val chunks = cardFile!!.inputStream().use {
            PngCharacterCardReader.readTextChunks(it) { key ->
                key == "chara-ext-asset_:1"
            }
        }

        assertEquals(setOf("chara-ext-asset_:1"), chunks.keys)
        val bytes = Base64.getDecoder().decode(
            chunks.getValue("chara-ext-asset_:1").filterNot(Char::isWhitespace)
        )
        assertTrue(bytes.isNotEmpty())
    }
}
