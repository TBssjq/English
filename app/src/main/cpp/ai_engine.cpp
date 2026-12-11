#include "ai_engine.h"

#include <algorithm>
#include <string>
#include <vector>

namespace {

// 判断 text 末尾是否停在 UTF-8 多字节字符中间，返回可安全输出的字节长度。
std::size_t complete_prefix_length(const std::string & text) {
    const std::size_t size = text.size();
    std::size_t index = size;
    std::size_t inspected = 0;
    while (index > 0 && inspected < 4) {
        --index;
        ++inspected;
        const unsigned char byte = static_cast<unsigned char>(text[index]);
        if ((byte & 0xC0U) == 0x80U) {
            continue;
        }
        std::size_t needed = 1;
        if ((byte & 0x80U) == 0x00U) {
            needed = 1;
        } else if ((byte & 0xE0U) == 0xC0U) {
            needed = 2;
        } else if ((byte & 0xF0U) == 0xE0U) {
            needed = 3;
        } else if ((byte & 0xF8U) == 0xF0U) {
            needed = 4;
        } else {
            return size;
        }
        if (inspected >= needed) {
            return size;
        }
        return index;
    }
    return size;
}

// 取出 pending 中 UTF-8 完整的部分，剩余半截字符留在 pending。
std::string take_complete_utf8(std::string & pending) {
    const std::size_t boundary = complete_prefix_length(pending);
    if (boundary >= pending.size()) {
        std::string ready;
        ready.swap(pending);
        return ready;
    }
    std::string ready = pending.substr(0, boundary);
    pending.erase(0, boundary);
    return ready;
}

void append_token_text(const llama_vocab * vocab, llama_token token, std::string & pending) {
    if (vocab == nullptr) {
        return;
    }
    char buffer[256];
    int32_t length = llama_token_to_piece(vocab, token, buffer, static_cast<int32_t>(sizeof(buffer)), 0, false);
    if (length >= 0) {
        pending.append(buffer, static_cast<std::size_t>(length));
        return;
    }
    std::vector<char> larger(static_cast<std::size_t>(-length) + 8U);
    length = llama_token_to_piece(vocab, token, larger.data(), static_cast<int32_t>(larger.size()), 0, false);
    if (length > 0) {
        pending.append(larger.data(), static_cast<std::size_t>(length));
    }
}

std::vector<llama_token> tokenize_prompt(const llama_vocab * vocab, const std::string & prompt) {
    if (vocab == nullptr || prompt.empty()) {
        return {};
    }
    std::vector<llama_token> tokens(prompt.size() + 256U);
    int32_t count = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                                   tokens.data(), static_cast<int32_t>(tokens.size()), false, true);
    if (count < 0) {
        tokens.resize(static_cast<std::size_t>(-count) + 8U);
        count = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                               tokens.data(), static_cast<int32_t>(tokens.size()), false, true);
    }
    if (count < 0) {
        return {};
    }
    tokens.resize(static_cast<std::size_t>(count));
    return tokens;
}

bool abort_requested(void * data) {
    auto * handle = static_cast<QwenEngineHandle *>(data);
    return handle != nullptr && handle->stop_requested.load();
}

// 把 tokens 分块送入上下文，start_position 为第一枚 token 的位置编号。
bool decode_tokens(QwenEngineHandle * handle, const llama_token * tokens, int32_t count,
                   int32_t start_position, std::string & error) {
    if (count <= 0) {
        return true;
    }
    auto * batch = llama_batch_ext_init(handle->context);
    if (batch == nullptr) {
        error = "无法创建推理批次";
        return false;
    }
    int32_t processed = 0;
    bool ok = true;
    while (processed < count) {
        if (handle->stop_requested.load()) {
            break;
        }
        llama_batch_ext_clear(batch);
        const int32_t chunk = std::min(handle->batch_size, count - processed);
        for (int32_t offset = 0; offset < chunk; ++offset) {
            const int32_t index = processed + offset;
            const int32_t slot = llama_batch_ext_add_token(batch, 0, tokens[index]);
            if (slot < 0) {
                error = "推理批次容量不足";
                ok = false;
                break;
            }
            llama_pos position = start_position + index;
            llama_batch_ext_set_pos(batch, slot, &position);
            llama_batch_ext_set_output_logits(batch, slot, index == count - 1);
        }
        if (!ok) {
            break;
        }
        const int32_t status = llama_process(handle->context, LLAMA_PROCESS_TYPE_DECODE, batch);
        if (status != 0) {
            error = "文本处理失败，返回码 " + std::to_string(status);
            ok = false;
            break;
        }
        processed += chunk;
    }
    llama_batch_ext_free(batch);
    return ok;
}

llama_sampler * build_sampler_chain(const QwenEngineHandle * handle, const QwenSampling & sampling) {
    llama_sampler_chain_params params = llama_sampler_chain_default_params();
    params.no_perf = true;
    auto * chain = llama_sampler_chain_init(params);
    if (chain == nullptr) {
        return nullptr;
    }
    if (sampling.repeat_penalty > 1.0F && sampling.repeat_last_n > 0) {
        llama_sampler_chain_add(chain, llama_sampler_init_penalties(llama_vocab_n_tokens(handle->vocab),
                                                                    sampling.repeat_last_n,
                                                                    sampling.repeat_penalty,
                                                                    0.0F,
                                                                    0.0F));
    }
    if (sampling.temperature <= 0.0F) {
        llama_sampler_chain_add(chain, llama_sampler_init_greedy());
        return chain;
    }
    llama_sampler_chain_add(chain, llama_sampler_init_top_k(sampling.top_k));
    llama_sampler_chain_add(chain, llama_sampler_init_top_p(sampling.top_p, 1));
    llama_sampler_chain_add(chain, llama_sampler_init_temp(sampling.temperature));
    llama_sampler_chain_add(chain, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    return chain;
}

}  // namespace

int32_t qwen_engine_context_size(const QwenEngineHandle * handle) {
    return handle == nullptr ? 0 : handle->context_size;
}

std::string qwen_engine_version() {
    const char * version = llama_version();
    return version == nullptr ? std::string() : std::string(version);
}

QwenEngineHandle * qwen_engine_load(const std::string & model_path, int32_t context_size,
                                    int32_t thread_count, std::string & error) {
    static std::once_flag backend_once;
    std::call_once(backend_once, []() { llama_backend_init(); });

    if (model_path.empty()) {
        error = "模型路径为空";
        return nullptr;
    }

    auto * handle = new QwenEngineHandle();
    handle->context_size = std::max<int32_t>(context_size, 512);
    handle->thread_count = std::max<int32_t>(thread_count, 1);
    handle->batch_size = std::min<int32_t>(handle->context_size, 512);

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    // 权重走内存映射，避免把 1.1 GiB 模型整体读进匿名内存
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP;

    handle->model = llama_model_load_from_file(model_path.c_str(), model_params);
    if (handle->model == nullptr) {
        error = "无法读取模型文件，请确认文件完整";
        delete handle;
        return nullptr;
    }
    handle->vocab = llama_model_get_vocab(handle->model);

    llama_context_params context_params = llama_context_default_params();
    context_params.n_ctx = handle->context_size;
    context_params.n_batch = handle->batch_size;
    context_params.n_ubatch = std::min<int32_t>(handle->batch_size, 256);
    context_params.n_threads = handle->thread_count;
    context_params.n_threads_batch = handle->thread_count;
    context_params.no_perf = true;
    context_params.abort_callback = abort_requested;
    context_params.abort_callback_data = handle;

    handle->context = llama_init_from_model(handle->model, context_params);
    if (handle->context == nullptr) {
        error = "无法创建推理上下文，内存可能不足";
        llama_model_free(handle->model);
        delete handle;
        return nullptr;
    }
    return handle;
}

void qwen_engine_free(QwenEngineHandle * handle) {
    if (handle == nullptr) {
        return;
    }
    handle->stop_requested.store(true);
    {
        std::unique_lock<std::mutex> guard(handle->generate_lock);
        if (handle->context != nullptr) {
            llama_free(handle->context);
            handle->context = nullptr;
        }
        if (handle->model != nullptr) {
            llama_model_free(handle->model);
            handle->model = nullptr;
        }
    }
    delete handle;
}

void qwen_engine_request_stop(QwenEngineHandle * handle) {
    if (handle == nullptr) {
        return;
    }
    handle->stop_requested.store(true);
}

bool qwen_engine_generate(QwenEngineHandle * handle, const std::string & prompt,
                          const QwenSampling & sampling, QwenTokenSink & sink,
                          std::string & error) {
    if (handle == nullptr || handle->context == nullptr || handle->model == nullptr) {
        error = "模型尚未加载";
        return false;
    }
    std::unique_lock<std::mutex> guard(handle->generate_lock);
    handle->stop_requested.store(false);
    llama_memory_clear(llama_get_memory(handle->context), true);

    const std::vector<llama_token> prompt_tokens = tokenize_prompt(handle->vocab, prompt);
    if (prompt_tokens.empty()) {
        error = "提示词分词结果为空";
        return false;
    }
    const int32_t prompt_length = static_cast<int32_t>(prompt_tokens.size());
    const int32_t max_tokens = std::max<int32_t>(sampling.max_tokens, 1);
    if (prompt_length + max_tokens > handle->context_size) {
        error = "上下文长度不足，请减少对话条数或缩短提示词";
        return false;
    }
    if (!decode_tokens(handle, prompt_tokens.data(), prompt_length, 0, error)) {
        return false;
    }

    llama_sampler * chain = build_sampler_chain(handle, sampling);
    if (chain == nullptr) {
        error = "无法创建采样器";
        return false;
    }

    std::string pending;
    int32_t position = prompt_length;
    bool ok = true;
    for (int32_t produced = 0; produced < max_tokens; ++produced) {
        if (handle->stop_requested.load()) {
            break;
        }
        const llama_token token = llama_sampler_sample(chain, handle->context, -1);
        if (llama_vocab_is_eog(handle->vocab, token)) {
            break;
        }
        append_token_text(handle->vocab, token, pending);
        std::string ready = take_complete_utf8(pending);
        if (!ready.empty() && !sink.on_text(ready)) {
            handle->stop_requested.store(true);
            break;
        }
        if (!decode_tokens(handle, &token, 1, position, error)) {
            ok = false;
            break;
        }
        ++position;
    }
    if (ok && !pending.empty()) {
        sink.on_text(pending);
    }
    llama_sampler_free(chain);
    return ok;
}
