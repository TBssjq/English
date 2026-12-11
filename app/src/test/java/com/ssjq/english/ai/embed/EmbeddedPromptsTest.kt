package com.ssjq.english.ai.embed

import com.ssjq.english.ai.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 嵌入式提示的词构建测试。
 *
 * 面向 1.7B 小模型，提示词必须自带硬约束（字数上限、单句、不得解释），
 * 一旦有人删掉这些句子，模型输出就会跑偏并挤爆界面上的那一块位置。
 */
class EmbeddedPromptsTest {

    /** 系统提示统一约束：中文、限长、禁止解释与分点 */
    private fun assertSystemConstraint(
        messages: List<com.ssjq.english.ai.ChatMessage>,
        maxChars: Int,
    ) {
        assertEquals(2, messages.size)
        assertEquals(ChatRole.SYSTEM, messages[0].role)
        assertEquals(ChatRole.USER, messages[1].role)
        val system = messages[0].text
        assertTrue(system.contains("中文"))
        assertTrue(system.contains("不超过"))
        assertTrue(system.contains("${maxChars}"))
        assertTrue(system.contains("不要分点"))
    }

    @Test
    fun homeDailyCarriesLearningData() {
        val messages = EmbeddedPrompts.homeDaily(
            bookName = "四级核心词",
            dueCount = 12,
            wrongCount = 3,
            remainingWords = 18,
            goalWords = 50,
            streakDays = 4,
        )
        assertSystemConstraint(messages, 30)
        val user = messages[1].text
        assertTrue(user.contains("四级核心词"))
        assertTrue(user.contains("12"))
        assertTrue(user.contains("连续学习 4 天"))
    }

    @Test
    fun blankBookNameFallsBackToNeutralWord() {
        val messages = EmbeddedPrompts.homeDaily(
            bookName = "   ",
            dueCount = 1,
            wrongCount = 0,
            remainingWords = 0,
            goalWords = 20,
            streakDays = 1,
        )
        assertTrue(messages[1].text.contains("未选择"))
    }

    @Test
    fun phraseDetailOnlyAsksOneUsage() {
        val messages = EmbeddedPrompts.phraseDetail(
            headWord = "give",
            phrases = "give up 放弃；give in 屈服",
        )
        assertSystemConstraint(messages, 40)
        val user = messages[1].text
        assertTrue(user.contains("give up"))
        assertTrue(user.contains("短语用法"))
    }

    @Test
    fun quizPlanListsAllCandidateModes() {
        val modes = listOf("英选中", "中选英", "拼写测试")
        val messages = EmbeddedPrompts.quizPlan(
            bookName = "四级核心词",
            sourceLabel = "错题本",
            availableCount = 42,
            wrongCount = 17,
            modes = modes,
        )
        assertSystemConstraint(messages, 30)
        // 必须把候选题型原样交给模型，否则界面无法把建议映射回题型
        modes.forEach { assertTrue(messages[1].text.contains(it)) }
        assertTrue(messages[1].text.contains("错题本"))
    }

    @Test
    fun sessionSummaryAvoidsRepeatingAccuracy() {
        val messages = EmbeddedPrompts.sessionSummary(
            bookName = "四级核心词",
            correct = 17,
            total = 20,
            wrongWords = 3,
        )
        val system = messages[0].text
        assertTrue(system.contains("复盘"))
        assertTrue(system.contains("不要重复正确率"))
        assertTrue(messages[1].text.contains("错题 3 个"))
    }

    @Test
    fun askKeepsQuestionAndBackground() {
        val context = EmbeddedAskContext(
            title = "围绕 apple 提问",
            presets = listOf("怎么记？"),
            background = "单词 apple，释义 n. 苹果",
        )
        val messages = EmbeddedPrompts.ask(context, "它和 pear 有什么区别？")
        assertTrue(messages[0].text.contains("150"))
        val user = messages[1].text
        assertTrue(user.contains("apple"))
        assertTrue(user.contains("它和 pear 有什么区别？"))
    }

    @Test
    fun askTruncatesOverlongBackground() {
        val context = EmbeddedAskContext(
            title = "长背景",
            presets = emptyList(),
            background = "背".repeat(1_000),
        )
        val user = EmbeddedPrompts.ask(context, "问").last().text
        // 背景被截断，避免 prompt 过长拖慢小模型
        assertTrue(user.length < 500)
        assertFalse(user.contains("背".repeat(400)))
    }

    @Test
    fun sentenceGenLocksOneEnglishSentenceWithTargetWord() {
        val messages = EmbeddedPrompts.sentenceGen(
            headWord = "apple",
            translation = "n. 苹果；苹果树",
        )
        assertEquals(2, messages.size)
        assertEquals(ChatRole.SYSTEM, messages[0].role)
        assertEquals(ChatRole.USER, messages[1].role)
        val system = messages[0].text
        // 例句题会把这句直接朗读出来，提示必须锁死：单句、含目标词、全英文、不带序号引号
        assertTrue(system.contains("一句英文例句"))
        assertTrue(system.contains("必须包含给定单词"))
        assertTrue(system.contains("中文"))
        assertTrue(system.contains("不要引号"))
        assertTrue(system.contains("15"))
        val user = messages[1].text
        assertTrue(user.contains("单词：apple"))
        assertTrue(user.contains("苹果"))
        assertTrue(user.contains("请写一句包含 apple 的英文例句"))
    }

    @Test
    fun sentenceGenTruncatesOverlongTranslation() {
        val messages = EmbeddedPrompts.sentenceGen("apple", "解".repeat(500))
        val user = messages[1].text
        // 释义只做背景参考，超长部分截掉，避免小模型被长释义带跑
        assertTrue(user.length < 300)
        assertFalse(user.contains("解".repeat(200)))
    }
}
