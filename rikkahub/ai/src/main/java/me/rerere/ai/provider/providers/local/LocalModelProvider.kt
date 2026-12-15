package me.rerere.ai.provider.providers.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import me.rerere.ai.core.MessageRole
import me.rerere.ai.local.llamacpp.FinishReason
import me.rerere.ai.local.llamacpp.JniLlamaCppEngine
import me.rerere.ai.local.llamacpp.LlamaCppChatMessage
import me.rerere.ai.local.llamacpp.LlamaCppEngine
import me.rerere.ai.local.llamacpp.LlamaCppError
import me.rerere.ai.local.llamacpp.LlamaCppEvent
import me.rerere.ai.local.llamacpp.LlamaCppRequest
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.ProviderBackend
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.EmbeddingGenerationParams
import me.rerere.ai.provider.EmbeddingGenerationResult
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.TextGenerationResult
import me.rerere.ai.ui.StreamChunk
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import java.util.UUID
import kotlin.uuid.Uuid

class LocalModelProvider(
    private val resolver: InstalledLocalModelResolver,
    private val engine: LlamaCppEngine = JniLlamaCppEngine(),
) : Provider<ProviderSetting.OpenAI> {
    override suspend fun listModels(providerSetting: ProviderSetting.OpenAI): List<Model> {
        requireLocal(providerSetting)
        return resolver.listInstalled().map { installed ->
            Model(
                modelId = installed.id,
                displayName = installed.displayName,
                id = Uuid.parse(UUID.nameUUIDFromBytes("llama.cpp/${installed.id}".toByteArray(Charsets.UTF_8)).toString()),
                contextLength = installed.contextLength,
                type = installed.type,
            )
        }
    }

    override suspend fun generateText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult {
        val text = StringBuilder()
        var finish: StreamChunk.Finish? = null
        streamText(providerSetting, messages, params).collect { chunk ->
            when (chunk) {
                is StreamChunk.TextDelta -> text.append(chunk.text)
                is StreamChunk.Finish -> finish = chunk
                else -> Unit
            }
        }
        val completed = finish ?: throw LocalModelProviderException(LocalModelProviderError.PROTOCOL, "Local model stream ended without finish")
        return TextGenerationResult(
            id = completed.responseId!!,
            model = params.model.modelId,
            message = UIMessage.assistant(text.toString()),
            finishReason = completed.finishReason,
        )
    }

    override suspend fun streamText(
        providerSetting: ProviderSetting.OpenAI,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> = flow {
        requireLocal(providerSetting)
        val installed = resolver.resolve(params.model.modelId)
        if (installed.type != me.rerere.ai.provider.ModelType.CHAT) {
            invalid("Local text generation requires an installed chat model")
        }
        if (messages.isEmpty() || params.tools.isNotEmpty() || params.model.tools.isNotEmpty()) {
            invalid("Local text generation requires messages and does not support tool execution")
        }
        val chat = messages.map { message ->
            if (message.role == MessageRole.TOOL || message.parts.any {
                    it !is UIMessagePart.Text && it !is UIMessagePart.Reasoning && it !is UIMessagePart.Notice
                }) {
                invalid("Local model supports text messages with system, user, or assistant roles")
            }
            LlamaCppChatMessage(message.role.name.lowercase(), message.toText())
        }
        val request = LlamaCppRequest(
            modelPath = installed.absolutePath,
            prompt = "",
            temperature = params.temperature ?: LlamaCppRequest.DEFAULT_TEMPERATURE,
            topP = params.topP ?: LlamaCppRequest.DEFAULT_TOP_P,
            maxTokens = params.maxTokens ?: LlamaCppRequest.DEFAULT_MAX_TOKENS,
            chatMessages = chat,
        )
        val responseId = Uuid.random().toString()
        val textId = "$responseId/text"
        var finished = false
        emit(StreamChunk.TextStart(textId))
        engine.generate(request).collect { event ->
            if (finished) throw LocalModelProviderException(LocalModelProviderError.PROTOCOL, "Local model emitted data after finish")
            when (event) {
                is LlamaCppEvent.Token -> emit(StreamChunk.TextDelta(textId, event.text))
                is LlamaCppEvent.Failed -> throw event.error
                is LlamaCppEvent.Finished -> {
                    finished = true
                    emit(StreamChunk.TextEnd(textId))
                    emit(StreamChunk.Finish(
                        finishReason = when (event.reason) {
                            FinishReason.END_OF_TEXT, FinishReason.STOP_SEQUENCE -> "stop"
                            FinishReason.MAX_TOKENS -> "length"
                        },
                        responseId = responseId,
                        model = installed.id,
                    ))
                }
            }
        }
        if (!finished) throw LocalModelProviderException(LocalModelProviderError.PROTOCOL, "Local model stream ended without finish")
    }.catch { error ->
        throw error.toLocalException("Local model generation failed")
    }

    override suspend fun generateEmbedding(
        providerSetting: ProviderSetting.OpenAI,
        params: EmbeddingGenerationParams,
    ): EmbeddingGenerationResult {
        requireLocal(providerSetting)
        val installed = try {
            resolver.resolve(params.model.modelId)
        } catch (error: Throwable) {
            throw error.toLocalException("Local embedding model is unavailable")
        }
        if (installed.type != me.rerere.ai.provider.ModelType.EMBEDDING) {
            invalid("Local embedding requires an installed embedding model")
        }
        if (params.dimensions != null && params.dimensions != 1024) {
            invalid("Local Qwen3 embedding output dimension is fixed at 1024")
        }
        val vectors = params.input.map { text ->
            try {
                engine.embed(me.rerere.ai.local.llamacpp.LlamaCppEmbeddingRequest(installed.absolutePath, text)).vector.toList()
            } catch (error: Throwable) {
                throw error.toLocalException("Local embedding failed")
            }
        }
        return EmbeddingGenerationResult(installed.id, vectors)
    }

    private fun requireLocal(setting: ProviderSetting.OpenAI) {
        if (setting.backend != ProviderBackend.LOCAL_LLAMA_CPP) invalid("Expected LOCAL_LLAMA_CPP provider backend")
    }

    private fun invalid(message: String): Nothing =
        throw LocalModelProviderException(LocalModelProviderError.INVALID_REQUEST, message)
}

private fun Throwable.toLocalException(prefix: String): Throwable {
    if (this !is LlamaCppError) return this
    val code = when (this) {
        is LlamaCppError.InvalidRequest -> LocalModelProviderError.INVALID_REQUEST
        is LlamaCppError.ModelLoad -> LocalModelProviderError.MODEL_LOAD
        is LlamaCppError.ContextOverflow -> LocalModelProviderError.CONTEXT_OVERFLOW
        is LlamaCppError.Protocol -> LocalModelProviderError.PROTOCOL
        is LlamaCppError.Unavailable -> LocalModelProviderError.UNAVAILABLE
        is LlamaCppError.Backend -> LocalModelProviderError.BACKEND
    }
    return LocalModelProviderException(code, message ?: prefix, this)
}
