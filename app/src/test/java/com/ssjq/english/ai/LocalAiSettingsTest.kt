package com.ssjq.english.ai

import org.junit.Assert.assertEquals
import org.junit.Test

/** 对话设置的取值收敛：越界值不会写进模型上下文 */
class LocalAiSettingsTest {

    @Test
    fun 默认条数在可选范围内() {
        val settings = LocalAiSettings()
        assertEquals(LocalAiSettings.DEFAULT_CONTEXT_LIMIT, settings.contextMessageLimit)
        assertEquals(
            settings.contextMessageLimit,
            LocalAiSettings.normalizeContextLimit(settings.contextMessageLimit),
        )
        assertEquals("你是一名英语学习助手，回答简洁准确。", settings.systemPrompt)
    }

    @Test
    fun 条数下限会被抬高() {
        assertEquals(LocalAiSettings.MIN_CONTEXT_LIMIT, LocalAiSettings.normalizeContextLimit(0))
        assertEquals(LocalAiSettings.MIN_CONTEXT_LIMIT, LocalAiSettings.normalizeContextLimit(-8))
    }

    @Test
    fun 条数上限会被压低() {
        assertEquals(LocalAiSettings.MAX_CONTEXT_LIMIT, LocalAiSettings.normalizeContextLimit(999))
        assertEquals(
            LocalAiSettings.MAX_CONTEXT_LIMIT,
            LocalAiSettings.normalizeContextLimit(LocalAiSettings.MAX_CONTEXT_LIMIT + 1),
        )
    }

    @Test
    fun 范围内的条数原样保留() {
        assertEquals(2, LocalAiSettings.normalizeContextLimit(2))
        assertEquals(20, LocalAiSettings.normalizeContextLimit(20))
    }

    @Test
    fun 超长提示会被截断() {
        val long = "a".repeat(LocalAiSettings.MAX_PROMPT_LENGTH + 50)
        val normalized = LocalAiSettings.normalizeSystemPrompt(long)
        assertEquals(LocalAiSettings.MAX_PROMPT_LENGTH, normalized.length)
    }

    @Test
    fun 正常提示不做改动() {
        assertEquals("请用中文解释", LocalAiSettings.normalizeSystemPrompt("请用中文解释"))
        assertEquals("", LocalAiSettings.normalizeSystemPrompt(""))
    }

    @Test
    fun 启动提示默认开启且开场提示为空() {
        val settings = LocalAiSettings()
        assertEquals(true, settings.startupTipEnabled)
        assertEquals("", settings.startupPrompt)
    }

    @Test
    fun 超长启动提示会被截断() {
        val long = "b".repeat(LocalAiSettings.MAX_PROMPT_LENGTH + 20)
        assertEquals(
            LocalAiSettings.MAX_PROMPT_LENGTH,
            LocalAiSettings.normalizeStartupPrompt(long).length,
        )
    }
}
