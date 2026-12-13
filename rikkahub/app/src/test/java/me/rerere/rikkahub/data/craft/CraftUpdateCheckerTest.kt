package me.rerere.rikkahub.data.craft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CraftUpdateCheckerTest {

    @Test
    fun `manifest urls prefer domestic mirrors and end with direct raw`() {
        val urls = CraftUpdateChecker.resolveManifestUrls()

        assertEquals(5, urls.size)
        assertEquals(
            "https://gh.nxnow.top/${CraftUpdateChecker.REMOTE_MANIFEST_URL}",
            urls.first(),
        )
        assertEquals(
            "https://cdn.gh-proxy.com/${CraftUpdateChecker.REMOTE_MANIFEST_URL}",
            urls[1],
        )
        assertEquals(
            "https://gh-proxy.com/${CraftUpdateChecker.REMOTE_MANIFEST_URL}",
            urls[2],
        )
        assertEquals(
            "https://edgeone.gh-proxy.com/${CraftUpdateChecker.REMOTE_MANIFEST_URL}",
            urls[3],
        )
        assertEquals(CraftUpdateChecker.REMOTE_MANIFEST_URL, urls.last())
        assertFalse(urls.any { it.contains("gh-proxy.net") })
    }
}
