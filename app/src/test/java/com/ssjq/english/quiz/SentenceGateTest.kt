package com.ssjq.english.quiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 例句链路的门禁测试。
 *
 * 这段逻辑决定「什么时候向本地模型要例句」：重复进入同一题不能重复推理，
 * 生成失败后不能自动重发把模型打满，用户手动重试又必须真的能再发一次；
 * 缓存与模型输出还要挡掉不含目标词、带中文、过短的脏数据。
 */
class SentenceGateTest {

    @Test
    fun requestKeyFollowsRoundIndexAndWord() {
        val key = SentenceGate.requestKey(seed = 7L, index = 3, wordId = "w1")
        assertEquals("7#3#w1", key)
        // 同一题重复调用得到同一个键，用于拦截重复请求
        assertEquals(key, SentenceGate.requestKey(seed = 7L, index = 3, wordId = "w1"))
        // 换题 / 换一轮 / 换单词都会换键，新题必须能重新发起
        assertNotEquals(key, SentenceGate.requestKey(seed = 7L, index = 4, wordId = "w1"))
        assertNotEquals(key, SentenceGate.requestKey(seed = 8L, index = 3, wordId = "w1"))
        assertNotEquals(key, SentenceGate.requestKey(seed = 7L, index = 3, wordId = "w2"))
    }

    @Test
    fun nonSentenceModeNeverRequests() {
        val decision = SentenceGate.decide(
            isSentenceMode = false,
            sentence = null,
            failed = false,
            lastRequestKey = null,
            requestKey = "1#0#w1",
        )
        assertEquals(SentenceGate.Decision.SKIP, decision)
    }

    @Test
    fun existingSentenceSkipsGeneration() {
        // 词库本来就有例句时不再走模型，命中即跳过
        val decision = SentenceGate.decide(
            isSentenceMode = true,
            sentence = "The apple fell from the tree.",
            failed = false,
            lastRequestKey = null,
            requestKey = "1#0#w1",
        )
        assertEquals(SentenceGate.Decision.SKIP, decision)
    }

    @Test
    fun blankSentenceStillRequests() {
        // 空白字符串等同于没有例句，需要补
        listOf(null, "", "   ").forEach { blank ->
            val decision = SentenceGate.decide(
                isSentenceMode = true,
                sentence = blank,
                failed = false,
                lastRequestKey = null,
                requestKey = "1#0#w1",
            )
            assertEquals(blank.toString(), SentenceGate.Decision.LOOK_UP_CACHE, decision)
        }
    }

    @Test
    fun sameQuestionIsNotRequestedTwice() {
        // 重组、旋转屏等都会让界面重新调用一次 ensureSentence，不能重复推理
        val decision = SentenceGate.decide(
            isSentenceMode = true,
            sentence = null,
            failed = false,
            lastRequestKey = "1#0#w1",
            requestKey = "1#0#w1",
        )
        assertEquals(SentenceGate.Decision.SKIP, decision)
    }

    @Test
    fun failedQuestionWaitsForManualRetry() {
        // 失败后停在界面等用户点重试：即使键不同也不自动重发
        val failed = SentenceGate.decide(
            isSentenceMode = true,
            sentence = null,
            failed = true,
            lastRequestKey = "1#0#w1",
            requestKey = "1#0#w1",
        )
        assertEquals(SentenceGate.Decision.SKIP, failed)

        // 重试会清空已记录的键并复位失败标记，此时必须放行
        val retried = SentenceGate.decide(
            isSentenceMode = true,
            sentence = null,
            failed = false,
            lastRequestKey = null,
            requestKey = "1#0#w1",
        )
        assertEquals(SentenceGate.Decision.LOOK_UP_CACHE, retried)
    }

    @Test
    fun usableCachedSentenceIsReused() {
        val cached = SentenceGate.cachedOrNull("I bought an apple yesterday.", "apple")
        assertNotNull(cached)
        assertEquals("I bought an apple yesterday.", cached)
    }

    @Test
    fun dirtyCacheIsRegenerated() {
        // 不含目标词
        assertNull(SentenceGate.cachedOrNull("I bought a pear yesterday.", "apple"))
        // 带中文解释，不能当例句朗读
        assertNull(SentenceGate.cachedOrNull("苹果 apple 的例句缺失", "apple"))
        // 过短，听不出完整意思
        assertNull(SentenceGate.cachedOrNull("apple", "apple"))
        // 缓存为空
        assertNull(SentenceGate.cachedOrNull(null, "apple"))
    }

    @Test
    fun generatedTextIsSanitizedOrReportedEmpty() {
        // 模型开头的寒暄被丢掉，只留含目标词的那一行
        val cleaned = SentenceGate.generatedOrEmpty(
            "Sure! Here is one:\nThe apple fell from the tree.",
            "apple",
        )
        assertEquals("The apple fell from the tree.", cleaned)

        // 只有思考块与解释，没有可朗读的句子
        assertEquals("", SentenceGate.generatedOrEmpty("<think>先想</think>请提供单词。", "apple"))
        // 生成超时等情况直接给 null
        assertEquals("", SentenceGate.generatedOrEmpty(null, "apple"))
        // 句子里不含目标词同样判为不可用
        assertEquals("", SentenceGate.generatedOrEmpty("The pear fell from the tree.", "apple"))
    }

    @Test
    fun sentenceAndFailureStatesAreIndependent() {
        // 已经有例句时，失败标记不应影响界面（门禁仍跳过，避免覆盖已有句子）
        val decision = SentenceGate.decide(
            isSentenceMode = true,
            sentence = "The apple fell from the tree.",
            failed = true,
            lastRequestKey = null,
            requestKey = "2#1#w2",
        )
        assertEquals(SentenceGate.Decision.SKIP, decision)
        assertTrue(SentenceGate.cachedOrNull("The apple fell from the tree.", "apple") != null)
    }
}
