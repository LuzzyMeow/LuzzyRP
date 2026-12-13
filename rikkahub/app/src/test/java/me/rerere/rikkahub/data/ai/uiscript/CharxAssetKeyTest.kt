package me.rerere.rikkahub.data.ai.uiscript

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CharxAssetKeyTest {
    @Test
    fun stripsKnownExtensions() {
        assertEquals("背景", CharxImporter.assetKey("背景.png"))
        assertEquals("人物", CharxImporter.assetKey("人物.webp"))
        assertEquals("bgm", CharxImporter.assetKey("bgm.mp3"))
        assertEquals("bgm", CharxImporter.assetKey("bgm.FLAC"))
        assertEquals("clip", CharxImporter.assetKey("clip.webm"))
        assertEquals("font", CharxImporter.assetKey("font.woff2"))
        assertEquals("icon", CharxImporter.assetKey("icon.svg"))
    }

    @Test
    fun keepsNameWithoutKnownExtension() {
        assertEquals("人物", CharxImporter.assetKey("人物"))
        assertEquals("main.bak", CharxImporter.assetKey("main.bak"))
    }

    @Test
    fun reportsExtensionCaseInsensitively() {
        assertEquals(".png", CharxImporter.extensionOf("A.PNG"))
        assertEquals(".flac", CharxImporter.extensionOf("a.FLAC"))
        assertEquals("", CharxImporter.extensionOf("noext"))
    }

    @Test
    fun mapsMimeTypesForAudioVideoAndFonts() {
        assertEquals("video/webm", CharxImporter.mimeTypeOf("a.webm"))
        assertEquals("image/svg+xml", CharxImporter.mimeTypeOf("a.svg"))
        assertEquals("font/woff2", CharxImporter.mimeTypeOf("a.woff2"))
        assertEquals("audio/flac", CharxImporter.mimeTypeOf("a.flac"))
        assertEquals("application/octet-stream", CharxImporter.mimeTypeOf("a.unknownext"))
    }

    @Test
    fun keepsReadablePrefixAndExtension() {
        val name = CharxAssetStore.assetFileName("background_main.png")
        assertTrue(name.startsWith("background_main_"))
        assertTrue(name.endsWith(".png"))
    }

    @Test
    fun separatesCjkNamesThatUsedToCollide() {
        val a = CharxAssetStore.assetFileName("背景.png")
        val b = CharxAssetStore.assetFileName("人物.png")
        assertNotEquals(a, b)
        assertTrue(a.endsWith(".png"))
        assertTrue(b.endsWith(".png"))
    }

    @Test
    fun isStableAndExtensionlessWhenKeyHasNone() {
        assertEquals(CharxAssetStore.assetFileName("背景"), CharxAssetStore.assetFileName("背景"))
        assertTrue(!CharxAssetStore.assetFileName("背景").contains('.'))
    }

    @Test
    fun trimsLongNonAsciiNames() {
        val name = CharxAssetStore.assetFileName("一二三四五六七八九十一二三四五六七八九十一二三四五六七八九十.png")
        assertTrue(name.startsWith("asset_"))
        assertTrue(name.endsWith(".png"))
        assertTrue(name.length < 64)
    }
}
