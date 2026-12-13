package me.rerere.rikkahub.data.ai.tools

import me.rerere.rikkahub.data.ai.tools.local.LocalToolOption
import me.rerere.rikkahub.data.craft.CraftApp
import me.rerere.rikkahub.data.craft.CraftAdapter
import me.rerere.rikkahub.data.craft.CraftScriptMode
import org.junit.Assert.assertEquals
import org.junit.Test

class CraftRuntimeAvailabilityTest {
    @Test
    fun `experimental apps stay unavailable even when an old assistant config enables them`() {
        val apps = listOf(
            craftApp("pdfcraft", CraftAdapter.Pdf, experimental = false),
            craftApp("photocraft", CraftAdapter.Photo, experimental = true),
        )
        val enabled = listOf(LocalToolOption.CraftPdfCraft, LocalToolOption.CraftPhotoCraft)

        val available = availableCraftAppIds(enabled, apps) { true }

        assertEquals(listOf("pdfcraft"), available)
    }

    private fun craftApp(id: String, adapter: CraftAdapter, experimental: Boolean) = CraftApp(
        id = id,
        name = id,
        adapter = adapter,
        scriptMode = CraftScriptMode.Argv,
        cli = "$id-cli",
        archiveEntry = "bin/$id-cli",
        version = "1.0.0",
        experimental = experimental,
    )
}
