#include <jni.h>
#include <llama.h>

namespace {

// 编译期目标 ABI：由工具链预定义宏决定，冒烟测试用它把 .so 与运行设备的 ABI 对起来。
const char* const kBuildAbi =
#if defined(__aarch64__)
        "arm64-v8a";
#elif defined(__x86_64__)
        "x86_64";
#elif defined(__arm__)
        "armeabi-v7a";
#elif defined(__i386__)
        "x86";
#else
        "unknown";
#endif

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_me_rerere_ai_local_llamacpp_LlamaCppNative_nativeBuildInfo(JNIEnv* env, jclass) {
    return env->NewStringUTF(kBuildAbi);
}

extern "C" JNIEXPORT jstring JNICALL
Java_me_rerere_ai_local_llamacpp_LlamaCppNative_nativeLlamaVersion(JNIEnv* env, jclass) {
    return env->NewStringUTF(llama_version());
}
