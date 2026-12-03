// The bridge between LlamaEngine (Kotlin) and llama.cpp. Text crosses as UTF-8 byte arrays, so
// emoji and other 4-byte characters survive (JNI's own strings use modified UTF-8).

#include <jni.h>
#ifdef __ANDROID__
#include <android/log.h>
#else
#include <cstdio>
#endif

#include <algorithm>
#include <chrono>
#include <mutex>
#include <string>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"

#define LOG_TAG "ChatUI-llama"
#ifdef __ANDROID__
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#define LOGE(...) std::fprintf(stderr, __VA_ARGS__)
#endif

namespace {

struct Session {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_batch_ext * batch = nullptr;
    int n_batch = 512;
};

std::string bytes_to_string(JNIEnv * env, jbyteArray bytes) {
    if (bytes == nullptr) return {};
    const jsize n = env->GetArrayLength(bytes);
    std::string s(static_cast<size_t>(n), '\0');
    env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte *>(s.data()));
    return s;
}

jbyteArray string_to_bytes(JNIEnv * env, const std::string & s) {
    jbyteArray out = env->NewByteArray(static_cast<jsize>(s.size()));
    env->SetByteArrayRegion(out, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte *>(s.data()));
    return out;
}

// The length of the longest prefix of s that doesn't end inside a UTF-8 character.
size_t complete_utf8(const std::string & s) {
    size_t n = s.size();
    size_t back = 0;
    while (back < n && back < 4 && (static_cast<unsigned char>(s[n - 1 - back]) & 0xC0) == 0x80) back++;
    if (back == n) return n;
    const unsigned char lead = static_cast<unsigned char>(s[n - 1 - back]);
    size_t need = 1;
    if ((lead & 0xE0) == 0xC0) need = 2;
    else if ((lead & 0xF0) == 0xE0) need = 3;
    else if ((lead & 0xF8) == 0xF0) need = 4;
    return back + 1 >= need ? n : n - back - 1;
}

std::vector<llama_token> tokenize(const llama_vocab * vocab, const std::string & text, bool add_special) {
    int n = -llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()), nullptr, 0, add_special, true);
    if (n <= 0) return {};
    std::vector<llama_token> tokens(n);
    if (llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()), tokens.data(), n, add_special, true) < 0) return {};
    // A chat template that writes "<bos>" itself plus the BOS added here would double it.
    const llama_token bos = llama_vocab_bos(vocab);
    if (tokens.size() >= 2 && tokens[0] == bos && tokens[1] == bos) tokens.erase(tokens.begin());
    return tokens;
}

int32_t used(const Session * s) {
    return llama_memory_seq_pos_max(llama_get_memory(s->ctx), 0) + 1;
}

// Feeds tokens into the context in batches; logits only for the last one.
int decode(Session * s, const llama_token * tokens, int32_t n_tokens) {
    for (int32_t start = 0; start < n_tokens; start += s->n_batch) {
        const int32_t count = std::min(s->n_batch, n_tokens - start);
        const llama_pos pos_0 = used(s);
        llama_batch_ext_clear(s->batch);
        for (int32_t i = 0; i < count; ++i) {
            const int32_t idx = llama_batch_ext_add_token(s->batch, 0, tokens[start + i]);
            const llama_pos pos = pos_0 + i;
            llama_batch_ext_set_pos(s->batch, idx, &pos);
        }
        llama_batch_ext_set_output_logits(s->batch, count - 1, start + count == n_tokens);
        const int ret = llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, s->batch);
        if (ret != 0) return ret;
    }
    return 0;
}

int64_t now_us() {
    return std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

// llama.cpp's last error message, so a failed load can say why instead of just failing.
std::mutex g_error_mutex;
std::string g_last_error;

}  // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_init(JNIEnv * env, jobject, jstring native_lib_dir) {
    llama_log_set([](enum ggml_log_level level, const char * text, void *) {
        if (level >= GGML_LOG_LEVEL_ERROR) {
            LOGE("%s", text);
            std::string line(text);
            while (!line.empty() && (line.back() == '\n' || line.back() == ' ')) line.pop_back();
            if (!line.empty()) {
                std::lock_guard<std::mutex> lock(g_error_mutex);
                g_last_error = line;
            }
        }
    }, nullptr);
    const char * dir = env->GetStringUTFChars(native_lib_dir, nullptr);
    ggml_backend_load_all_from_path(dir);
    env->ReleaseStringUTFChars(native_lib_dir, dir);
    llama_backend_init();
}

JNIEXPORT jstring JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_lastError(JNIEnv * env, jobject) {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    return g_last_error.empty() ? nullptr : env->NewStringUTF(g_last_error.c_str());
}

JNIEXPORT jlong JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_load(JNIEnv * env, jobject, jbyteArray path, jint n_ctx, jint n_threads) {
    const std::string model_path = bytes_to_string(env, path);
    {
        std::lock_guard<std::mutex> lock(g_error_mutex);
        g_last_error.clear();
    }
    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    llama_model * model = llama_model_load_from_file(model_path.c_str(), model_params);
    if (model == nullptr) return 0;

    const int train = llama_model_n_ctx_train(model);
    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = static_cast<uint32_t>(train > 0 ? std::min<int>(n_ctx, train) : n_ctx);
    ctx_params.n_batch = 512;
    ctx_params.n_ubatch = 512;
    ctx_params.n_threads = n_threads;
    ctx_params.n_threads_batch = n_threads;
    llama_context * ctx = llama_init_from_model(model, ctx_params);
    if (ctx == nullptr) {
        llama_model_free(model);
        return 0;
    }
    auto * s = new Session();
    s->model = model;
    s->ctx = ctx;
    s->vocab = llama_model_get_vocab(model);
    s->batch = llama_batch_ext_init(ctx);
    s->n_batch = static_cast<int>(ctx_params.n_batch);
    return reinterpret_cast<jlong>(s);
}

JNIEXPORT void JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_free(JNIEnv *, jobject, jlong handle) {
    auto * s = reinterpret_cast<Session *>(handle);
    if (s == nullptr) return;
    if (s->batch) llama_batch_ext_free(s->batch);
    if (s->ctx) llama_free(s->ctx);
    if (s->model) llama_model_free(s->model);
    delete s;
}

JNIEXPORT jint JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_contextSize(JNIEnv *, jobject, jlong handle) {
    return static_cast<jint>(llama_n_ctx(reinterpret_cast<Session *>(handle)->ctx));
}

JNIEXPORT jint JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_used(JNIEnv *, jobject, jlong handle) {
    return used(reinterpret_cast<Session *>(handle));
}

JNIEXPORT void JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_clear(JNIEnv *, jobject, jlong handle) {
    llama_memory_clear(llama_get_memory(reinterpret_cast<Session *>(handle)->ctx), true);
}

JNIEXPORT jint JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_countTokens(JNIEnv * env, jobject, jlong handle, jbyteArray text) {
    auto * s = reinterpret_cast<Session *>(handle);
    return static_cast<jint>(tokenize(s->vocab, bytes_to_string(env, text), false).size());
}

// The model's chat template applied to the messages, or null when it has none llama.cpp knows.
JNIEXPORT jbyteArray JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_applyTemplate(JNIEnv * env, jobject, jlong handle, jobjectArray roles, jobjectArray contents, jboolean add_assistant) {
    auto * s = reinterpret_cast<Session *>(handle);
    const char * tmpl = llama_model_chat_template(s->model, nullptr);
    if (tmpl == nullptr) return nullptr;
    const jsize n = env->GetArrayLength(roles);
    std::vector<std::string> role_text(n), content_text(n);
    std::vector<llama_chat_message> messages(n);
    for (jsize i = 0; i < n; ++i) {
        auto role = reinterpret_cast<jstring>(env->GetObjectArrayElement(roles, i));
        const char * r = env->GetStringUTFChars(role, nullptr);
        role_text[i] = r;
        env->ReleaseStringUTFChars(role, r);
        env->DeleteLocalRef(role);
        auto content = reinterpret_cast<jbyteArray>(env->GetObjectArrayElement(contents, i));
        content_text[i] = bytes_to_string(env, content);
        env->DeleteLocalRef(content);
        messages[i] = {role_text[i].c_str(), content_text[i].c_str()};
    }
    std::vector<char> out(4096);
    int len = llama_chat_apply_template(tmpl, messages.data(), messages.size(), add_assistant, out.data(), static_cast<int32_t>(out.size()));
    if (len > static_cast<int>(out.size())) {
        out.resize(len);
        len = llama_chat_apply_template(tmpl, messages.data(), messages.size(), add_assistant, out.data(), static_cast<int32_t>(out.size()));
    }
    if (len < 0) return nullptr;
    return string_to_bytes(env, std::string(out.data(), len));
}

// Continues the conversation in the context with prompt, then writes the reply token by token,
// calling callback.onPiece(byte[]) with whole UTF-8 characters; it returns false to stop.
// Returns {prompt tokens, generated tokens, prefill µs, decode µs, status}; status 0 ends normally,
// 1 when the context is full, 2 when stopped, negative on a llama.cpp error.
JNIEXPORT jlongArray JNICALL
Java_com_rgfs_chatui_llm_llama_LlamaNative_generate(
        JNIEnv * env, jobject, jlong handle, jbyteArray prompt_bytes,
        jfloat temperature, jint top_k, jfloat top_p, jfloat min_p, jfloat presence_penalty, jint max_tokens, jobject callback) {
    auto * s = reinterpret_cast<Session *>(handle);
    jclass callback_class = env->GetObjectClass(callback);
    jmethodID on_piece = env->GetMethodID(callback_class, "onPiece", "([B)Z");

    const std::string prompt = bytes_to_string(env, prompt_bytes);
    const bool first = used(s) == 0;
    std::vector<llama_token> tokens = tokenize(s->vocab, prompt, first);
    const int n_ctx = static_cast<int>(llama_n_ctx(s->ctx));

    int64_t result[5] = {static_cast<int64_t>(tokens.size()), 0, 0, 0, 0};
    auto finish = [&]() {
        jlongArray out = env->NewLongArray(5);
        env->SetLongArrayRegion(out, 0, 5, reinterpret_cast<const jlong *>(result));
        return out;
    };
    if (tokens.empty() || used(s) + static_cast<int>(tokens.size()) >= n_ctx) {
        result[4] = 1;
        return finish();
    }

    llama_sampler * chain = llama_sampler_chain_init(llama_sampler_chain_default_params());
    // Penalties after top-k: scanning the whole vocabulary for repeats is slow.
    if (top_k > 0) llama_sampler_chain_add(chain, llama_sampler_init_top_k(top_k));
    if (presence_penalty > 0) {
        llama_sampler_chain_add(chain, llama_sampler_init_penalties(llama_vocab_n_tokens(s->vocab), 64, 1.0f, 0.0f, presence_penalty));
    }
    if (temperature <= 0) {
        llama_sampler_chain_add(chain, llama_sampler_init_greedy());
    } else {
        if (top_p > 0 && top_p < 1) llama_sampler_chain_add(chain, llama_sampler_init_top_p(top_p, 1));
        if (min_p > 0) llama_sampler_chain_add(chain, llama_sampler_init_min_p(min_p, 1));
        llama_sampler_chain_add(chain, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(chain, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    }

    const int64_t t0 = now_us();
    int ret = decode(s, tokens.data(), static_cast<int32_t>(tokens.size()));
    const int64_t t1 = now_us();
    result[2] = t1 - t0;
    if (ret != 0) {
        result[4] = ret == 1 ? 1 : (ret < 0 ? ret : -100 - ret);
        llama_sampler_free(chain);
        return finish();
    }

    std::string pending;
    int generated = 0;
    while (true) {
        if (max_tokens > 0 && generated >= max_tokens) break;
        const llama_token token = llama_sampler_sample(chain, s->ctx, -1);
        if (llama_vocab_is_eog(s->vocab, token)) break;
        char buf[256];
        const int n = llama_token_to_piece(s->vocab, token, buf, sizeof(buf), 0, false);
        if (n > 0) pending.append(buf, n);
        generated++;
        const size_t ready = complete_utf8(pending);
        if (ready > 0) {
            jbyteArray piece = string_to_bytes(env, pending.substr(0, ready));
            const jboolean go_on = env->CallBooleanMethod(callback, on_piece, piece);
            env->DeleteLocalRef(piece);
            pending.erase(0, ready);
            if (!go_on || env->ExceptionCheck()) {
                result[4] = 2;
                break;
            }
        }
        if (used(s) + 1 >= n_ctx) {
            result[4] = 1;
            break;
        }
        ret = decode(s, &token, 1);
        if (ret != 0) {
            result[4] = ret < 0 ? ret : -100 - ret;
            break;
        }
    }
    result[1] = generated;
    result[3] = now_us() - t1;
    llama_sampler_free(chain);
    return finish();
}

}  // extern "C"
