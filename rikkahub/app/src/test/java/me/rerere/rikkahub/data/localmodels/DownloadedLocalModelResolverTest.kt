package me.rerere.rikkahub.data.localmodels

import kotlinx.coroutines.runBlocking
import me.rerere.ai.provider.providers.local.LocalModelProviderError
import me.rerere.ai.provider.providers.local.LocalModelProviderException
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadedLocalModelResolverTest {
    @get:Rule
    val temp = TemporaryFolder(File(System.getenv("LUZZY_TASK_TEMP") ?: System.getProperty("java.io.tmpdir")))

    private val entry = LocalModelCatalog.models.first { it.id == "qwen3-0.6b-gguf" }.copy(
        byteSize = 3,
        sha256 = "abc123",
    )

    @Test
    fun exposesOnlyFileWithMatchingSizeAndVerifiedMarker() = runBlocking {
        val manager = LocalModelDownloadManager(temp.root, OkHttpClient())
        val resolver = DownloadedLocalModelResolver(manager, listOf(entry))
        assertTrue(resolver.listInstalled().isEmpty())
        val file = manager.fileOf(entry)
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(resolver.listInstalled().isEmpty())
        File(file.parentFile, "${entry.fileName}.verified").writeText(entry.sha256)
        val selected = resolver.listInstalled().single()
        assertEquals(entry.id, selected.id)
        assertEquals(file.absolutePath, selected.absolutePath)
        assertEquals(selected, resolver.resolve(entry.id))
        file.appendBytes(byteArrayOf(4))
        assertTrue(resolver.listInstalled().isEmpty())
    }

    @Test
    fun missingUnverifiedAndUnknownModelsHaveDistinctErrors() = runBlocking {
        val manager = LocalModelDownloadManager(temp.root, OkHttpClient())
        val resolver = DownloadedLocalModelResolver(manager, listOf(entry))
        suspend fun check(id: String, code: LocalModelProviderError) {
            try {
                resolver.resolve(id)
                fail("Expected $code")
            } catch (error: LocalModelProviderException) {
                assertEquals(code, error.code)
            }
        }
        check("unknown", LocalModelProviderError.UNKNOWN_MODEL)
        check(entry.id, LocalModelProviderError.NOT_INSTALLED)
        val file = manager.fileOf(entry)
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        check(entry.id, LocalModelProviderError.UNVERIFIED)
        File(file.parentFile, "${entry.fileName}.verified").writeText("wrong")
        check(entry.id, LocalModelProviderError.UNVERIFIED)
    }
}
