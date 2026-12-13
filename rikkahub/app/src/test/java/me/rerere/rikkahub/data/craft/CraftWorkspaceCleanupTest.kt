package me.rerere.rikkahub.data.craft

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CraftWorkspaceCleanupTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `startup cleanup removes only craft entries older than 24 hours`() {
        val root = temporary.newFolder()
        val old = File(root, "old-run").apply { mkdirs() }
        val recent = File(root, "recent-run").apply { mkdirs() }
        val now = 10L * 24 * 60 * 60 * 1000
        assertTrue(old.setLastModified(now - 25L * 60 * 60 * 1000))
        assertTrue(recent.setLastModified(now - 60_000))

        cleanupCraftDirectory(root, now)

        assertTrue(root.isDirectory)
        assertFalse(old.exists())
        assertTrue(recent.isDirectory)
    }

    @Test
    fun `utf8 truncation never splits a multibyte character`() {
        val text = "a" + "你".repeat(10)
        val truncated = truncateUtf8(text, 5)
        assertTrue(truncated.toByteArray().size <= 5)
        assertFalse(truncated.endsWith("\uFFFD"))
    }
}
