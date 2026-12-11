package com.ssjq.english.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * 基于 llama.cpp 的 Qwen3 本地推理引擎。
 *
 * 权重加载后常驻内存，生成在独立线程执行，逐段文本通过 [Flow] 回传；
 * 收集方取消协程即请求停止生成，[close] 释放全部原生资源。
 */
class NativeLlamaEngine(
    @Suppress("UNUSED_PARAMETER") context: Context,
    config: NativeSamplingConfig = NativeSamplingConfig(),
    private val thinkingEnabled: () -> Boolean = { LocalAiPreferences.isThinkingEnabled() },
) : LocalAiEngine {

    private val sampling = config.normalized()

    /** 原生句柄，0 表示尚未加载或已释放 */
    private val handle = AtomicLong(HANDLE_RELEASED)

    /** 串行化停止与释放，避免释放后再访问已回收的句柄 */
    private val lifecycleLock = Any()

    override val displayName: String = "Qwen3-1.7B（设备本地）"

    override suspend fun load(modelPath: String) {
        withContext(Dispatchers.IO) {
            NativeLlamaBridge.requireReady()
            synchronized(lifecycleLock) {
                if (handle.get() == HANDLE_RELEASED) {
                    val loaded = NativeLlamaBridge.nativeLoad(
                        modelPath,
                        sampling.contextSize,
                        sampling.threadCount,
                    )
                    if (loaded == HANDLE_RELEASED) {
                        throw IllegalStateException("本地模型加载失败，请重新下载模型文件")
                    }
                    handle.set(loaded)
                }
            }
        }
    }

    override fun generate(messages: List<ChatMessage>): Flow<String> = callbackFlow {
        NativeLlamaBridge.requireReady()
        val current = handle.get()
        if (current == HANDLE_RELEASED) {
            throw IllegalStateException("本地模型尚未加载")
        }
        // 思考开关每轮实时读取，用户改完设置不必重新加载模型
        val disableThinking = !runCatching { thinkingEnabled() }.getOrDefault(false)
        val prompt = QwenChatMlPrompt.build(messages, disableThinking)
        // 开启思考时模型先用一大段推理再回答，沿用 256 的上限会把正文整段截掉
        val maxTokens = if (disableThinking) {
            sampling.maxTokens
        } else {
            sampling.maxTokens.coerceAtLeast(THINKING_MIN_MAX_TOKENS)
        }
        val sink = object : NativeTokenSink {
            override fun onBytes(bytes: ByteArray) {
                if (bytes.isEmpty()) return
                trySend(String(bytes, Charsets.UTF_8))
            }
        }
        thread(isDaemon = true, name = GENERATE_THREAD_NAME) {
            val failure = NativeLlamaBridge.nativeGenerate(
                current,
                prompt,
                maxTokens,
                sampling.temperature,
                sampling.topP,
                sampling.topK,
                sampling.repeatPenalty,
                sampling.repeatLastN,
                sink,
            )
            if (failure == null) {
                close()
            } else {
                close(IllegalStateException(failure))
            }
        }
        awaitClose { requestStop(current) }
    }

    override fun close() {
        synchronized(lifecycleLock) {
            val current = handle.getAndSet(HANDLE_RELEASED)
            if (current != HANDLE_RELEASED) {
                NativeLlamaBridge.nativeFree(current)
            }
        }
    }

    /** 仅当句柄仍然有效时才请求停止，避免访问已释放的原生资源 */
    private fun requestStop(target: Long) {
        synchronized(lifecycleLock) {
            if (handle.get() == target && target != HANDLE_RELEASED) {
                NativeLlamaBridge.nativeStop(target)
            }
        }
    }

    private companion object {
        /** 句柄为 0 代表没有可用的原生资源 */
        const val HANDLE_RELEASED = 0L

        /** 开启思考时至少给到 512 个 token，保证推理之后仍有空间输出正文 */
        const val THINKING_MIN_MAX_TOKENS = 512

        const val GENERATE_THREAD_NAME = "qwen-generate"
    }
}
