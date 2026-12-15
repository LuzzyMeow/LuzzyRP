package me.rerere.rikkahub.data.bilibili

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BilibiliUrlTest {
    @Test
    fun `parses bvid from url and bare input`() {
        assertEquals(
            "BV1xx411c7mD",
            parseBilibiliTarget("https://www.bilibili.com/video/BV1xx411c7mD").bvid,
        )
        assertEquals("BV1xx411c7mD", parseBilibiliTarget("BV1xx411c7mD").bvid)
        assertEquals(
            "BV1xx411c7mD",
            parseBilibiliTarget("https://m.bilibili.com/video/BV1xx411c7mD?p=2").bvid,
        )
    }

    @Test
    fun `parses av id`() {
        assertEquals(
            170001L,
            parseBilibiliTarget("https://www.bilibili.com/video/av170001").aid,
        )
        assertEquals(170001L, parseBilibiliTarget("av170001").aid)
        assertEquals(170001L, parseBilibiliTarget("AV170001").aid)
    }

    @Test
    fun `rejects unrelated input and embedded ids`() {
        assertThrows(IllegalArgumentException::class.java) {
            parseBilibiliTarget("https://example.com/video")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseBilibiliTarget("https://example.com/video/BV1xx411c7mD")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseBilibiliTarget("https://www.bilibili.com.evil.test/video/BV1xx411c7mD")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseBilibiliTarget("https://b23.tv/BV1xx411c7mD")
        }
    }
}
