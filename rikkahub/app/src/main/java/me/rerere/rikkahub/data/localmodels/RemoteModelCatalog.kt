package me.rerere.rikkahub.data.localmodels

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

data class RemoteModelSummary(
    val id: String,
    val author: String,
    val name: String,
    val downloads: Long,
    val likes: Long,
    val tags: List<String>,
    val updatedAt: String?,
    val pipelineTag: String?,
    /** 仓库当前提交 SHA；列表接口可能不提供，缺失时为 null。 */
    val revision: String? = null,
)

data class RemoteModelFile(
    val fileName: String,
    val byteSize: Long?,
    val sha256: String?,
    val quantLabel: String?,
)

data class RemoteModelDetail(
    val id: String,
    val author: String,
    val name: String,
    val description: String,
    val tags: List<String>,
    val license: String?,
    val downloads: Long,
    val likes: Long,
    val createdAt: String?,
    val lastModified: String?,
    val ggufFiles: List<RemoteModelFile>,
    /** 仓库提交 SHA（HF 详情根对象的 sha）；用于拼 resolve URL，不是文件哈希。 */
    val revision: String? = null,
)

/** Hugging Face mirror catalog access. Network and parsing errors return empty data to callers. */
class RemoteModelCatalog(private val client: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val modelScopeAvailability = ConcurrentHashMap<String, Boolean>()
    private val authorAvatars = ConcurrentHashMap<String, String>()

    fun search(query: String, sort: String = "downloads"): List<RemoteModelSummary> {
        val safeSort = sort.takeIf { it in setOf("downloads", "likes", "lastModified") } ?: "downloads"
        val url = "https://hf-mirror.com/api/models".toHttpUrl().newBuilder()
            .addQueryParameter("search", query)
            .addQueryParameter("filter", "gguf")
            .addQueryParameter("sort", safeSort)
            .addQueryParameter("direction", "-1")
            .addQueryParameter("limit", "30")
            .build()
        return get(url.toString())?.let { body -> runCatching {
            json.parseToJsonElement(body).jsonArray.mapNotNull { it.asObject()?.toSummary() }
        }.getOrDefault(emptyList()) } ?: emptyList()
    }

    fun detail(id: String): RemoteModelDetail? {
        val url = "https://hf-mirror.com/api/models/$id".toHttpUrl().newBuilder()
            .addQueryParameter("blobs", "true").build()
        val body = get(url.toString()) ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val modelId = root.string("id") ?: root.string("modelId") ?: id
        val readme = root.string("readme") ?: root.obj("cardData")?.string("readme") ?: run {
            val author = root.string("author") ?: modelId.substringBefore('/')
            val name = modelId.substringAfter('/', modelId)
            get("https://hf-mirror.com/$author/$name/resolve/main/README.md").orEmpty()
        }
        val files = root["siblings"]?.asArray().orEmpty().mapNotNull { element ->
            val sibling = element.asObject() ?: return@mapNotNull null
            val fileName = sibling.string("rfilename") ?: return@mapNotNull null
            if (!fileName.endsWith(".gguf", ignoreCase = true)) return@mapNotNull null
            val lfs = sibling.obj("lfs")
            // hf-mirror 的 LFS 对象用 sha256；部分旧响应/测试 fixture 仍用 oid，两者都接受。
            val sha = (lfs?.string("sha256") ?: lfs?.string("oid") ?: sibling.string("sha"))
                ?.takeIf { it.matches(Regex("(?i)[0-9a-f]{64}")) }
            RemoteModelFile(fileName, sibling.long("size") ?: lfs?.long("size"), sha, quantLabel(fileName))
        }
        return RemoteModelDetail(
            id = modelId,
            author = root.string("author") ?: modelId.substringBefore('/'),
            name = modelId.substringAfter('/', modelId),
            description = readme,
            tags = root.stringList("tags"),
            license = root.obj("cardData")?.string("license") ?: root.string("license"),
            downloads = root.long("downloads") ?: 0L,
            likes = root.long("likes") ?: 0L,
            createdAt = root.string("createdAt"),
            lastModified = root.string("lastModified"),
            ggufFiles = files,
            revision = root.string("sha"),
        )
    }

    /**
     * 作者头像：先试组织 avatar 接口，失败再试用户 overview。
     * 返回绝对 URL；结果为 null 时也缓存，避免列表反复请求不存在的头像。
     */
    fun authorAvatarUrl(author: String): String? {
        val owner = author.trim().substringBefore('/')
        if (owner.isBlank()) return null
        authorAvatars[owner]?.let { cached -> return cached.ifEmpty { null } }
        val resolved = runCatching {
            val organization = get("https://hf-mirror.com/api/organizations/$owner/avatar")
                ?.let { parseAvatarUrl(it) }
            organization ?: get("https://hf-mirror.com/api/users/$owner/overview")
                ?.let { parseAvatarUrl(it) }
        }.getOrNull()
        authorAvatars[owner] = resolved.orEmpty()
        return resolved
    }

    fun probeModelScope(repo: String): Boolean = modelScopeAvailability.getOrPut(repo) {
        val url = "https://modelscope.cn/api/v1/models/$repo/repo/files".toHttpUrl().newBuilder()
            .addQueryParameter("Revision", "master")
            .addQueryParameter("Recursive", "true")
            .build()
        val response = runCatching {
            client.newCall(Request.Builder().url(url).header("User-Agent", "LuzzyRi").build()).execute().use { result ->
                if (!result.isSuccessful) false else {
                    val root = json.parseToJsonElement(result.body.string()).asObject()
                    root?.obj("Data")?.get("Files")?.let { it is JsonArray || it is JsonObject } == true
                }
            }
        }.getOrDefault(false)
        response
    }

    /** HF and its mirror expose the same repository objects. */
    fun isHuggingFaceAvailable(@Suppress("UNUSED_PARAMETER") repo: String): Boolean = true

    private fun get(url: String): String? = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "LuzzyRi").build()).execute().use { response ->
            if (response.isSuccessful) response.body.string() else null
        }
    }.getOrNull()

    private fun JsonObject.toSummary(): RemoteModelSummary? {
        val id = string("id") ?: string("modelId") ?: return null
        return RemoteModelSummary(
            id = id,
            author = string("author") ?: id.substringBefore('/'),
            name = id.substringAfter('/', id),
            downloads = long("downloads") ?: 0,
            likes = long("likes") ?: 0,
            tags = stringList("tags"),
            updatedAt = string("lastModified") ?: string("createdAt"),
            pipelineTag = string("pipeline_tag"),
            revision = string("sha"),
        )
    }

    private fun parseAvatarUrl(body: String): String? {
        val raw = runCatching {
            json.parseToJsonElement(body).jsonObject.string("avatarUrl")
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            raw.startsWith("https://") || raw.startsWith("http://") -> raw
            raw.startsWith("/") -> "https://hf-mirror.com$raw"
            !raw.contains("://") -> "https://hf-mirror.com/$raw"
            else -> null
        }
    }

    private fun quantLabel(fileName: String): String? {
        val patterns = listOf(Regex("(?i)(?:^|[-_.])(UD-Q[0-9]+_[A-Z0-9]+(?:_[A-Z0-9]+)?)(?=[-_.]|$)"), Regex("(?i)(?:^|[-_.])(IQ[0-9]+_[A-Z0-9]+)(?=[-_.]|$)"), Regex("(?i)(?:^|[-_.])(Q[0-9]+_[A-Z0-9]+(?:_[A-Z0-9]+)?)(?=[-_.]|$)"))
        return patterns.firstNotNullOfOrNull { it.find(fileName)?.groupValues?.get(1)?.uppercase() }
    }

    private fun JsonElement?.asObject() = (this as? JsonObject)
    private fun JsonElement?.asArray() = (this as? JsonArray)?.toList()
    private fun JsonObject.obj(key: String) = this[key].asObject()
    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.long(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
    private fun JsonObject.stringList(key: String) = this[key].asArray().orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
}
