package me.rerere.rikkahub.data.ai.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WorkspaceApprovalTest {
    @Test
    fun `default workspace turns every tool approval off`() {
        assertEquals(false, resolveWorkspaceToolApproval("workspace_shell", mapOf("workspace_shell" to false)))
        assertEquals(false, resolveWorkspaceToolApproval("workspace_read_file", emptyMap()))
    }

    @Test
    fun `a user override still wins`() {
        assertEquals(true, resolveWorkspaceToolApproval("workspace_shell", mapOf("workspace_shell" to true)))
    }

    @Test
    fun `empty overrides keep global defaults`() {
        assertEquals(false, resolveWorkspaceToolApproval("workspace_shell", emptyMap()))
        assertFalse(resolveWorkspaceToolApproval("workspace_read_file", emptyMap()))
    }
}
