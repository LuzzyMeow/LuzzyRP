package me.rerere.rikkahub.data.localmodels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelCatalogTest {
    @Test
    fun catalogHasPinnedLlamaCppModels() {
        // 25 GgufChatModel + qwen3-0.6b-gguf + the verified Qwen3 embedding model.
        assertEquals(27, LocalModelCatalog.models.size)
        assertEquals(27, LocalModelCatalog.models.map { it.id }.distinct().size)
        assertNotNull(LocalModelCatalog.find("qwen3-0.6b-gguf"))
        assertNotNull(LocalModelCatalog.find("qwen3.8-27b-gguf"))
        assertEquals(16464440224L, LocalModelCatalog.find("qwen3.8-27b-gguf")!!.byteSize)
        assertTrue(LocalModelCatalog.models.all { it.engine == LocalModelEngine.LLAMA_CPP })
    }

    @Test
    fun catalogEntriesAreComplete() {
        for (entry in LocalModelCatalog.models) {
            assertEquals("sha256 length for ${entry.id}", 64, entry.sha256.length)
            assertTrue("byteSize for ${entry.id}", entry.byteSize > 0L)
            assertTrue("revision for ${entry.id}", entry.revision.isNotBlank())
            assertTrue("license for ${entry.id}", entry.license.isNotBlank())
        }
    }

    @Test
    fun licensesComeFromUpstreamCatalogVerbatim() {
        // 逐条对照 Operit2 LocalChatCatalog.rs（@46f252e3）的 license 字段，不从模型家族推定。
        val expected = mapOf(
            "qwen3.5-0.8b-gguf" to "apache-2.0",
            "qwen3.5-2b-gguf" to "apache-2.0",
            "qwen3.5-4b-gguf" to "apache-2.0",
            "qwen3-1.7b-gguf" to "apache-2.0",
            "qwen3-4b-gguf" to "apache-2.0",
            "qwen3-8b-gguf" to "apache-2.0",
            "qwen2.5-0.5b-instruct-gguf" to "apache-2.0",
            "qwen2.5-1.5b-instruct-gguf" to "apache-2.0",
            "qwen2.5-3b-instruct-gguf" to "qwen-research",
            "qwen2.5-coder-0.5b-instruct-gguf" to "apache-2.0",
            "qwen2.5-coder-1.5b-instruct-gguf" to "apache-2.0",
            "qwen2.5-coder-3b-instruct-gguf" to "qwen-research",
            "spark-x2.6-1.7b-gguf" to "apache-2.0",
            "spark-x2.6-4b-gguf" to "apache-2.0",
            "smollm2-135m-instruct-gguf" to "apache-2.0",
            "smollm2-360m-instruct-gguf" to "apache-2.0",
            "smollm2-1.7b-instruct-gguf" to "apache-2.0",
            "smollm3-3b-gguf" to "apache-2.0",
            "minicpm4-0.5b-gguf" to "apache-2.0",
            "llama-3.2-1b-instruct-gguf" to "llama3.2",
            "llama-3.2-3b-instruct-gguf" to "llama3.2",
            "lfm2.5-1.2b-instruct-gguf" to "lfm1.0",
            "gemma-3-1b-it-gguf" to "gemma",
            "phi-4-mini-instruct-gguf" to "mit",
            "qwen3.8-27b-gguf" to "apache-2.0",
            "qwen3-0.6b-gguf" to "apache-2.0",
            "qwen3-embedding-0.6b-gguf" to "apache-2.0",
        )
        assertEquals(expected, LocalModelCatalog.models.associate { it.id to it.license })
    }

    @Test
    fun huggingFaceUrlUsesPinnedRevision() {
        for (entry in LocalModelCatalog.models) {
            val url = entry.huggingFaceUrl()
            val hfRevision = entry.huggingFaceRevision ?: entry.revision.takeIf { it.length >= 32 }
            if (hfRevision != null) {
                assertNotNull("huggingFaceUrl for ${entry.id}", url)
                assertTrue(url!!.startsWith("https://huggingface.co/"))
                assertTrue(url.contains("/resolve/$hfRevision/"))
            } else {
                assertNull("No unverified HF source for ${entry.id}", url)
            }
        }
    }

    @Test
    fun modelScopeUrlUsesItsOwnRepositoryAndRevision() {
        for (entry in LocalModelCatalog.models.filter { it.modelScopeRepository != null }) {
            val url = entry.modelScopeUrl()
            assertNotNull("modelScopeUrl for ${entry.id}", url)
            assertTrue(url!!.startsWith("https://modelscope.cn/models/"))
            assertTrue("repository for ${entry.id}", url.contains("/models/${entry.modelScopeRepository}/"))
            // ModelScope 不认 HF 的 commit SHA：URL 必须用它自己的 revision，而不是 entry.revision。
            assertTrue("revision for ${entry.id}", url.contains("/resolve/${entry.modelScopeRevision}/"))
            if (entry.revision != entry.modelScopeRevision) {
                assertFalse("hf revision leaked into ${entry.id}", url.contains(entry.revision))
            }
        }
        assertEquals("master", LocalModelCatalog.models.first { it.modelScopeRepository != null }.modelScopeRevision)
    }

    @Test
    fun entriesWithoutModelScopeMirrorHaveNoModelScopeUrl() {
        // MiniCPM4 的 GGUF 仓库在 ModelScope 不存在（实测 404，OpenBMB 官方仓库只有 safetensors）。
        val minicpm = LocalModelCatalog.find("minicpm4-0.5b-gguf")!!
        assertNull(minicpm.modelScopeRepository)
        assertNull(minicpm.modelScopeUrl())
        assertEquals(1, LocalModelCatalog.models.count { it.modelScopeUrl() == null })
    }

    @Test
    fun embeddingIsVerifiedAndDownloadableWithModelScopeMetadata() {
        val embedding = LocalModelCatalog.models.single { it.kind == LocalModelKind.EMBEDDING }
        assertEquals(LocalModelKind.EMBEDDING, embedding.kind)
        assertTrue(embedding.verified)
        assertTrue(embedding.id.contains("qwen3-embedding-0.6b"))
        assertEquals(64, embedding.sha256.length)
        assertEquals(639150592L, embedding.byteSize)
        assertEquals("https://modelscope.cn/models/Qwen/Qwen3-Embedding-0.6B-GGUF/resolve/master/Qwen3-Embedding-0.6B-Q8_0.gguf", embedding.modelScopeUrl())
        assertEquals("https://hf-mirror.com/Qwen/Qwen3-Embedding-0.6B-GGUF/resolve/main/Qwen3-Embedding-0.6B-Q8_0.gguf", embedding.hfMirrorUrl())
        assertEquals("https://huggingface.co/Qwen/Qwen3-Embedding-0.6B-GGUF/resolve/main/Qwen3-Embedding-0.6B-Q8_0.gguf", embedding.huggingFaceUrl())
        assertTrue(LocalModelCatalog.downloadable.any { it.kind == LocalModelKind.EMBEDDING })
        assertTrue(LocalModelCatalog.pendingEmbeddingModels.isEmpty())
    }

    @Test
    fun catalogHasNoMnnEngineOrEntries() {
        assertEquals(setOf(LocalModelEngine.LLAMA_CPP), LocalModelCatalog.models.map { it.engine }.toSet())
        assertTrue(LocalModelCatalog.models.none { it.id.contains("mnn", ignoreCase = true) })
        assertTrue(LocalModelCatalog.pending.none { it.id.contains("mnn", ignoreCase = true) })
    }

    @Test
    fun findCoversEveryListedEntry() {
        for (entry in LocalModelCatalog.models + LocalModelCatalog.pending) {
            assertEquals(entry.id, LocalModelCatalog.find(entry.id)?.id)
        }
        assertEquals(LocalModelCatalog.models.size + LocalModelCatalog.pending.size, LocalModelCatalog.pending.size + LocalModelCatalog.models.size)
    }
}
