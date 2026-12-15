package me.rerere.rikkahub.data.localmodels

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteModelCatalogTest {
    private fun response(request: Request, code: Int, text: String) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
        .body(text.toResponseBody()).build()

    @Test
    fun searchParsesSummaryAndEncodesQuery() {
        var requested: Request? = null
        val catalog = RemoteModelCatalog(OkHttpClient.Builder().addInterceptor { chain ->
            requested = chain.request()
            response(chain.request(), 200, """[{"id":"Acme/tiny","author":"Acme","sha":"summary-commit","downloads":45,"likes":8,"tags":["gguf","text-generation"],"lastModified":"2026-01-02","pipeline_tag":"text-generation","unknown":"ignored"}]""")
        }.build())
        val result = catalog.search("tiny model")
        assertEquals("Acme/tiny", result.single().id)
        assertEquals("Acme", result.single().author)
        assertEquals("tiny", result.single().name)
        assertEquals(45L, result.single().downloads)
        assertEquals("text-generation", result.single().pipelineTag)
        assertEquals("summary-commit", result.single().revision)
        assertEquals("tiny model", requested!!.url.queryParameter("search"))
        assertEquals("gguf", requested!!.url.queryParameter("filter"))
        assertEquals("30", requested!!.url.queryParameter("limit"))
    }

    @Test
    fun detailParsesFilesQuantLabelsAndToleratesMissingFields() {
        val body = """{"id":"Acme/model","modelId":"Acme/model","sha":"repo-commit","author":"Acme","downloads":12,"likes":3,"createdAt":"created","lastModified":"updated","tags":["gguf"],"cardData":{"license":"apache-2.0","readme":"# Model"},"siblings":[{"rfilename":"model-Q4_K_M.gguf","size":100,"lfs":{"oid":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":100}},{"rfilename":"model-IQ4_XS.gguf","size":80},{"rfilename":"model-UD-Q4_K_XL.gguf","size":70},{"rfilename":"config.json","size":1}]}"""
        val catalog = RemoteModelCatalog(OkHttpClient.Builder().addInterceptor { response(it.request(), 200, body) }.build())
        val detail = catalog.detail("Acme/model")!!
        assertEquals("# Model", detail.description)
        assertEquals("apache-2.0", detail.license)
        assertEquals(listOf("Q4_K_M", "IQ4_XS", "UD-Q4_K_XL"), detail.ggufFiles.map { it.quantLabel })
        assertEquals("a".repeat(64), detail.ggufFiles.first().sha256)
        assertEquals("repo-commit", detail.revision)
        assertNull(detail.ggufFiles[1].sha256)
        assertEquals(0L, detailForMissingFields().downloads)
        assertNull(detailForMissingFields().license)
    }

    private fun detailForMissingFields(): RemoteModelDetail = RemoteModelCatalog(
        OkHttpClient.Builder().addInterceptor { response(it.request(), 200, """{"id":"Only/model","siblings":[]}""") }.build(),
    ).detail("Only/model")!!

    @Test
    fun detailParsesRepositoryRevisionAndLfsSha256() {
        val body = """{"id":"Acme/model","sha":"repo-commit","author":"Acme","siblings":[{"rfilename":"model-Q4_K_M.gguf","size":100,"lfs":{"sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":100}}]}"""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            if (path.endsWith("/api/models/Acme/model")) {
                response(chain.request(), 200, body)
            } else {
                response(chain.request(), 404, "")
            }
        }.build()
        val detail = RemoteModelCatalog(client).detail("Acme/model")!!
        assertEquals("repo-commit", detail.revision)
        assertEquals("a".repeat(64), detail.ggufFiles.single().sha256)
    }

    @Test
    fun authorAvatarUsesOrganizationAbsoluteUrlAndCachesIt() {
        var organizationCalls = 0
        var userCalls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            when {
                path.endsWith("/api/organizations/Org/avatar") -> {
                    organizationCalls++
                    response(chain.request(), 200, """{"avatarUrl":"https://cdn.example/avatars/org.png"}""")
                }
                else -> {
                    userCalls++
                    response(chain.request(), 200, """{"avatarUrl":"/avatars/org.svg"}""")
                }
            }
        }.build()
        val catalog = RemoteModelCatalog(client)
        assertEquals("https://cdn.example/avatars/org.png", catalog.authorAvatarUrl("Org"))
        assertEquals("https://cdn.example/avatars/org.png", catalog.authorAvatarUrl("Org"))
        assertEquals(1, organizationCalls)
        assertEquals(0, userCalls)
    }

    @Test
    fun authorAvatarFallsBackToUserOverviewAndResolvesRelativeUrl() {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            if (path.endsWith("/api/organizations/User/avatar")) {
                response(chain.request(), 404, "")
            } else {
                response(chain.request(), 200, """{"avatarUrl":"/avatars/user.svg"}""")
            }
        }.build()
        assertEquals(
            "https://hf-mirror.com/avatars/user.svg",
            RemoteModelCatalog(client).authorAvatarUrl("User"),
        )
    }

    @Test
    fun authorAvatarReturnsNullWhenBothEndpointsFail() {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            response(chain.request(), 404, "")
        }.build()
        val catalog = RemoteModelCatalog(client)
        assertNull(catalog.authorAvatarUrl("Ghost"))
        assertNull(catalog.authorAvatarUrl("Ghost"))
        assertEquals(2, calls)
    }

    @Test
    fun modelScopeAvailabilityRequiresSuccessAndFilesAndIsCached() {
        var calls = 0
        var status = 200
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            response(chain.request(), status, """{"Data":{"Files":[{"Name":"model.gguf"}]}}""")
        }.build()
        val catalog = RemoteModelCatalog(client)
        assertTrue(catalog.probeModelScope("Acme/model"))
        status = 404
        assertTrue(catalog.probeModelScope("Acme/model"))
        assertEquals(1, calls)
        assertFalse(catalog.probeModelScope("Acme/missing"))
    }

    @Test
    fun detailLoadsReadmeWhenApiDoesNotIncludeItAndReadmeFailureIsEmpty() {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            when {
                request.url.encodedPath.endsWith("/api/models/Org/model") -> response(request, 200, """{"id":"Org/model","siblings":[]}""")
                else -> response(request, 200, "# Fetched readme")
            }
        }.build()
        assertEquals("# Fetched readme", RemoteModelCatalog(client).detail("Org/model")!!.description)

        val failing = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.url.encodedPath.endsWith("/api/models/Org/model")) {
                response(request, 200, """{"id":"Org/model","siblings":[]}""")
            } else {
                response(request, 503, "unavailable")
            }
        }.build()
        assertEquals("", RemoteModelCatalog(failing).detail("Org/model")!!.description)
    }
}
