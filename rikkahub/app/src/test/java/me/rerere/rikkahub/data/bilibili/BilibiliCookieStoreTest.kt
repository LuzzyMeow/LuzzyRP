package me.rerere.rikkahub.data.bilibili

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliCookieStoreTest {
    @Test
    fun `keeps auth and device cookies but drops write tokens`() {
        val cookie = minimalBilibiliCookies(
            "SESSDATA=session; bili_jct=csrf; DedeUserID=42; buvid3=device; _uuid=uuid",
        )

        assertTrue(cookie.contains("SESSDATA=session"))
        assertTrue(cookie.contains("DedeUserID=42"))
        assertTrue(cookie.contains("buvid3=device"))
        assertTrue(cookie.contains("_uuid=uuid"))
        assertFalse(cookie.contains("bili_jct"))
    }
}
