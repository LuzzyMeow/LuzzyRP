package me.rerere.rikkahub.data.craft

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CraftManifestTest {
    @Test
    fun `accepts complete strict manifest and new app fields`() {
        val manifest = manifest()
        manifest.validate()
        val decoded = Json.decodeFromString<CraftApp>(
            """{"id":"wordcraft","name":"WordCraft","adapter":"word","scriptMode":"json_object","cli":"wordcraft-cli","archiveEntry":"bin/wordcraft-cli","version":"1","formatsRead":["docx"],"formatsWrite":["docx","pdf"],"extractedBytes":123,"mirrorUrls":["https://mirror.test/a.tar.gz"],"minGlbc":"2.28","timeoutSeconds":300}"""
        )
        assertEquals(123L, decoded.extractedBytes)
        assertEquals(listOf("https://mirror.test/a.tar.gz"), decoded.mirrorUrls)
        assertEquals("2.28", decoded.minGlbc)
    }

    @Test
    fun `rejects missing ids bad sha and adapter mismatch`() {
        val missing = manifest().copy(apps = manifest().apps.dropLast(1))
        assertTrue(runCatching { missing.validate() }.exceptionOrNull() is IllegalStateException)
        val badSha = manifest().let { source ->
            source.copy(apps = source.apps.map { app ->
                app.copy(assets = app.assets.mapValues { (_, asset) -> asset.copy(sha256 = "bad") })
            })
        }
        assertTrue(runCatching { badSha.validate() }.exceptionOrNull() is IllegalStateException)
        val mismatch = manifest().let { source ->
            source.copy(apps = source.apps.map { if (it.id == CraftApps.WORDCRAFT) it.copy(adapter = CraftAdapter.Grid) else it })
        }
        assertTrue(runCatching { mismatch.validate() }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `remote merge only replaces older versions`() {
        val builtIn = manifest()
        val remote = manifest().let { source ->
            source.copy(apps = source.apps.map {
                when (it.id) {
                    CraftApps.GRIDCRAFT -> it.copy(version = "2.0.0")
                    CraftApps.WORDCRAFT -> it.copy(version = "0.0.1")
                    else -> it
                }
            })
        }
        val merged = mergeCraftManifests(builtIn, remote)
        assertEquals("2.0.0", merged.apps.first { it.id == CraftApps.GRIDCRAFT }.version)
        assertEquals("1.0.0", merged.apps.first { it.id == CraftApps.WORDCRAFT }.version)
    }

    @Test
    fun `version comparison keeps prereleases below releases`() {
        assertTrue(compareCraftVersions("1.0.0", "1.0.0-beta.1") > 0)
        assertTrue(compareCraftVersions("1.0.1", "1.0.0") > 0)
        assertEquals(0, compareCraftVersions("1.0.0+build.2", "1.0.0+build.1"))
    }

    private fun manifest(): CraftManifest = validTestManifest()
}

internal fun validTestManifest(): CraftManifest {
    val pairs = listOf(
        CraftApps.GRIDCRAFT to CraftAdapter.Grid,
        CraftApps.WORDCRAFT to CraftAdapter.Word,
        CraftApps.PDFCRAFT to CraftAdapter.Pdf,
        CraftApps.DECKCRAFT to CraftAdapter.Deck,
        CraftApps.PHOTOCRAFT to CraftAdapter.Photo,
        CraftApps.FILMCRAFT to CraftAdapter.Film,
        CraftApps.SOUNDCRAFT to CraftAdapter.Sound,
    )
    return CraftManifest(apps = pairs.map { (id, adapter) ->
        testApp(id, adapter, CraftScriptMode.JsonObject).copy(
            version = "1.0.0",
            formatsRead = listOf("pdf"),
            formatsWrite = listOf("pdf"),
            assets = mapOf("arm64-v8a" to CraftAsset("https://example.test/$id.tar.gz", "a".repeat(64), 100L)),
        )
    })
}
