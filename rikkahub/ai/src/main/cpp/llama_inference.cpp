#include <jni.h>
#include <llama.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <limits>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <sys/stat.h>
#include <unordered_map>
#include <vector>

namespace {

// Keep these values aligned with LlamaCppNativeErrorCode / LlamaCppNativeFinishCode.
enum ErrorCode { MODEL_LOAD = 1, CONTEXT_OVERFLOW = 2, BACKEND = 3,
                 MODEL_NOT_FOUND = 4, CONTEXT_CREATE = 5, INVALID_REQUEST = 6 };
enum FinishCode { EOS = 0, MAX_TOKENS = 1, STOP = 2, CANCELLED = 3, ERROR = 4 };

struct Failure : std::runtime_error {
    int code;
    Failure(int code, const char * message) : std::runtime_error(message), code(code) {}
};
struct Cancelled {};
struct JavaException {};

struct Session {
    std::atomic<bool> cancelled{false};
    std::mutex generation;
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model{nullptr, llama_model_free};
    std::unique_ptr<llama_context, decltype(&llama_free)> context{nullptr, llama_free};
    // Reverse member destruction frees the context before the model.
};

std::once_flag backendOnce;
std::mutex sessionsMutex;
std::unordered_map<jlong, std::shared_ptr<Session>> sessions;
jlong nextHandle = 1;

void initBackend() {
    // Backend state is process-wide. Freeing it while another handle is alive is unsafe.
    std::call_once(backendOnce, llama_backend_init);
}

bool shouldAbort(void * data) {
    return static_cast<Session *>(data)->cancelled.load();
}

std::shared_ptr<Session> findSession(jlong handle) {
    std::lock_guard<std::mutex> lock(sessionsMutex);
    const auto found = sessions.find(handle);
    if (found == sessions.end()) throw Failure(INVALID_REQUEST, "Unknown or freed llama.cpp handle");
    return found->second;
}

std::string readBytes(JNIEnv * env, jbyteArray bytes) {
    if (!bytes) throw Failure(INVALID_REQUEST, "Missing UTF-8 input");
    const auto size = env->GetArrayLength(bytes);
    std::string text(size, '\0');
    if (size) env->GetByteArrayRegion(bytes, 0, size, reinterpret_cast<jbyte *>(&text[0]));
    if (env->ExceptionCheck()) throw JavaException{};
    return text;
}

void throwFailure(JNIEnv * env, int code, const char * message) {
    if (env->ExceptionCheck()) return;
    auto type = env->FindClass("me/rerere/ai/local/llamacpp/LlamaCppNative$NativeFailure");
    if (!type) return;
    auto constructor = env->GetMethodID(type, "<init>", "(ILjava/lang/String;)V");
    auto text = env->NewStringUTF(message);
    if (constructor && text) {
        auto exception = static_cast<jthrowable>(env->NewObject(type, constructor, code, text));
        if (exception) {
            env->Throw(exception);
            env->DeleteLocalRef(exception);
        }
    }
    if (text) env->DeleteLocalRef(text);
    env->DeleteLocalRef(type);
}

class Callback {
public:
    Callback(JNIEnv * env, jobject object) : env(env), object(object) {
        if (!object) throw Failure(INVALID_REQUEST, "Missing token callback");
        auto type = env->GetObjectClass(object);
        tokenMethod = env->GetMethodID(type, "onToken", "([B)Z");
        finishMethod = env->GetMethodID(type, "onFinished", "(IIILjava/lang/String;)V");
        env->DeleteLocalRef(type);
        if (env->ExceptionCheck()) throw JavaException{};
    }

    void token(const std::string & text) {
        if (text.empty()) return;
        auto bytes = env->NewByteArray(static_cast<jsize>(text.size()));
        if (!bytes) throw JavaException{};
        env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(text.size()),
                                reinterpret_cast<const jbyte *>(text.data()));
        if (env->ExceptionCheck()) {
            env->DeleteLocalRef(bytes);
            throw JavaException{};
        }
        const auto accepted = env->CallBooleanMethod(object, tokenMethod, bytes);
        env->DeleteLocalRef(bytes);
        if (env->ExceptionCheck()) throw JavaException{};
        if (!accepted) throw Cancelled{};
    }

    void finish(int reason, int count, int code = 0, const char * message = "") {
        auto text = env->NewStringUTF(message);
        if (!text) throw JavaException{};
        env->CallVoidMethod(object, finishMethod, reason, count, code, text);
        env->DeleteLocalRef(text);
        if (env->ExceptionCheck()) throw JavaException{};
    }

private:
    JNIEnv * env;
    jobject object;
    jmethodID tokenMethod;
    jmethodID finishMethod;
};

// A token may end halfway through a UTF-8 codepoint. Hold it until the next piece,
// replacing malformed sequences just as Kotlin's UTF-8 decoder does.
class TextStream {
public:
    explicit TextStream(Callback & callback) : callback(callback) {}

    void append(const std::string & piece) {
        pending += piece;
        flush(false);
    }

    void finish() { flush(true); }

private:
    void flush(bool final) {
        std::string output;
        size_t pos = 0;
        while (pos < pending.size()) {
            const auto first = static_cast<unsigned char>(pending[pos]);
            size_t width = first < 0x80 ? 1 : first >= 0xc2 && first <= 0xdf ? 2 :
                           first >= 0xe0 && first <= 0xef ? 3 : first >= 0xf0 && first <= 0xf4 ? 4 : 0;
            if (width && pos + width > pending.size() && !final) break;
            bool valid = width && pos + width <= pending.size();
            for (size_t i = 1; valid && i < width; ++i) {
                const auto c = static_cast<unsigned char>(pending[pos + i]);
                valid = c >= 0x80 && c <= 0xbf;
            }
            if (valid && width >= 3) {
                const auto second = static_cast<unsigned char>(pending[pos + 1]);
                valid = !(first == 0xe0 && second < 0xa0) && !(first == 0xed && second >= 0xa0) &&
                        !(first == 0xf0 && second < 0x90) && !(first == 0xf4 && second >= 0x90);
            }
            if (valid) {
                output.append(pending, pos, width);
                pos += width;
            } else {
                output += "\xef\xbf\xbd";
                ++pos;
            }
        }
        pending.erase(0, pos);
        callback.token(output);
    }

    Callback & callback;
    std::string pending;
};

struct ChatMessage {
    std::string role;
    std::string content;
};

std::string applyTemplate(llama_model * model, const std::string & prompt, const std::vector<ChatMessage> & chat) {
    std::vector<llama_chat_message> messages;
    if (chat.empty()) {
        if (prompt.find('\0') != std::string::npos) throw Failure(INVALID_REQUEST, "Chat content contains NUL");
        messages.push_back({"user", prompt.c_str()});
    } else {
        for (const auto & message : chat) {
            if (message.content.find('\0') != std::string::npos) throw Failure(INVALID_REQUEST, "Chat content contains NUL");
            if (message.role != "system" && message.role != "user" && message.role != "assistant") {
                throw Failure(INVALID_REQUEST, "Unsupported chat role");
            }
            messages.push_back({message.role.c_str(), message.content.c_str()});
        }
    }
    // A missing model template uses llama.cpp's documented ChatML fallback.
    const auto * tmpl = llama_model_chat_template(model, nullptr);
    const auto required = llama_chat_apply_template(tmpl, messages.data(), messages.size(), true, nullptr, 0);
    if (required < 0) throw Failure(INVALID_REQUEST, "Model chat template is unsupported by llama_chat_apply_template");
    std::string formatted(static_cast<size_t>(required) + 1, '\0');
    const auto size = llama_chat_apply_template(tmpl, messages.data(), messages.size(), true, &formatted[0],
                                               static_cast<int32_t>(formatted.size()));
    if (size < 0 || size > required) throw Failure(BACKEND, "Chat template rendering failed");
    formatted.resize(size);
    return formatted;
}

std::string tokenPiece(const llama_vocab * vocab, llama_token token) {
    std::string piece(256, '\0');
    auto size = llama_token_to_piece(vocab, token, &piece[0], static_cast<int32_t>(piece.size()), 0, false);
    if (size < 0) {
        piece.resize(-size);
        size = llama_token_to_piece(vocab, token, &piece[0], static_cast<int32_t>(piece.size()), 0, false);
    }
    if (size < 0) throw Failure(BACKEND, "Token to UTF-8 conversion failed");
    piece.resize(size);
    return piece;
}

jobject makeEmbeddingResult(JNIEnv * env, const std::vector<float> & vector, int dimension, int poolingType) {
    auto type = env->FindClass("me/rerere/ai/local/llamacpp/LlamaCppNative$EmbeddingResult");
    if (!type) throw JavaException{};
    auto constructor = env->GetMethodID(type, "<init>", "([FII)V");
    if (!constructor) {
        env->DeleteLocalRef(type);
        throw JavaException{};
    }
    auto values = env->NewFloatArray(static_cast<jsize>(vector.size()));
    if (!values) {
        env->DeleteLocalRef(type);
        throw JavaException{};
    }
    env->SetFloatArrayRegion(values, 0, static_cast<jsize>(vector.size()), vector.data());
    if (env->ExceptionCheck()) {
        env->DeleteLocalRef(values);
        env->DeleteLocalRef(type);
        throw JavaException{};
    }
    auto result = env->NewObject(type, constructor, values, dimension, poolingType);
    env->DeleteLocalRef(values);
    env->DeleteLocalRef(type);
    if (!result || env->ExceptionCheck()) throw JavaException{};
    return result;
}

jobject embed(JNIEnv * env, const std::string & path, const std::string & text, int nCtx, int nThreads) {
    if (path.empty() || path[0] != '/' || path.find('\0') != std::string::npos ||
        text.empty() || text.find('\0') != std::string::npos || nCtx < 1 || nThreads < 1) {
        throw Failure(INVALID_REQUEST, "Expected absolute model path, non-empty UTF-8 text, and positive context/threads");
    }
    struct stat info{};
    if (stat(path.c_str(), &info) != 0 || !S_ISREG(info.st_mode)) {
        throw Failure(MODEL_NOT_FOUND, "GGUF embedding model file does not exist or is not readable");
    }
    initBackend();
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model(nullptr, llama_model_free);
    auto modelParams = llama_model_default_params();
    modelParams.n_gpu_layers = 0;
    model.reset(llama_model_load_from_file(path.c_str(), modelParams));
    if (!model) throw Failure(MODEL_LOAD, "Failed to load GGUF embedding model");
    if (llama_model_has_encoder(model.get()) && llama_model_has_decoder(model.get())) {
        throw Failure(MODEL_LOAD, "Encoder-decoder embedding GGUF models are unsupported");
    }
    const auto dimension = llama_model_n_embd(model.get());
    if (dimension <= 0) throw Failure(MODEL_LOAD, "Embedding model has no output dimension");

    auto contextParams = llama_context_default_params();
    contextParams.n_ctx = static_cast<uint32_t>(nCtx);
    contextParams.n_batch = static_cast<uint32_t>(nCtx);
    contextParams.n_ubatch = contextParams.n_batch;
    contextParams.n_threads = nThreads;
    contextParams.n_threads_batch = nThreads;
    contextParams.embeddings = true;
    contextParams.pooling_type = LLAMA_POOLING_TYPE_UNSPECIFIED;
    auto context = std::unique_ptr<llama_context, decltype(&llama_free)>(
            llama_init_from_model(model.get(), contextParams), llama_free);
    if (!context) throw Failure(CONTEXT_CREATE, "Failed to create llama.cpp embedding context");
    const auto pooling = llama_pooling_type(context.get());
    if (pooling == LLAMA_POOLING_TYPE_NONE) {
        throw Failure(INVALID_REQUEST, "Embedding model metadata resolved pooling type NONE");
    }

    const auto * vocab = llama_model_get_vocab(model.get());
    auto count = llama_tokenize(vocab, text.data(), static_cast<int32_t>(text.size()), nullptr, 0, true, true);
    if (count > 0 || count == std::numeric_limits<int32_t>::min()) {
        throw Failure(BACKEND, "Embedding text tokenization failed");
    }
    count = -count;
    if (count <= 0 || static_cast<uint32_t>(count) > llama_n_ctx(context.get())) {
        throw Failure(CONTEXT_OVERFLOW, "Embedding text exceeds context window");
    }
    std::vector<llama_token> tokens(static_cast<size_t>(count));
    if (llama_tokenize(vocab, text.data(), static_cast<int32_t>(text.size()), tokens.data(), count, true, true) != count) {
        throw Failure(BACKEND, "Embedding text tokenization failed");
    }
    llama_memory_clear(llama_get_memory(context.get()), true);
    std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)> batch(
            llama_batch_ext_init(context.get()), llama_batch_ext_free);
    if (!batch) throw Failure(BACKEND, "Unable to allocate embedding batch");
    for (int i = 0; i < count; ++i) {
        const auto index = llama_batch_ext_add_token(batch.get(), 0, tokens[static_cast<size_t>(i)]);
        const llama_pos position = i;
        if (index < 0 || !llama_batch_ext_set_pos(batch.get(), index, &position)) {
            throw Failure(BACKEND, "Unable to prepare embedding batch");
        }
        if (i == count - 1 && !llama_batch_ext_set_output_embd(batch.get(), index, true)) {
            throw Failure(BACKEND, "Unable to request embedding output");
        }
    }
    const auto status = llama_process(context.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get());
    if (status != 0) throw Failure(status == 1 ? CONTEXT_OVERFLOW : BACKEND, "llama_process failed for embedding");
    const auto * values = llama_get_embeddings_seq(context.get(), 0);
    if (!values) throw Failure(BACKEND, "llama.cpp returned no pooled embedding");
    double norm = 0.0;
    for (int i = 0; i < dimension; ++i) norm += static_cast<double>(values[i]) * values[i];
    norm = std::sqrt(norm);
    if (!std::isfinite(norm) || norm <= 0.0) throw Failure(BACKEND, "Embedding vector has no finite norm");
    std::vector<float> output(static_cast<size_t>(dimension));
    for (int i = 0; i < dimension; ++i) output[static_cast<size_t>(i)] = static_cast<float>(values[i] / norm);
    return makeEmbeddingResult(env, output, dimension, static_cast<int>(pooling));
}

void decode(Session & session, llama_batch_ext * batch, const llama_token * tokens, int count, int position) {
    if (session.cancelled.load()) throw Cancelled{};
    llama_batch_ext_clear(batch);
    for (int i = 0; i < count; ++i) {
        const auto index = llama_batch_ext_add_token(batch, 0, tokens[i]);
        const llama_pos pos = position + i;
        if (index < 0 || !llama_batch_ext_set_pos(batch, index, &pos)) {
            throw Failure(BACKEND, "Unable to prepare inference batch");
        }
    }
    if (!llama_batch_ext_set_output_logits(batch, count - 1, true)) {
        throw Failure(BACKEND, "Unable to request output logits");
    }
    const auto status = llama_process(session.context.get(), LLAMA_PROCESS_TYPE_DECODE, batch);
    if (session.cancelled.load()) throw Cancelled{};
    if (status != 0) {
        if (status == 1) throw Failure(CONTEXT_OVERFLOW, "No KV cache slot available");
        throw Failure(BACKEND, "llama_process failed to decode batch");
    }
}

int generate(Session & session, std::string prompt, bool chat, int maxTokens, float temperature,
             int topK, float topP, int seed, const std::vector<std::string> & stops,
             const std::vector<ChatMessage> & messages, Callback & callback, int & generated) {
    if (session.cancelled.load()) throw Cancelled{};
    if (maxTokens < 1 || topK < 1 || !std::isfinite(temperature) || temperature < 0 ||
        !std::isfinite(topP) || topP < 0 || topP > 1) {
        throw Failure(INVALID_REQUEST, "Invalid sampling parameters");
    }
    auto * ctx = session.context.get();
    auto * model = session.model.get();
    const auto * vocab = llama_model_get_vocab(model);
    if (!chat && !messages.empty()) throw Failure(INVALID_REQUEST, "Chat messages require template rendering");
    if (chat) prompt = applyTemplate(model, prompt, messages);
    if (prompt.size() > static_cast<size_t>(std::numeric_limits<int32_t>::max() - 1)) {
        throw Failure(CONTEXT_OVERFLOW, "Prompt is too large");
    }
    auto count = llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()), nullptr, 0, true, true);
    if (count > 0 || count == std::numeric_limits<int32_t>::min()) throw Failure(BACKEND, "Prompt tokenization failed");
    count = -count;
    if (count <= 0) throw Failure(INVALID_REQUEST, "Prompt has no tokens");
    if (static_cast<uint32_t>(count) >= llama_n_ctx(ctx)) throw Failure(CONTEXT_OVERFLOW, "Prompt exceeds context window");
    std::vector<llama_token> tokens(count);
    if (llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()), tokens.data(), count, true, true) != count) {
        throw Failure(BACKEND, "Prompt tokenization failed");
    }
    llama_memory_clear(llama_get_memory(ctx), true);
    std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)> batch(llama_batch_ext_init(ctx), llama_batch_ext_free);
    if (!batch) throw Failure(BACKEND, "Unable to allocate inference batch");
    for (int offset = 0; offset < count;) {
        const auto size = std::min(count - offset, static_cast<int>(llama_n_batch(ctx)));
        decode(session, batch.get(), tokens.data() + offset, size, offset);
        offset += size;
    }
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
            llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    if (!sampler) throw Failure(BACKEND, "Unable to create sampler");
    if (temperature == 0) {
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_k(topK));
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_p(topP, 1));
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_dist(static_cast<uint32_t>(seed)));
    }
    TextStream text(callback);
    std::string pending;
    int reason = MAX_TOKENS;
    for (int i = 0; i < maxTokens; ++i) {
        if (session.cancelled.load()) throw Cancelled{};
        const auto token = llama_sampler_sample(sampler.get(), ctx, -1);
        if (session.cancelled.load()) throw Cancelled{};
        if (llama_vocab_is_eog(vocab, token)) {
            reason = EOS;
            break;
        }
        ++generated;
        pending += tokenPiece(vocab, token);
        size_t stopPosition = std::string::npos;
        for (const auto & stop : stops) stopPosition = std::min(stopPosition, pending.find(stop));
        if (stopPosition != std::string::npos) {
            text.append(pending.substr(0, stopPosition));
            pending.clear();
            reason = STOP;
            break;
        }
        // Retain a suffix that could become a stop string on a later token.
        size_t retained = 0;
        for (const auto & stop : stops) {
            for (size_t length = 1; length < stop.size() && length <= pending.size(); ++length) {
                if (pending.compare(pending.size() - length, length, stop, 0, length) == 0) {
                    retained = std::max(retained, length);
                }
            }
        }
        const auto ready = pending.size() - retained;
        text.append(pending.substr(0, ready));
        pending.erase(0, ready);
        if (i + 1 < maxTokens) {
            if (static_cast<uint32_t>(count) >= llama_n_ctx(ctx)) {
                throw Failure(CONTEXT_OVERFLOW, "Generation exceeds context window");
            }
            decode(session, batch.get(), &token, 1, count++);
        }
    }
    if (session.cancelled.load()) throw Cancelled{};
    text.append(pending);
    text.finish();
    return reason;
}

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_me_rerere_ai_local_llamacpp_LlamaCppNative_nativeInitBackend(JNIEnv * env, jclass) {
    try { initBackend(); }
    catch (...) { throwFailure(env, BACKEND, "llama.cpp backend initialization failed"); }
}

extern "C" JNIEXPORT jlong JNICALL
Java_me_rerere_ai_local_llamacpp_LlamaCppNative_nativeLoadModel(
        JNIEnv * env, jclass, jbyteArray pathBytes, jint nCtx, jint nThreads, jint nGpuLayers) {
    try {
        const auto path = readBytes(env, pathBytes);
        if (path.empty() || path[0] != '/' || path.find('\0') != std::string::npos || nCtx < 1 || nThreads < 1 || nGpuLayers != 0) {
            throw Failure(INVALID_REQUEST, "Expected absolute model path, positive context/threads, and CPU-only GPU layers=0");
        }
        struct stat info{};
        if (stat(path.c_str(), &info) != 0 || !S_ISREG(info.st_mode)) throw Failure(MODEL_NOT_FOUND, "GGUF model file does not exist or is not readable");
        initBackend();
        auto session = std::make_shared<Session>();
        auto modelParams = llama_model_default_params();
        modelParams.n_gpu_layers = 0;
        session->model.reset(llama_model_load_from_file(path.c_str(), modelParams));
        if (!session->model) throw Failure(MODEL_LOAD, "Failed to load GGUF model (invalid format, unsupported architecture, or insufficient memory)");
        if (!llama_model_has_decoder(session->model.get()) || llama_model_has_encoder(session->model.get())) {
            throw Failure(MODEL_LOAD, "This JNI engine requires a decoder-only GGUF model");
        }
        auto contextParams = llama_context_default_params();
        contextParams.n_ctx = nCtx;
        contextParams.n_batch = std::min(nCtx, 512);
        contextParams.n_ubatch = contextParams.n_batch;
        contextParams.n_threads = nThreads;
        contextParams.n_threads_batch = nThreads;
        contextParams.abort_callback = shouldAbort;
        contextParams.abort_callback_data = session.get();
        session->context.reset(llama_init_from_model(session->model.get(), contextParams));
        if (!session->context) throw Failure(CONTEXT_CREATE, "Failed to create llama.cpp context (invalid configuration or insufficient memory)");
        std::lock_guard<std::mutex> lock(sessionsMutex);
        const auto handle = nextHandle++;
        sessions.emplace(handle, std::move(session));
        return handle;
    } catch (const JavaException &) {
        return 0;
    } catch (const Failure & error) {
        throwFailure(env, error.code, error.what());
    } catch (...) {
        throwFailure(env, MODEL_LOAD, "Unexpected failure while loading GGUF model");
    }
    return 0;
}

extern "C" JNIEXPORT jobject JNICALL
Java_me_rerere_ai_local_llamacpp_LlamaCppNative_nativeEmbed(
        JNIEnv * env, jclass, jbyteArray pathBytes, jbyteArray textBytes, jint nCtx, jint nThreads) {
    try {
        return embed(env, readBytes(env, pathBytes), readBytes(env, textBytes), nCtx, nThreads);
    } catch (const JavaException &) {
        return nullptr;
    } catch (const Failure & error) {
        throwFailure(env, error.code, error.what());
    } catch (...) {
        throwFailure(env, BACKEND, "Unexpected failure while computing llama.cpp embedding");
    }
    return nullptr;
}

extern "C" JNIEXPORT void JNICALL
Java_me_rerere_ai_local_llamacpp_LlamaCppNative_nativeGenerate(
        JNIEnv * env, jclass, jlong handle, jbyteArray promptBytes, jboolean chat,
        jint maxTokens, jfloat temperature, jint topK, jfloat topP, jint seed,
        jobjectArray stopBytes, jobject callbackObject, jobjectArray chatRoles, jobjectArray chatContents) {
    // Invoked by NativeLlamaCppBridge's independent Dispatchers.IO worker.
    // JNIEnv and callback references remain confined to this calling worker.
    try {
        Callback callback(env, callbackObject);
        int generated = 0;
        int reason = ERROR;
        int errorCode = 0;
        const char * message = "";
        std::string failureMessage;
        try {
            auto session = findSession(handle);
            std::unique_lock<std::mutex> lock(session->generation, std::try_to_lock);
            if (!lock.owns_lock()) throw Failure(INVALID_REQUEST, "Generation already running on this handle");
            std::vector<std::string> stops;
            if (stopBytes) {
                for (jsize i = 0; i < env->GetArrayLength(stopBytes); ++i) {
                    auto item = static_cast<jbyteArray>(env->GetObjectArrayElement(stopBytes, i));
                    auto stop = readBytes(env, item);
                    env->DeleteLocalRef(item);
                    if (!stop.empty()) stops.push_back(std::move(stop));
                }
            }
            std::vector<ChatMessage> messages;
            if (!chatRoles || !chatContents || env->GetArrayLength(chatRoles) != env->GetArrayLength(chatContents)) {
                throw Failure(INVALID_REQUEST, "Mismatched chat role/content arrays");
            }
            for (jsize i = 0; i < env->GetArrayLength(chatRoles); ++i) {
                auto roleBytes = static_cast<jbyteArray>(env->GetObjectArrayElement(chatRoles, i));
                auto contentBytes = static_cast<jbyteArray>(env->GetObjectArrayElement(chatContents, i));
                messages.push_back({readBytes(env, roleBytes), readBytes(env, contentBytes)});
                env->DeleteLocalRef(roleBytes);
                env->DeleteLocalRef(contentBytes);
            }
            reason = generate(*session, readBytes(env, promptBytes), chat, maxTokens, temperature,
                              topK, topP, seed, stops, messages, callback, generated);
        } catch (const Cancelled &) {
            reason = CANCELLED;
        } catch (const Failure & error) {
            errorCode = error.code;
            failureMessage = error.what();
            message = failureMessage.c_str();
        } catch (const JavaException &) {
            throw;
        } catch (...) {
            errorCode = BACKEND;
            message = "Unexpected llama.cpp generation failure";
        }
        callback.finish(reason, generated, errorCode, message);
    } catch (const JavaException &) {
        // Preserve the pending JVM exception for the bridge's failure/finally path.
    } catch (const Failure & error) {
        throwFailure(env, error.code, error.what());
    } catch (...) {
        throwFailure(env, BACKEND, "Unable to invoke JNI generation callback");
    }
}

extern "C" JNIEXPORT void JNICALL
Java_me_rerere_ai_local_llamacpp_LlamaCppNative_nativeCancel(JNIEnv *, jclass, jlong handle) {
    std::lock_guard<std::mutex> lock(sessionsMutex);
    const auto found = sessions.find(handle);
    if (found != sessions.end()) found->second->cancelled.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_me_rerere_ai_local_llamacpp_LlamaCppNative_nativeFreeModel(JNIEnv *, jclass, jlong handle) {
    std::shared_ptr<Session> released;
    {
        std::lock_guard<std::mutex> lock(sessionsMutex);
        const auto found = sessions.find(handle);
        if (found == sessions.end()) return;
        released = std::move(found->second);
        sessions.erase(found);
    }
    released->cancelled.store(true);
    // A concurrent generation retains shared ownership until it has left llama.cpp.
}
