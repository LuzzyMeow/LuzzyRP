package me.rerere.rikkahub.data.ai.uiscript

import me.rerere.rikkahub.utils.CharxJpegArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CharxSampleSmokeTest {
    @Test
    fun realCharxSampleParses() {
        val file = File("C:/Users/Administrator/Desktop/CharX Embeded Jpeg.jpeg")
        if (!file.isFile) {
            println("SMOKE: sample missing, skipped")
            return
        }
        val archive = CharxJpegArchive.open(file)
        assertNotNull("archive should open", archive)
        archive!!
        println("SMOKE entries=" + archive.entries.size + " isCharx=" + archive.isCharx)
        assertTrue(archive.isCharx)

        val cardJson = String(archive.read("card.json")!!, Charsets.UTF_8)
        println("SMOKE cardJson=" + cardJson.length)
        val moduleBytes = archive.read("module.risum")
        assertNotNull(moduleBytes)
        println("SMOKE moduleBytes=" + moduleBytes!!.size)

        val map = File("src/main/assets/risu/rpack_map.bin").readBytes().copyOfRange(256, 512)
        val decoded = RisuModuleCodec.decodeRpack(moduleBytes, map)
        assertNotNull("rpack should decode", decoded)
        println("SMOKE decoded=" + decoded!!.length)

        val module = RisuModuleCodec.parse(decoded)
        assertNotNull("module should parse", module)
        module!!
        println("SMOKE module.name=" + module.name)
        println("SMOKE regexRules=" + module.regexRules.size)
        println("SMOKE lorebookEntries=" + module.lorebookEntries.size)
        println("SMOKE triggerLuaChars=" + module.triggerLua.length)
        assertEquals(64, module.regexRules.size)
        assertTrue(module.triggerLua.length > 100)
        assertTrue(module.lorebookEntries.isNotEmpty())

        val first = archive.entries.keys.firstOrNull { it.startsWith("assets/") }
        println("SMOKE firstAsset=" + first)
        assertNotNull(first)
        val bytes = archive.read(first!!)
        println("SMOKE firstAssetBytes=" + (bytes?.size ?: -1))
    }
}
