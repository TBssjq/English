package com.ssjq.english.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeSamplingConfigTest {

    @Test
    fun `默认参数落在安全范围内`() {
        val config = NativeSamplingConfig().normalized()

        assertEquals(NativeSamplingConfig.DEFAULT_MAX_TOKENS, config.maxTokens)
        assertEquals(NativeSamplingConfig.DEFAULT_TEMPERATURE, config.temperature, 0.0001F)
        assertEquals(NativeSamplingConfig.DEFAULT_TOP_P, config.topP, 0.0001F)
        assertEquals(NativeSamplingConfig.DEFAULT_TOP_K, config.topK)
        assertEquals(NativeSamplingConfig.DEFAULT_CONTEXT_SIZE, config.contextSize)
        assertTrue(config.threadCount in NativeSamplingConfig.MIN_THREAD_COUNT..NativeSamplingConfig.MAX_THREAD_COUNT)
    }

    @Test
    fun `超出上限的数值被收敛`() {
        val config = NativeSamplingConfig(
            maxTokens = 9999,
            temperature = 9.0F,
            topP = 5.0F,
            topK = 9999,
            repeatPenalty = 9.0F,
            repeatLastN = 9999,
            contextSize = 99999,
            threadCount = 64,
        ).normalized()

        assertEquals(NativeSamplingConfig.MAX_MAX_TOKENS, config.maxTokens)
        assertEquals(NativeSamplingConfig.MAX_TEMPERATURE, config.temperature, 0.0001F)
        assertEquals(NativeSamplingConfig.MAX_TOP_P, config.topP, 0.0001F)
        assertEquals(NativeSamplingConfig.MAX_TOP_K, config.topK)
        assertEquals(NativeSamplingConfig.MAX_REPEAT_PENALTY, config.repeatPenalty, 0.0001F)
        assertEquals(NativeSamplingConfig.MAX_REPEAT_LAST_N, config.repeatLastN)
        assertEquals(NativeSamplingConfig.MAX_CONTEXT_SIZE, config.contextSize)
        assertEquals(NativeSamplingConfig.MAX_THREAD_COUNT, config.threadCount)
    }

    @Test
    fun `低于下限的数值被抬高`() {
        val config = NativeSamplingConfig(
            maxTokens = 1,
            temperature = -1.0F,
            topP = 0.0F,
            topK = 0,
            repeatPenalty = 0.1F,
            repeatLastN = -5,
            contextSize = 32,
            threadCount = 0,
        ).normalized()

        assertEquals(NativeSamplingConfig.MIN_MAX_TOKENS, config.maxTokens)
        assertEquals(NativeSamplingConfig.MIN_TEMPERATURE, config.temperature, 0.0001F)
        assertEquals(NativeSamplingConfig.MIN_TOP_P, config.topP, 0.0001F)
        assertEquals(NativeSamplingConfig.MIN_TOP_K, config.topK)
        assertEquals(NativeSamplingConfig.MIN_REPEAT_PENALTY, config.repeatPenalty, 0.0001F)
        assertEquals(NativeSamplingConfig.MIN_REPEAT_LAST_N, config.repeatLastN)
        assertEquals(NativeSamplingConfig.MIN_CONTEXT_SIZE, config.contextSize)
        assertEquals(NativeSamplingConfig.MIN_THREAD_COUNT, config.threadCount)
    }

    @Test
    fun `思考开关不参与数值收敛`() {
        val config = NativeSamplingConfig(disableThinking = false).normalized()

        assertEquals(false, config.disableThinking)
    }
}
