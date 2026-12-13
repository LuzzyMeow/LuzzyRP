package me.rerere.workspace

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkspaceLayoutWritableTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun manager(writable: Boolean): WorkspaceManager {
        val storage = tempFolder.newFolder("storage")
        return WorkspaceManager(
            baseDir = tempFolder.newFolder("workspaces"),
            bindMounts = listOf(
                WorkspaceBindMount(source = storage, target = "/storage/emulated/0", writable = writable),
            ),
        )
    }

    @Test
    fun `writable storage mount skips approval inside it`() {
        val layout = manager(writable = true).layout()

        assertTrue(layout.isWritable("/storage/emulated/0/Download/a.txt"))
    }

    @Test
    fun `read-only storage mount still needs approval`() {
        val layout = manager(writable = false).layout()

        assertFalse(layout.isWritable("/storage/emulated/0/Download/a.txt"))
    }
}
