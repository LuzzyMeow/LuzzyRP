package me.rerere.search

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.search.SearchResult.SearchResultItem
import me.rerere.search.SearchService.Companion.httpClient
import me.rerere.search.SearchService.Companion.json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDateTime

object AnysearchSearchService : SearchService<SearchServiceOptions.AnysearchOptions> {
    override val name: String = "Anysearch"

    @Composable
    override fun Description() {
        val uriHandler = LocalUriHandler.current
        Column {
            Text(stringResource(R.string.anysearch_desc))
            TextButton(onClick = { uriHandler.openUri("https://www.anysearch.com/console/api-keys") }) {
                Text(stringResource(R.string.click_to_get_api_key))
            }
        }
    }

    override fun parameters(options: SearchServiceOptions.AnysearchOptions): InputSchema =
        InputSchema.Obj(
            properties = buildJsonObject {
                put("query", buildJsonObject {
                    put("type", "string")
                    put("description", SEARCH_QUERY_DESCRIPTION)
                })
            },
            required = listOf("query")
        )

    override fun scrapingParameters(options: SearchServiceOptions.AnysearchOptions): InputSchema =
        InputSchema.Obj(
            properties = buildJsonObject {
                put("url", buildJsonObject {
                    put("type", "string")
                    put("description", "URL to extract")
                })
            },
            required = listOf("url")
        )

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.AnysearchOptions
    ): Result<SearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val query = params["query"]?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: error("query is required")
            val body = buildJsonObject {
                put("query", query)
                put("max_results", commonOptions.resultSize.coerceIn(1, 10))
                put("format", "markdown")
            }
            val response = executeRequest(
                path = "/v1/search",
                body = body,
                apiKey = serviceOptions.apiKey
            )
            val parsed = json.decodeFromString<AnysearchSearchResponse>(response)
            if (parsed.code != 0) {
                error("Anysearch error ${parsed.code}: ${parsed.message.orEmpty()}")
            }
            val results = parsed.data?.results.orEmpty()
            SearchResult(
                items = results.map { item ->
                    SearchResultItem(
                        title = item.title,
                        url = item.url,
                        text = item.snippet?.takeIf { it.isNotBlank() }
                            ?: item.content?.take(500).orEmpty(),
                    )
                },
                retrievedAt = LocalDateTime.now().toString(),
            )
        }
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.AnysearchOptions
    ): Result<ScrapedResult> = withContext(Dispatchers.IO) {
        runCatching {
            val url = params["url"]?.jsonPrimitive?.content?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: error("url is required")
            val response = executeRequest(
                path = "/v1/extract",
                body = buildJsonObject { put("url", url) },
                apiKey = serviceOptions.apiKey
            )
            val parsed = json.decodeFromString<AnysearchExtractResponse>(response)
            if (parsed.code != 0) {
                error("Anysearch error ${parsed.code}: ${parsed.message.orEmpty()}")
            }
            val data = parsed.data ?: error("Anysearch response missing data")
            ScrapedResult(
                urls = listOf(
                    ScrapedResultUrl(
                        url = data.url.ifBlank { url },
                        content = data.content,
                        metadata = ScrapedResultMetadata(title = data.title),
                    )
                ),
                retrievedAt = LocalDateTime.now().toString(),
            )
        }
    }

    private fun executeRequest(
        path: String,
        body: JsonObject,
        apiKey: String,
    ): String {
        val request = Request.Builder()
            .url("$BASE_URL$path")
            .post(json.encodeToString(body).toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("X-Anysearch-Client", "LuzzyRP/1.0.0")
            .apply {
                apiKey.trim()
                    .replace("\r", "")
                    .replace("\n", "")
                    .take(512)
                    .takeIf { it.isNotEmpty() }
                    ?.let { addHeader("Authorization", "Bearer $it") }
            }
            .build()

        httpClient.newCall(request).execute().use { response ->
            val raw = response.body.string()
            if (!response.isSuccessful) {
                error("Anysearch request failed #${response.code}: ${raw.take(300)}")
            }
            return raw
        }
    }

    private const val BASE_URL = "https://api.anysearch.com"
    private val JSON_MEDIA_TYPE = "application/json".toMediaType()

    @Serializable
    private data class AnysearchSearchResponse(
        val code: Int = 0,
        val message: String? = null,
        @SerialName("request_id") val requestId: String? = null,
        val data: AnysearchSearchData? = null,
    )

    @Serializable
    private data class AnysearchSearchData(
        val results: List<AnysearchSearchItem> = emptyList(),
    )

    @Serializable
    private data class AnysearchSearchItem(
        val title: String = "",
        val url: String = "",
        val snippet: String? = null,
        val content: String? = null,
    )

    @Serializable
    private data class AnysearchExtractResponse(
        val code: Int = 0,
        val message: String? = null,
        @SerialName("request_id") val requestId: String? = null,
        val data: AnysearchExtractData? = null,
    )

    @Serializable
    private data class AnysearchExtractData(
        val url: String = "",
        val title: String = "",
        val content: String = "",
    )
}
