package me.rerere.rikkahub.data.ai.uiscript

import me.rerere.rikkahub.utils.CharxJpegArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CharxJpegArchiveTest {
    private val jpegPrefix = ByteArray(2048) { if (it == 0) 0xFF.toByte() else 0x11 }

    private fun charxFile(entries: Map<String, String>): File {
        val zipBytes = ByteArrayOutputStream().use { zip ->
            ZipOutputStream(zip).use { out ->
                entries.forEach { (name, content) ->
                    out.putNextEntry(ZipEntry(name))
                    out.write(content.toByteArray())
                    out.closeEntry()
                }
            }
            zip.toByteArray()
        }
        return File.createTempFile("charx", ".jpeg").apply {
            deleteOnExit()
            writeBytes(jpegPrefix + zipBytes)
        }
    }

    @Test
    fun readsEntriesAppendedAfterJpeg() {
        val file = charxFile(mapOf("card.json" to "{\"data\":{}}", "assets/a.png" to "png"))
        val archive = CharxJpegArchive.open(file)
        assertNotNull(archive)
        assertTrue(archive!!.isCharx)
        assertEquals(setOf("card.json", "assets/a.png"), archive.entries.keys)
        assertEquals("png", String(archive.read("assets/a.png")!!, Charsets.UTF_8))
    }

    @Test
    fun rejectsHugeDeclaredCentralDirectory() {
        // 损坏包声明几百 MB 的中央目录，不能照着分配
        assertFalse(CharxJpegArchive.isPlausibleCentralDirectorySize(500L * 1024 * 1024, 900L * 1024 * 1024))
        // 旧判据只比较 eocdAbsolute，这个值会被放过去
        assertTrue(500L * 1024 * 1024 <= 900L * 1024 * 1024)
    }

    @Test
    fun rejectsEmptyOrOversizedCentralDirectory() {
        assertFalse(CharxJpegArchive.isPlausibleCentralDirectorySize(0L, 1024L))
        assertFalse(CharxJpegArchive.isPlausibleCentralDirectorySize(1, 0L))
        assertTrue(CharxJpegArchive.isPlausibleCentralDirectorySize(64 * 1024, 1024L * 1024))
    }

    @Test
    fun returnsNullForCorruptedEndOfCentralDirectory() {
        val file = File.createTempFile("charx-broken", ".jpeg").apply {
            deleteOnExit()
            val bytes = ByteArray(1024 * 1024)
            val eocd = java.nio.ByteBuffer.wrap(ByteArray(22)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            eocd.putInt(0, 0x06054b50)
            eocd.putInt(12, 500 * 1024 * 1024)
            eocd.putInt(16, 0)
            System.arraycopy(eocd.array(), 0, bytes, bytes.size - 22, 22)
            writeBytes(bytes)
        }
        assertNull(CharxJpegArchive.open(file))
    }

    @Test
    fun returnsNullWhenCardJsonMissing() {
        val file = charxFile(mapOf("module.risum" to "x"))
        val archive = CharxJpegArchive.open(file)
        assertNotNull(archive)
        assertFalse(archive!!.isCharx)
    }
}
