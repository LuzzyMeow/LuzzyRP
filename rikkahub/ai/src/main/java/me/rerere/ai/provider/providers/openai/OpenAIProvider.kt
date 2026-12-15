package me.rerere.ai.provider.providers.openai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.provider.EmbeddingGenerationParams
import me.rerere.ai.provider.EmbeddingGenerationResult
import me.rerere.ai.provider.ImageEditParams
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.supportsBuiltInTool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderKeyEntry
import me.rerere.ai.provider.ProviderKeyRuntime
import me.rerere.ai.provider.ProviderProtocol
import me.rerere.ai.provider.ProviderQuota
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.provider.runQuotaQuery
import me.rerere.ai.provider.providers.claude.ClaudeProvider
import me.rerere.ai.provider.providers.google.GoogleProvider
import me.rerere.ai.core.TokenUsage
import me.rerere.ai.core.merge
import me.rerere.ai.ui.ImageGenerationItem
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.util.KeyRoulette
import me.rerere.ai.util.configureReferHeaders
import me.rerere.ai.util.json
import me.rerere.ai.util.logRequestBody
import me.rerere.ai.util.mergeCustomBody
import me.rerere.ai.util.mergeCustomHeaders
import me.rerere.common.http.await
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

private const val TAG = "OpenAIProvider"

class OpenAIProvider(
    private val client: OkHttpClient,
    context: Context? = null,
    private val keyRuntime: ProviderKeyRuntime? = null,
) : Provider<ProviderSetting.OpenAI> {
    private val keyRoulette = if (context != null) KeyRoulette.lru(context) else KeyRoulette.default()

    private val chatCompletionsAPI = ChatCompletionsAPI(client = client, keyRoulette = keyRoulette)
    private val responseAPI = ResponseAPI(client = client, keyRoulette = keyRoulette)
    private val claudeProvider = ClaudeProvider(client, context)
    private val googleProvider = GoogleProvider(client, context)

    override suspend fun listModels(providerSetting: ProviderSetting.OpenAI): List<Model> =
        withContext(Dispatchers.IO) {
            val key = auxiliaryKey(providerSetting)
            val request = Request.Builder()
                .url("${providerSetting.baseUrl}/models")
                .headers(providerSetting.mergeCustomHeaders())
                .addHeader("Authorization", "Bearer $key")
                .get()
                .build()

            val response = client.newCall(request).await()
            if (!response.isSuccessful) {
                error("Failed to get models: ${response.code} ${response.body?.string()}")
            }

            val bodyStr = response.body?.string() ?: ""
            val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
            val data = bodyJson["data"]?.jsonArray ?: return@withContext emptyList()

            data.mapNotNull { modelJson ->
                val modelObj = modelJson.jsonObject
                val id = modelObj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null

                Model(
                    modelId = id,
                    displayName = id,
                )
            }
        }

    override suspend fun getQuota(providerSetting: ProviderSetting.OpenAI): ProviderQuota? =
        client.runQuotaQuery(providerSetting) {
            auxiliaryKey(providerSetting)
        }

    override suspend fun streamText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): Flow<StreamChunk> {
        val requiredTools = params.model.tools
        if (providerSetting.keyEntries.isEmpty()) {
            val legacyProtocol = if (providerSetting.useResponseApi) ProviderProtocol.OPENAI_RESPONSES else ProviderProtocol.OPENAI_CHAT
            requireBuiltInToolsSupported(legacyProtocol, requiredTools)
            return legacyStreamText(providerSetting, messages, params)
        }
        val entries = providerSetting.eligibleKeyEntries(requiredTools)
        require(entries.isNotEmpty()) { noEligibleKeyMessage(requiredTools) }
        val runtime = requireNotNull(keyRuntime) {
            "Multi-key provider requires ProviderKeyRuntime"
        }
        return flow {
            val lease = runtime.acquire(providerSetting.id, entries)
            var usage: TokenUsage? = null
            try {
                dispatchStreamText(providerSetting, lease.entry, messages, params).collect { chunk ->
                    if (chunk is StreamChunk.Usage) usage = usage.merge(chunk.usage)
                    emit(chunk)
                }
            } finally {
                lease.close()
                usage?.let {
                    withContext(NonCancellable) {
                        runCatching {
                            runtime.record(
                                providerId = providerSetting.id,
                                entry = lease.entry,
                                baseUrl = providerSetting.baseUrl,
                                modelId = params.model.modelId,
                                usage = it,
                            )
                        }
                    }
                }
            }
        }
    }

    override suspend fun generateText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams
    ): TextGenerationResult {
        val requiredTools = params.model.tools
        if (providerSetting.keyEntries.isEmpty()) {
            val legacyProtocol = if (providerSetting.useResponseApi) ProviderProtocol.OPENAI_RESPONSES else ProviderProtocol.OPENAI_CHAT
            requireBuiltInToolsSupported(legacyProtocol, requiredTools)
            return legacyGenerateText(providerSetting, messages, params)
        }
        val entries = providerSetting.eligibleKeyEntries(requiredTools)
        require(entries.isNotEmpty()) { noEligibleKeyMessage(requiredTools) }
        val runtime = requireNotNull(keyRuntime) {
            "Multi-key provider requires ProviderKeyRuntime"
        }
        val lease = runtime.acquire(providerSetting.id, entries)
        val result = try {
            dispatchGenerateText(providerSetting, lease.entry, messages, params)
        } finally {
            lease.close()
        }
        result.usage?.let {
            withContext(NonCancellable) {
                runCatching {
                    runtime.record(
                        providerId = providerSetting.id,
                        entry = lease.entry,
                        baseUrl = providerSetting.baseUrl,
                        modelId = params.model.modelId,
                        usage = it,
                    )
                }
            }
        }
        return result
    }

    private fun ProviderSetting.OpenAI.activeKeyEntries(): List<ProviderKeyEntry> =
        keyEntries.filter { it.enabled && it.key.isNotBlank() }

    /** 按每个协议实际支持的 BuiltInTools 交集筛选 Key；请求多个工具时 Key 必须支持全部。 */
    private fun ProviderSetting.OpenAI.eligibleKeyEntries(requiredTools: Set<BuiltInTools>): List<ProviderKeyEntry> =
        activeKeyEntries().filter { entry -> requiredTools.all { entry.protocol.supportsBuiltInTool(it) } }

    private fun requireBuiltInToolsSupported(protocol: ProviderProtocol, tools: Set<BuiltInTools>) {
        if (tools.isEmpty()) return
        val unsupported = tools.filter { !protocol.supportsBuiltInTool(it) }
        require(unsupported.isEmpty()) {
            "Protocol $protocol does not support built-in tools: ${unsupported.joinToString { it.toString() }}"
        }
    }

    private fun noEligibleKeyMessage(requiredTools: Set<BuiltInTools>): String =
        if (requiredTools.isEmpty()) "No enabled API keys"
        else "No enabled API key supports the requested built-in tools: ${requiredTools.joinToString { it.toString() }}"

    private fun ProviderSetting.OpenAI.preferredKeyEntry(): ProviderKeyEntry? =
        activeKeyEntries().firstOrNull { it.protocol == ProviderProtocol.OPENAI_CHAT }
            ?: activeKeyEntries().firstOrNull()

    private fun auxiliaryKey(providerSetting: ProviderSetting.OpenAI): String =
        if (providerSetting.keyEntries.isEmpty()) {
            keyRoulette.next(providerSetting.apiKey, providerSetting.id.toString())
        } else {
            providerSetting.preferredKeyEntry()?.key ?: error("No enabled API keys")
        }

    private suspend fun legacyStreamText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = if (providerSetting.useResponseApi) {
        responseAPI.streamText(providerSetting, messages, params)
    } else {
        chatCompletionsAPI.streamText(providerSetting, messages, params)
    }

    private suspend fun legacyGenerateText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult = if (providerSetting.useResponseApi) {
        responseAPI.generateText(providerSetting, messages, params)
    } else {
        chatCompletionsAPI.generateText(providerSetting, messages, params)
    }

    private suspend fun dispatchStreamText(
        providerSetting: ProviderSetting.OpenAI,
        entry: ProviderKeyEntry,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = when (entry.protocol) {
        ProviderProtocol.OPENAI_CHAT -> chatCompletionsAPI.streamText(
            providerSetting = providerSetting.copy(apiKey = entry.key, useResponseApi = false),
            messages = messages,
            params = params,
        )

        ProviderProtocol.OPENAI_RESPONSES -> responseAPI.streamText(
            providerSetting = providerSetting.copy(apiKey = entry.key, useResponseApi = true),
            messages = messages,
            params = params,
        )

        ProviderProtocol.ANTHROPIC -> claudeProvider.streamText(
            providerSetting = providerSetting.toClaudeSetting(entry.key),
            messages = messages,
            params = params,
        )

        ProviderProtocol.GEMINI -> googleProvider.streamText(
            providerSetting = providerSetting.toGoogleSetting(entry.key),
            messages = messages,
            params = params,
        )
    }

    private suspend fun dispatchGenerateText(
        providerSetting: ProviderSetting.OpenAI,
        entry: ProviderKeyEntry,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult = when (entry.protocol) {
        ProviderProtocol.OPENAI_CHAT -> chatCompletionsAPI.generateText(
            providerSetting = providerSetting.copy(apiKey = entry.key, useResponseApi = false),
            messages = messages,
            params = params,
        )

        ProviderProtocol.OPENAI_RESPONSES -> responseAPI.generateText(
            providerSetting = providerSetting.copy(apiKey = entry.key, useResponseApi = true),
            messages = messages,
            params = params,
        )

        ProviderProtocol.ANTHROPIC -> claudeProvider.generateText(
            providerSetting = providerSetting.toClaudeSetting(entry.key),
            messages = messages,
            params = params,
        )

        ProviderProtocol.GEMINI -> googleProvider.generateText(
            providerSetting = providerSetting.toGoogleSetting(entry.key),
            messages = messages,
            params = params,
        )
    }

    private fun ProviderSetting.OpenAI.toClaudeSetting(key: String): ProviderSetting.Claude {
        val base = baseUrl.trimEnd('/')
        val anthropicBaseUrl = when {
            base.endsWith("/v1beta") -> base.removeSuffix("/v1beta") + "/v1"
            base.endsWith("/v1") -> base
            else -> "$base/v1"
        }
        return ProviderSetting.Claude(
            id = id,
            enabled = enabled,
            name = name,
            models = models,
            customHeaders = customHeaders,
            apiKey = key,
            baseUrl = anthropicBaseUrl,
        )
    }

    private fun ProviderSetting.OpenAI.toGoogleSetting(key: String): ProviderSetting.Google {
        val base = baseUrl.trimEnd('/')
        val root = when {
            base.endsWith("/v1beta") -> base.removeSuffix("/v1beta")
            base.endsWith("/v1") -> base.removeSuffix("/v1")
            else -> base
        }
        return ProviderSetting.Google(
            id = id,
            enabled = enabled,
            name = name,
            models = models,
            customHeaders = customHeaders,
            apiKey = key,
            baseUrl = "$root/v1beta",
        )
    }

    override suspend fun generateEmbedding(
        providerSetting: ProviderSetting.OpenAI,
        params: EmbeddingGenerationParams
    ): EmbeddingGenerationResult = withContext(Dispatchers.IO) {
        require(params.input.isNotEmpty()) { "Embedding input cannot be empty" }

        val key = auxiliaryKey(providerSetting)
        val requestBody = json.encodeToString(
            buildJsonObject {
                put("model", params.model.modelId)
                if (params.input.size == 1) {
                    put("input", params.input.first())
                } else {
                    putJsonArray("input") {
                        params.input.forEach { add(JsonPrimitive(it)) }
                    }
                }
                params.dimensions?.let { put("dimensions", it) }
            }.mergeCustomBody(params.customBody)
        )

        val request = Request.Builder()
            .url("${providerSetting.baseUrl}/embeddings")
            .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).await()
        if (!response.isSuccessful) {
            error("Failed to generate embedding: ${response.code} ${response.body?.string()}")
        }

        val bodyStr = response.body?.string() ?: ""
        val bodyJson = json.parseToJsonElement(bodyStr).jsonObject
        val data = bodyJson["data"]?.jsonArray ?: error("No data in response")
        val model = bodyJson["model"]?.jsonPrimitive?.contentOrNull ?: params.model.modelId

        val embeddings = data.map { embeddingJson ->
            val embeddingArray = embeddingJson.jsonObject["embedding"]?.jsonArray
                ?: error("No embedding in response")
            embeddingArray.map { it.jsonPrimitive.content.toFloat() }
        }

        EmbeddingGenerationResult(
            model = model,
            embeddings = embeddings
        )
    }

    override suspend fun generateImage(
        providerSetting: ProviderSetting,
        params: ImageGenerationParams
    ): Flow<ImageGenerationItem> = flow {
        require(providerSetting is ProviderSetting.OpenAI) {
            "Expected OpenAI provider setting"
        }

        val key = auxiliaryKey(providerSetting)

        val requestBody = json.encodeToString(
            buildJsonObject {
                put("model", params.model.modelId)
                put("prompt", params.prompt)
                put("n", params.numOfImages)

                // 只匹配 x.ai 本身及其子域名，避免 "xxx-max.ai" 之类的中转域名被误判
                val host = providerSetting.baseUrl.toHttpUrlOrNull()?.host?.lowercase()
                val isGrok = host == "x.ai" || host?.endsWith(".x.ai") == true ||
                    params.model.modelId.contains("grok", ignoreCase = true)

                if (params.size.isNotBlank() && !params.size.equals("auto", ignoreCase = true) && !isGrok) {
                    put("size", params.size)
                }
            }
                .mergeCustomBody(params.customBody)
        )

        logRequestBody(TAG, "generateImage") { requestBody.toString() }

        val request = Request.Builder()
            .url("${providerSetting.baseUrl}/images/generations")
            .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .configureReferHeaders(providerSetting.baseUrl)
            .build()

        val items = withContext(Dispatchers.IO) {
            val response = client.newCall(request).await()
            if (!response.isSuccessful) {
                error("Failed to generate image: ${response.code} ${response.body?.string()}")
            }
            parseImageResponse(response.body.string())
        }

        items.forEach { emit(it) }
    }

    override suspend fun editImage(
        providerSetting: ProviderSetting,
        params: ImageEditParams
    ): Flow<ImageGenerationItem> = flow {
        require(providerSetting is ProviderSetting.OpenAI) {
            "Expected OpenAI provider setting"
        }
        require(params.images.isNotEmpty()) {
            "At least one image is required"
        }

        val key = auxiliaryKey(providerSetting)

        // OpenRouter 没有 /images/edits，参考图通过图像生成接口的 input_references 传入
        if (providerSetting.baseUrl.toHttpUrlOrNull()?.host?.lowercase() == "openrouter.ai") {
            editImageWithInputReferences(providerSetting, params, key).forEach { emit(it) }
            return@flow
        }

        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", params.model.modelId)
            .addFormDataPart("prompt", params.prompt)
            .addFormDataPart("n", params.numOfImages.toString())
        if (params.size.isNotBlank()) {
            bodyBuilder.addFormDataPart("size", params.size)
        }

        val imageFieldName = if (params.images.size == 1) "image" else "image[]"
        params.images.forEach { path ->
            val imageFile = File(path)
            require(imageFile.exists()) {
                "Image file does not exist: $path"
            }
            require(imageFile.extension.lowercase() in SUPPORTED_EDIT_IMAGE_EXTENSIONS) {
                "Unsupported image file type for OpenAI edit: ${imageFile.extension}"
            }
            bodyBuilder.addFormDataPart(
                imageFieldName,
                imageFile.name,
                imageFile.asRequestBody(imageFile.imageMediaType().toMediaType())
            )
        }

        params.customBody.forEach { customBody ->
            val value = when (val element = customBody.value) {
                is JsonPrimitive -> element.contentOrNull ?: element.toString()
                else -> element.toString()
            }
            bodyBuilder.addFormDataPart(customBody.key, value)
        }

        val request = Request.Builder()
            .url("${providerSetting.baseUrl}/images/edits")
            .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
            .addHeader("Authorization", "Bearer $key")
            .post(bodyBuilder.build())
            .configureReferHeaders(providerSetting.baseUrl)
            .build()

        val items = withContext(Dispatchers.IO) {
            val response = client.newCall(request).await()
            if (!response.isSuccessful) {
                error("Failed to edit image: ${response.code} ${response.body?.string()}")
            }
            parseImageResponse(response.body.string())
        }

        items.forEach { emit(it) }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun editImageWithInputReferences(
        providerSetting: ProviderSetting.OpenAI,
        params: ImageEditParams,
        key: String,
    ): List<ImageGenerationItem> = withContext(Dispatchers.IO) {
        val requestBody = json.encodeToString(
            buildJsonObject {
                put("model", params.model.modelId)
                put("prompt", params.prompt)
                put("n", params.numOfImages)
                if (params.size.isNotBlank() && !params.size.equals("auto", ignoreCase = true)) {
                    put("size", params.size)
                }
                putJsonArray("input_references") {
                    params.images.forEach { path ->
                        val imageFile = File(path)
                        require(imageFile.exists()) {
                            "Image file does not exist: $path"
                        }
                        addJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put(
                                    "url",
                                    "data:${imageFile.imageMediaType()};base64,${Base64.encode(imageFile.readBytes())}"
                                )
                            }
                        }
                    }
                }
            }
                .mergeCustomBody(params.customBody)
        )

        val request = Request.Builder()
            .url("${providerSetting.baseUrl}/images/generations")
            .headers(providerSetting.mergeCustomHeaders(params.customHeaders))
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .configureReferHeaders(providerSetting.baseUrl)
            .build()

        val response = client.newCall(request).await()
        if (!response.isSuccessful) {
            error("Failed to edit image: ${response.code} ${response.body?.string()}")
        }
        parseImageResponse(response.body.string())
    }

    private suspend fun parseImageResponse(bodyStr: String): List<ImageGenerationItem> {
        val body = json.parseToJsonElement(bodyStr).jsonObject
        val defaultFormat = body["output_format"]?.jsonPrimitive?.contentOrNull ?: "png"
        val data = body["data"]?.jsonArray ?: error("No data in image response")
        return data.map { element ->
            val obj = element.jsonObject
            val b64Json = obj["b64_json"]?.jsonPrimitive?.contentOrNull
            if (b64Json != null) {
                val outputFormat = obj["output_format"]?.jsonPrimitive?.contentOrNull ?: defaultFormat
                ImageGenerationItem(
                    data = b64Json,
                    mimeType = outputFormat.toImageMimeType(),
                )
            } else {
                val url = obj["url"]?.jsonPrimitive?.contentOrNull
                    ?: error("No b64_json or url in image response")
                downloadImageAsBase64(url)
            }
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun downloadImageAsBase64(url: String): ImageGenerationItem {
        val request = Request.Builder()
            .url(url)
            .get()
            .build()

        val response = client.newCall(request).await()
        if (!response.isSuccessful) {
            error("Failed to download generated image: ${response.code} ${response.body.string()}")
        }

        val body = response.body
        val mimeType = body.contentType()?.toString() ?: "image/png"
        val base64 = Base64.encode(body.bytes())

        return ImageGenerationItem(
            data = base64,
            mimeType = mimeType
        )
    }

    private fun File.imageMediaType(): String = when (extension.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "image/png"
    }

    private fun String.toImageMimeType(): String = when (lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "image/png"
    }

    companion object {
        private val SUPPORTED_EDIT_IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")
    }
}
