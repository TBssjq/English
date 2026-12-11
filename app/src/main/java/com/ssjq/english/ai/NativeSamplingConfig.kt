package com.ssjq.english.ai

/**
 * 原生推理层使用的采样与运行参数。
 *
 * 界面按需覆盖其中几项，其余取默认值；[normalized] 负责把数值收敛到安全区间，
 * 避免把越界数值送进原生层造成推理异常。
 */
data class NativeSamplingConfig(
    val maxTokens: Int = DEFAULT_MAX_TOKENS,
    val temperature: Float = DEFAULT_TEMPERATURE,
    val topP: Float = DEFAULT_TOP_P,
    val topK: Int = DEFAULT_TOP_K,
    val repeatPenalty: Float = DEFAULT_REPEAT_PENALTY,
    val repeatLastN: Int = DEFAULT_REPEAT_LAST_N,
    val contextSize: Int = DEFAULT_CONTEXT_SIZE,
    val threadCount: Int = DEFAULT_THREAD_COUNT,
    val disableThinking: Boolean = true,
) {

    /** 返回数值收敛后的配置，开关类字段原样保留 */
    fun normalized(): NativeSamplingConfig = copy(
        maxTokens = maxTokens.coerceIn(MIN_MAX_TOKENS, MAX_MAX_TOKENS),
        temperature = temperature.coerceIn(MIN_TEMPERATURE, MAX_TEMPERATURE),
        topP = topP.coerceIn(MIN_TOP_P, MAX_TOP_P),
        topK = topK.coerceIn(MIN_TOP_K, MAX_TOP_K),
        repeatPenalty = repeatPenalty.coerceIn(MIN_REPEAT_PENALTY, MAX_REPEAT_PENALTY),
        repeatLastN = repeatLastN.coerceIn(MIN_REPEAT_LAST_N, MAX_REPEAT_LAST_N),
        contextSize = contextSize.coerceIn(MIN_CONTEXT_SIZE, MAX_CONTEXT_SIZE),
        threadCount = threadCount.coerceIn(MIN_THREAD_COUNT, MAX_THREAD_COUNT),
    )

    companion object {
        const val MIN_MAX_TOKENS = 16
        const val MAX_MAX_TOKENS = 1024
        const val DEFAULT_MAX_TOKENS = 256

        const val MIN_TEMPERATURE = 0.0F
        const val MAX_TEMPERATURE = 2.0F
        const val DEFAULT_TEMPERATURE = 0.7F

        const val MIN_TOP_P = 0.1F
        const val MAX_TOP_P = 1.0F
        const val DEFAULT_TOP_P = 0.9F

        const val MIN_TOP_K = 1
        const val MAX_TOP_K = 200
        const val DEFAULT_TOP_K = 40

        const val MIN_REPEAT_PENALTY = 1.0F
        const val MAX_REPEAT_PENALTY = 2.0F
        const val DEFAULT_REPEAT_PENALTY = 1.1F

        const val MIN_REPEAT_LAST_N = 0
        const val MAX_REPEAT_LAST_N = 512
        const val DEFAULT_REPEAT_LAST_N = 64

        const val MIN_CONTEXT_SIZE = 512
        const val MAX_CONTEXT_SIZE = 8192
        const val DEFAULT_CONTEXT_SIZE = 2048

        const val MIN_THREAD_COUNT = 1
        const val MAX_THREAD_COUNT = 8

        /** 默认线程数取可用处理器的一半，上限 4，兼顾速度与功耗 */
        val DEFAULT_THREAD_COUNT: Int
            get() = (Runtime.getRuntime().availableProcessors() / 2)
                .coerceIn(MIN_THREAD_COUNT, 4)
    }
}
