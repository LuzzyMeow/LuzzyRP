package me.rerere.ai.local.llamacpp;

import androidx.annotation.Keep;

/** llama.cpp 的 JNI 入口。阻塞的加载与生成只在 I/O 工作线程调用。 */
@Keep
public final class LlamaCppNative {
    static {
        System.loadLibrary("llamacpp_jni");
    }

    private LlamaCppNative() {
    }

    /** 返回本 .so 编译时针对的 ABI 名（arm64-v8a / x86_64）。 */
    public static native String nativeBuildInfo();

    public static native String nativeLlamaVersion();

    public static native void nativeInitBackend();

    static native long nativeLoadModel(byte[] modelPath, int nCtx, int nThreads, int nGpuLayers)
            throws NativeFailure;

    static native EmbeddingResult nativeEmbed(byte[] modelPath, byte[] text, int nCtx, int nThreads)
            throws NativeFailure;

    static native void nativeGenerate(long handle, byte[] prompt, boolean applyChatTemplate,
            int maxTokens, float temperature, int topK, float topP, int seed,
            byte[][] stopSequences, Callback callback, byte[][] chatRoles, byte[][] chatContents);

    static native void nativeCancel(long handle);

    static native void nativeFreeModel(long handle);

    @Keep
    interface Callback {
        /** UTF-8 文本增量。返回 false 请求停止生成。 */
        boolean onToken(byte[] utf8);

        void onFinished(int reason, int generatedTokens, int errorCode, String message);
    }

    @Keep
    static final class NativeFailure extends Exception {
        final int code;

        NativeFailure(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    @Keep
    public static final class EmbeddingResult {
        public final float[] vector;
        public final int dimension;
        /** llama_pooling_type(ctx), resolved from the GGUF metadata by llama.cpp. */
        public final int poolingType;

        EmbeddingResult(float[] vector, int dimension, int poolingType) {
            this.vector = vector;
            this.dimension = dimension;
            this.poolingType = poolingType;
        }
    }
}
