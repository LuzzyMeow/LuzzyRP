package me.rerere.ai.local.llamacpp

import java.io.IOException

/** 本地生成失败的分类；调用方只依赖这些类型决定提示与重试策略。 */
sealed class LlamaCppError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** 请求自身不合法（必填字段为空等）。 */
    class InvalidRequest(message: String, cause: Throwable? = null) : LlamaCppError(message, cause)

    /** 模型文件加载或上下文创建失败（路径不存在、GGUF 损坏、内存不足）。 */
    class ModelLoad(message: String, cause: Throwable? = null) : LlamaCppError(message, cause)

    /** 提示词超过模型上下文窗口。 */
    class ContextOverflow(message: String, cause: Throwable? = null) : LlamaCppError(message, cause)

    /** native 返回了契约之外的状态（未知结束码等）。 */
    class Protocol(message: String, cause: Throwable? = null) : LlamaCppError(message, cause)

    /** 无法加载本地推理库。 */
    class Unavailable(message: String, cause: Throwable? = null) : LlamaCppError(message, cause)

    /** 其余 native/运行时失败。 */
    class Backend(message: String, cause: Throwable? = null) : LlamaCppError(message, cause)
}

/** native 错误码契约：实现侧必须按这些码抛出 [LlamaCppNativeException]。 */
enum class LlamaCppNativeErrorCode(val code: Int) {
    UNKNOWN(0),
    MODEL_LOAD(1),
    CONTEXT_OVERFLOW(2),
    BACKEND(3),
    MODEL_NOT_FOUND(4),
    CONTEXT_CREATE(5),
    INVALID_REQUEST(6),
    ;

    companion object {
        fun fromCode(code: Int): LlamaCppNativeErrorCode = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** JNI 边界的失败载体：把 native 的错误码与消息一起带回 Kotlin。 */
class LlamaCppNativeException(
    val errorCode: LlamaCppNativeErrorCode,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/** 把任意异常映射为契约错误；已是 [LlamaCppError] 的原样返回。 */
fun Throwable.toLlamaCppError(): LlamaCppError = when (this) {
    is LlamaCppError -> this
    is LlamaCppNative.NativeFailure -> nativeFailure(code, message).toLlamaCppError()
    is LlamaCppNativeException -> when (errorCode) {
        LlamaCppNativeErrorCode.MODEL_LOAD,
        LlamaCppNativeErrorCode.MODEL_NOT_FOUND,
        LlamaCppNativeErrorCode.CONTEXT_CREATE -> LlamaCppError.ModelLoad(message ?: "model load failed", this)
        LlamaCppNativeErrorCode.CONTEXT_OVERFLOW -> LlamaCppError.ContextOverflow(message ?: "context overflow", this)
        LlamaCppNativeErrorCode.INVALID_REQUEST -> LlamaCppError.InvalidRequest(message ?: "invalid request", this)
        LlamaCppNativeErrorCode.UNKNOWN, LlamaCppNativeErrorCode.BACKEND ->
            LlamaCppError.Backend(message ?: "native backend failure", this)
    }
    is LinkageError -> LlamaCppError.Unavailable(message ?: "llama.cpp JNI library is unavailable", this)
    is IllegalArgumentException -> LlamaCppError.InvalidRequest(message ?: "invalid request", this)
    else -> LlamaCppError.Backend(message ?: javaClass.simpleName, this)
}

internal fun nativeFailure(code: Int, message: String?) = LlamaCppNativeException(
    LlamaCppNativeErrorCode.fromCode(code),
    message ?: "llama.cpp error $code",
)
