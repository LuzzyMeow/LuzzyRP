package me.rerere.rikkahub.data.sync.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import me.rerere.rikkahub.data.model.RpMemoryEntry
import kotlin.uuid.Uuid
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LuzzyConfigExtractTest {
    @Test
    fun zipBackupKeepsHeaderAndReadsNestedEntries() {
        val archive = zipOf(
            "backup/settings.json" to """{"assistants":[]}""",
            "backup/database/rikka_hub.db" to "SQLite format 3\u0000payload",
        )
        val workDir = File.createTempFile("luzzy-extract", "").let { file ->
            file.delete()
            file.mkdirs()
            file
        }
        try {
            val extracted = LuzzyConfigMigration.extract({ archive.inputStream() }, workDir)
            assertEquals("""{"assistants":[]}""", extracted.settingsJson)
            assertNotNull(extracted.databaseFile)
            assertTrue(extracted.databaseFile!!.readText().startsWith("SQLite format 3"))
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun sqliteFileIsCopiedIncludingHeader() {
        val database = File.createTempFile("rikka_hub", ".db")
        database.writeBytes("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(512))
        val workDir = File.createTempFile("luzzy-extract", "").let { file ->
            file.delete()
            file.mkdirs()
            file
        }
        try {
            val extracted = LuzzyConfigMigration.extract({ database.inputStream() }, workDir)
            assertNull(extracted.settingsJson)
            assertEquals(database.length(), extracted.databaseFile!!.length())
        } finally {
            database.delete()
            workDir.deleteRecursively()
        }
    }

    private fun zipOf(vararg entries: Pair<String, String>): File {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return File.createTempFile("backup", ".zip").apply { writeBytes(output.toByteArray()) }
    }

    @Test
    fun memoriesOnlyFollowConversationsInsertedByThisImport() {
        val importedConversation = "11111111-1111-4111-8111-111111111111"
        val skippedConversation = "22222222-2222-4222-8222-222222222222"
        val oldAssistant = Uuid.parse("33333333-3333-4333-8333-333333333333")
        val newAssistant = Uuid.parse("44444444-4444-4444-8444-444444444444")

        val kept = RpMemoryEntry(
            id = "memory-kept",
            assistantId = oldAssistant.toString(),
            conversationId = importedConversation,
            memoryNo = 1,
            turn = 1,
            summary = "kept",
        )
        val orphan = RpMemoryEntry(
            id = "memory-orphan",
            assistantId = oldAssistant.toString(),
            conversationId = skippedConversation,
            memoryNo = 1,
            turn = 1,
            summary = "orphan",
        )
        val duplicate = RpMemoryEntry(
            id = "memory-existing",
            assistantId = oldAssistant.toString(),
            conversationId = importedConversation,
            memoryNo = 2,
            turn = 2,
            summary = "duplicate",
        )

        val selected = LuzzyConfigMigration.selectImportedMemories(
            entries = listOf(kept, orphan, duplicate),
            existingIds = setOf("memory-existing"),
            insertedConversationIds = setOf(importedConversation),
            assistantIdMap = mapOf(oldAssistant to newAssistant),
        )

        assertEquals(listOf("memory-kept"), selected.map { it.id })
        assertEquals(newAssistant.toString(), selected.single().assistantId)
    }
}
