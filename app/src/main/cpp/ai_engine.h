#ifndef SSJQ_QWEN_ENGINE_H
#define SSJQ_QWEN_ENGINE_H

#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>

#include "llama.h"

// 采样参数。取值范围由 Kotlin 侧收敛，原生侧只做兜底修正。
struct QwenSampling {
    int32_t max_tokens = 256;
    float temperature = 0.7F;
    float top_p = 0.9F;
    int32_t top_k = 40;
    float repeat_penalty = 1.1F;
    int32_t repeat_last_n = 64;
};

// 增量文本接收器。on_text 返回 false 表示要求立刻停止生成。
class QwenTokenSink {
public:
    virtual ~QwenTokenSink() = default;
    virtual bool on_text(const std::string & text) = 0;
};

// 一次模型加载产生的全部资源。句柄由 Kotlin 侧以 long 持有。
struct QwenEngineHandle {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    const llama_vocab * vocab = nullptr;
    std::atomic_bool stop_requested{false};
    std::mutex generate_lock;
    int32_t context_size = 0;
    int32_t batch_size = 0;
    int32_t thread_count = 0;
};

// 加载模型并创建推理上下文。失败时返回 nullptr 并写入 error。
QwenEngineHandle * qwen_engine_load(const std::string & model_path,
                                    int32_t context_size,
                                    int32_t thread_count,
                                    std::string & error);

// 释放模型与上下文。函数内部会先请求停止，再等待进行中的生成退出。
void qwen_engine_free(QwenEngineHandle * handle);

// 请求停止当前生成。可从任意线程调用。
void qwen_engine_request_stop(QwenEngineHandle * handle);

// 按 ChatML 提示词生成文本，逐段回调 sink。stop 属于正常结束，返回 true 且 error 为空。
bool qwen_engine_generate(QwenEngineHandle * handle,
                          const std::string & prompt,
                          const QwenSampling & sampling,
                          QwenTokenSink & sink,
                          std::string & error);

// 返回实际生效的上下文窗口大小。
int32_t qwen_engine_context_size(const QwenEngineHandle * handle);

// 返回 llama.cpp 的版本号，用于日志与问题定位。
std::string qwen_engine_version();

#endif
