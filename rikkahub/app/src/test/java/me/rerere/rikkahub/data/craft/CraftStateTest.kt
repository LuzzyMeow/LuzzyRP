package me.rerere.rikkahub.data.craft

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CraftStateTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `corrupt state falls back to empty`() {
        val root = temporary.newFolder()
        File(root, "state.json").writeText("{broken")
        val store = CraftStore(root, validTestManifest(), "arm64-v8a")
        assertTrue(store.state.value.installed.isEmpty())
    }

    @Test
    fun `remote manifest refreshes flow and installed app keeps installed version`() = runTest {
        val store = CraftStore(temporary.newFolder(), validTestManifest(), "arm64-v8a")
        store.update { state ->
            state.copy(installed = state.installed + (CraftApps.GRIDCRAFT to InstalledCraft("1.5.0", "arm64-v8a", 1L, 10L)))
        }
        val remote = validTestManifest().let { source ->
            source.copy(apps = source.apps.map { if (it.id == CraftApps.GRIDCRAFT) it.copy(version = "2.0.0") else it })
        }
        store.applyRemoteManifest(remote)

        assertEquals("2.0.0", store.manifest.value.apps.first { it.id == CraftApps.GRIDCRAFT }.version)
        assertEquals("2.0.0", store.manifest.apps.first { it.id == CraftApps.GRIDCRAFT }.version)
        assertEquals("1.5.0", store.installedApp(CraftApps.GRIDCRAFT)?.version)
        assertEquals("2.0.0", store.updateAvailable(store.manifest.apps.first { it.id == CraftApps.GRIDCRAFT }))
        assertTrue(store.remoteManifestFile().isFile)
    }

    @Test
    fun `invalid remote manifest is rejected without replacing current manifest`() = runTest {
        val store = CraftStore(temporary.newFolder(), validTestManifest(), "arm64-v8a")
        val invalid = validTestManifest().copy(apps = emptyList())
        val error = runCatching { store.applyRemoteManifest(invalid) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(7, store.manifest.value.apps.size)
    }
}
