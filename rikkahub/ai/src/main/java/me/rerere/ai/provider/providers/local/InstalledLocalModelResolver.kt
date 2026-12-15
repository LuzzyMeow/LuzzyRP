package me.rerere.ai.provider.providers.local

import me.rerere.ai.util.HttpException
import me.rerere.ai.provider.ModelType

/** 仅包含下载器已验证的、可交给 llama.cpp 的绝对文件路径。 */
data class InstalledLocalModel(
    val id: String,
    val displayName: String,
    val absolutePath: String,
    val contextLength: Int = 4096,
    val type: ModelType = ModelType.CHAT,
)

/** app 层拥有目录与安装标记，ai 层通过此接口读取。每次生成前重新解析安装状态。 */
interface InstalledLocalModelResolver {
    suspend fun listInstalled(): List<InstalledLocalModel>

    /** 不可用时抛出携带明确错误枚举的 [LocalModelProviderException]。 */
    suspend fun resolve(modelId: String): InstalledLocalModel
}

enum class LocalModelProviderError {
    UNKNOWN_MODEL,
    NOT_INSTALLED,
    UNVERIFIED,
    INVALID_REQUEST,
    MODEL_LOAD,
    CONTEXT_OVERFLOW,
    UNAVAILABLE,
    PROTOCOL,
    BACKEND,
}

/** 继承现有 Provider 异常类型，保留本地分类和底层原因。 */
class LocalModelProviderException(
    val code: LocalModelProviderError,
    message: String,
    cause: Throwable? = null,
) : HttpException(message) {
    init {
        if (cause != null) initCause(cause)
    }
}
