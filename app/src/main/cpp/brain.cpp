// The way from SKUI to llama.cpp. It runs in a process that Android keeps apart: no permissions, no files, no internet. The model comes in as a file that is open already,
// words go in, words come out, and there is nothing else here.

#include <jni.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <exception>
#include <stdexcept>
#include <string>
#include <vector>

#include "llama.h"

namespace {

struct Brain {
    llama_model *model = nullptr;
    llama_context *context = nullptr;
    const llama_vocab *vocab = nullptr;
    llama_sampler *choice = nullptr;
    // Who it is told to be, and how it is after having read that, so that this is read only once.
    std::string manner;
    std::vector<uint8_t> after;
    // What it still has to read, and how far it has come.
    std::vector<llama_token> ahead;
    size_t read = 0;
    int left = 0;
    std::atomic<bool> stop{false};

    ~Brain() {
        if (choice) llama_sampler_free(choice);
        if (context) llama_free(context);
        if (model) llama_model_free(model);
    }
};

// A few words at a time, so that it can be stopped in between.
constexpr int CHUNK = 64;

void quiet(ggml_log_level, const char *, void *) {}

bool stopped(void *brain) { return static_cast<Brain *>(brain)->stop.load(); }

// Only what SKUI itself writes may have the signs in it that part one speaker from the other. In what the owner or somebody else has written they are letters like any other.
bool put(const Brain &b, std::vector<llama_token> &into, const std::string &text, bool signs) {
    if (text.empty()) return true;
    std::vector<llama_token> made(text.size() + 8);
    const int n = llama_tokenize(b.vocab, text.data(), (int32_t) text.size(), made.data(), (int32_t) made.size(), false, signs);
    if (n < 0) return false;
    into.insert(into.end(), made.begin(), made.begin() + n);
    return true;
}

bool take(Brain &b, llama_token *from, int count) {
    return llama_decode(b.context, llama_batch_get_one(from, count)) == 0;
}

std::string bytes(JNIEnv *env, jbyteArray from) {
    std::string out;
    if (!from) return out;
    const jsize n = env->GetArrayLength(from);
    out.resize((size_t) n);
    if (n > 0) env->GetByteArrayRegion(from, 0, n, reinterpret_cast<jbyte *>(&out[0]));
    return out;
}

llama_model *open(int fd, bool mapped) {
    const int mine = dup(fd);
    if (mine < 0) return nullptr;
    FILE *file = fdopen(mine, "rb");
    if (!file) {
        close(mine);
        return nullptr;
    }
    llama_model *model = nullptr;
    if (fseek(file, 0, SEEK_SET) == 0) {
        llama_model_params how = llama_model_default_params();
        how.n_gpu_layers = 0;
        how.load_mode = mapped ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;
        // Made over for this processor it would be faster, but all of it would then have to stay in memory, where the owner's apps want to be.
        how.use_extra_bufts = false;
        how.load_mtp = false;
        try {
            model = llama_model_load_from_file_ptr(file, how);
        } catch (const std::exception &) {
            model = nullptr;
        }
    }
    fclose(file);
    return model;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_example_glasslauncher_BrainNative_open(JNIEnv *, jobject, jint fd, jint threads, jint room) {
    llama_log_set(quiet, nullptr);
    llama_backend_init();
    auto *b = new Brain();
    try {
        // Read from the file as it is needed. Where Android does not allow that here, all of it goes into memory.
        b->model = open(fd, true);
        if (!b->model) b->model = open(fd, false);
        if (!b->model) throw std::runtime_error("no model");
        b->vocab = llama_model_get_vocab(b->model);
        llama_context_params how = llama_context_default_params();
        how.n_ctx = (uint32_t) room;
        how.n_batch = CHUNK;
        how.n_ubatch = CHUNK;
        how.n_seq_max = 1;
        how.n_threads = threads;
        how.n_threads_batch = threads;
        how.no_perf = true;
        how.abort_callback = stopped;
        how.abort_callback_data = b;
        b->context = llama_init_from_model(b->model, how);
        if (!b->context) throw std::runtime_error("no room");
        return reinterpret_cast<jlong>(b);
    } catch (const std::exception &) {
        delete b;
        return 0;
    }
}

// Takes in a conversation: [who] is 0 for the owner and 1 for Jarvis, and [said] what each of them said. Returns how many pieces there are to read, or -1 if that is too much.
JNIEXPORT jint JNICALL Java_com_example_glasslauncher_BrainNative_ask(
        JNIEnv *env, jobject, jlong at, jbyteArray manner, jintArray who, jobjectArray said, jint most, jfloat heat, jint seed) {
    auto *b = reinterpret_cast<Brain *>(at);
    if (!b) return -1;
    b->stop = false;
    try {
        const std::string be = bytes(env, manner);
        std::vector<llama_token> ahead;
        const jsize turns = env->GetArrayLength(said);
        std::vector<jint> by((size_t) turns);
        env->GetIntArrayRegion(who, 0, turns, by.data());
        for (jsize i = 0; i < turns; i++) {
            auto one = static_cast<jbyteArray>(env->GetObjectArrayElement(said, i));
            const std::string words = bytes(env, one);
            env->DeleteLocalRef(one);
            if (!put(*b, ahead, by[(size_t) i] == 0 ? "<|im_start|>user\n" : "<|im_start|>assistant\n", true)) return -1;
            if (!put(*b, ahead, words, false)) return -1;
            if (!put(*b, ahead, "<|im_end|>\n", true)) return -1;
        }
        // It answers at once instead of thinking aloud first.
        if (!put(*b, ahead, "<|im_start|>assistant\n<think>\n\n</think>\n\n", true)) return -1;

        std::vector<llama_token> first;
        if (!put(*b, first, "<|im_start|>system\n", true) || !put(*b, first, be, false) || !put(*b, first, "<|im_end|>\n", true)) return -1;
        if (first.size() + ahead.size() + (size_t) most + 8 > llama_n_ctx(b->context)) return -1;

        llama_memory_clear(llama_get_memory(b->context), true);
        const bool known = be == b->manner && !b->after.empty() && llama_state_seq_set_data(b->context, b->after.data(), b->after.size(), 0) > 0;
        if (!known) {
            llama_memory_clear(llama_get_memory(b->context), true);
            b->after.clear();
            for (size_t i = 0; i < first.size(); i += CHUNK) {
                if (!take(*b, first.data() + i, (int) std::min((size_t) CHUNK, first.size() - i))) return -1;
            }
            b->manner = be;
            b->after.resize(llama_state_seq_get_size(b->context, 0));
            if (llama_state_seq_get_data(b->context, b->after.data(), b->after.size(), 0) == 0) b->after.clear();
        }
        b->ahead = std::move(ahead);
        b->read = 0;
        b->left = most;

        if (b->choice) llama_sampler_free(b->choice);
        b->choice = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (heat > 0.01f) {
            llama_sampler_chain_add(b->choice, llama_sampler_init_penalties(llama_vocab_n_tokens(b->vocab), 96, 1.0f, 0.0f, 0.9f));
            llama_sampler_chain_add(b->choice, llama_sampler_init_top_k(20));
            llama_sampler_chain_add(b->choice, llama_sampler_init_top_p(0.8f, 1));
            llama_sampler_chain_add(b->choice, llama_sampler_init_temp(heat));
            llama_sampler_chain_add(b->choice, llama_sampler_init_dist((uint32_t) seed));
        } else {
            llama_sampler_chain_add(b->choice, llama_sampler_init_greedy());
        }
        return (jint) b->ahead.size();
    } catch (const std::exception &) {
        return -1;
    }
}

// Goes one step on. The answer is empty while it still reads, then the next piece of what it says, and null once it has said everything or was stopped.
JNIEXPORT jbyteArray JNICALL Java_com_example_glasslauncher_BrainNative_step(JNIEnv *env, jobject, jlong at) {
    auto *b = reinterpret_cast<Brain *>(at);
    if (!b || !b->choice || b->stop) return nullptr;
    try {
        if (b->read < b->ahead.size()) {
            const int count = (int) std::min((size_t) CHUNK, b->ahead.size() - b->read);
            if (!take(*b, b->ahead.data() + b->read, count)) return nullptr;
            b->read += (size_t) count;
            return env->NewByteArray(0);
        }
        if (b->left-- <= 0) return nullptr;
        llama_token next = llama_sampler_sample(b->choice, b->context, -1);
        if (llama_vocab_is_eog(b->vocab, next)) return nullptr;
        char piece[256];
        const int n = llama_token_to_piece(b->vocab, next, piece, sizeof(piece), 0, false);
        if (!take(*b, &next, 1)) return nullptr;
        jbyteArray out = env->NewByteArray(n > 0 ? n : 0);
        if (out && n > 0) env->SetByteArrayRegion(out, 0, n, reinterpret_cast<const jbyte *>(piece));
        return out;
    } catch (const std::exception &) {
        return nullptr;
    }
}

// From another thread: whatever it is doing ends within a few hundredths of a second.
JNIEXPORT void JNICALL Java_com_example_glasslauncher_BrainNative_stop(JNIEnv *, jobject, jlong at) {
    if (auto *b = reinterpret_cast<Brain *>(at)) b->stop = true;
}

JNIEXPORT void JNICALL Java_com_example_glasslauncher_BrainNative_close(JNIEnv *, jobject, jlong at) {
    delete reinterpret_cast<Brain *>(at);
}

}  // extern "C"
