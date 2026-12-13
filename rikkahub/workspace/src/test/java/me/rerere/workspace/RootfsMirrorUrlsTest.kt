package me.rerere.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootfsMirrorUrlsTest {

    @Test
    fun `ubuntu cdimage expands to domestic mirrors with official last`() {
        val url = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.3-base-arm64.tar.gz"
        val urls = RootfsInstaller.resolveRootfsUrls(url)

        assertEquals(5, urls.size)
        assertTrue(urls.first().startsWith("https://mirrors.tuna.tsinghua.edu.cn/ubuntu-cdimage/ubuntu-base/"))
        assertEquals(url, urls.last())
    }

    @Test
    fun `custom rootfs urls stay direct only`() {
        val url = "https://example.com/custom/rootfs.tar.gz"

        assertEquals(listOf(url), RootfsInstaller.resolveRootfsUrls(url))
    }
}
