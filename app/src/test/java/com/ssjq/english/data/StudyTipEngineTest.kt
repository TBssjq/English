package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyTipEngineTest {

    @Test
    fun dueWordsHaveHighestPriority() {
        val tip = StudyTipEngine.forHome(
            dueCount = 12,
            wrongCount = 8,
            remainingWords = 10,
            streakDays = 3,
            goalReached = false,
        )
        assertEquals("先复习到期词", tip.title)
        assertEquals("开始复习", tip.actionLabel)
        assertTrue(tip.message.contains("12"))
    }

    @Test
    fun wrongBookIsSuggestedWhenNoDueWords() {
        val tip = StudyTipEngine.forHome(
            dueCount = 0,
            wrongCount = 8,
            remainingWords = 10,
            streakDays = 3,
            goalReached = false,
        )
        assertEquals("错题值得再看一眼", tip.title)
        assertEquals("看看错题", tip.actionLabel)
    }

    @Test
    fun goalReachedShowsEncouragement() {
        val tip = StudyTipEngine.forHome(
            dueCount = 0,
            wrongCount = 0,
            remainingWords = 0,
            streakDays = 6,
            goalReached = true,
        )
        assertEquals("今日目标已完成", tip.title)
        assertTrue(tip.message.contains("6"))
        assertEquals("问问 AI", tip.actionLabel)
    }

    @Test
    fun nearGoalShowsSmallNextStep() {
        val tip = StudyTipEngine.forHome(
            dueCount = 0,
            wrongCount = 0,
            remainingWords = 3,
            streakDays = 0,
            goalReached = false,
        )
        assertEquals("只差一点", tip.title)
        assertEquals("继续学习", tip.actionLabel)
    }

    @Test
    fun coldStartSuggestsFiveWords() {
        val tip = StudyTipEngine.forHome(
            dueCount = 0,
            wrongCount = 0,
            remainingWords = 20,
            streakDays = 0,
            goalReached = false,
        )
        assertEquals("今天从少量开始", tip.title)
        assertEquals("开始学习", tip.actionLabel)
        assertTrue(tip.aiPrompt.contains("待复习 0 个词"))
        assertTrue(tip.aiPrompt.contains("连续学习 0 天"))
    }
}
