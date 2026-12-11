package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewSchedulerTest {

    @Test
    fun 不认识时等级归零且次日复习() {
        assertEquals(0, ReviewScheduler.nextLevel(5, 0))
        assertEquals(1L, ReviewScheduler.intervalDays(0, 0))
    }

    @Test
    fun 模糊时等级降一级且间隔缩短() {
        assertEquals(2, ReviewScheduler.nextLevel(3, 1))
        assertEquals(0, ReviewScheduler.nextLevel(0, 1))
        assertEquals(2L, ReviewScheduler.intervalDays(2, 1))
    }

    @Test
    fun 认识时等级递增且间隔按二次幂增长() {
        assertEquals(1, ReviewScheduler.nextLevel(0, 2))
        assertEquals(1L, ReviewScheduler.intervalDays(0, 2))
        assertEquals(2L, ReviewScheduler.intervalDays(1, 2))
        assertEquals(8L, ReviewScheduler.intervalDays(3, 2))
        assertEquals(256L, ReviewScheduler.intervalDays(8, 2))
    }

    @Test
    fun 等级存在上限() {
        assertEquals(8, ReviewScheduler.nextLevel(8, 2))
        assertEquals(256L, ReviewScheduler.intervalDays(8, 2))
    }

    @Test(expected = IllegalArgumentException::class)
    fun 非法评分直接抛出() {
        ReviewScheduler.nextLevel(1, 3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun 非法间隔评分直接抛出() {
        ReviewScheduler.intervalDays(1, -1)
    }

    // ---------------------------------------------------------------- 到期队列的强化权重排序

    @Test
    fun 空队列排序后仍为空() {
        assertTrue(ReviewScheduler.rankDueStates(emptyList()).isEmpty())
    }

    @Test
    fun 到期日早的排在前面且不被权重顶掉() {
        val strong = state("w_strong", due = "2026-12-08", stability = 120.0)
        val weak = state("w_weak", due = "2026-12-09", stability = 1.0)
        val ranked = ReviewScheduler.rankDueStates(listOf(weak, strong))
        assertEquals(listOf("w_strong", "w_weak"), ranked.map { it.wordId })
    }

    @Test
    fun 相同到期日下弱词排在熟词前面() {
        val strong = state("w_strong", due = "2026-12-08", stability = 60.0, difficulty = 2.0, lapses = 0)
        val weak = state("w_weak", due = "2026-12-08", stability = 1.5, difficulty = 8.0, lapses = 4)
        val ranked = ReviewScheduler.rankDueStates(listOf(strong, weak))
        assertEquals(listOf("w_weak", "w_strong"), ranked.map { it.wordId })
    }

    @Test
    fun 稳定性与难度都相同时遗忘次数多的排在前面() {
        val fresh = state("w_fresh", due = "2026-12-08", stability = 3.0, difficulty = 5.0, lapses = 0)
        val lapsed = state("w_lapsed", due = "2026-12-08", stability = 3.0, difficulty = 5.0, lapses = 5)
        val ranked = ReviewScheduler.rankDueStates(listOf(fresh, lapsed))
        assertEquals(listOf("w_lapsed", "w_fresh"), ranked.map { it.wordId })
    }

    @Test
    fun 相同到期日下错题本词汇优先() {
        val plain = state("w_plain", due = "2026-12-08", stability = 1.0, difficulty = 9.0, lapses = 6)
        val wrong = state("w_wrong", due = "2026-12-08", stability = 40.0, difficulty = 2.0, lapses = 0)
        val ranked = ReviewScheduler.rankDueStates(listOf(plain, wrong), setOf("w_wrong"))
        assertEquals(listOf("w_wrong", "w_plain"), ranked.map { it.wordId })
    }

    @Test
    fun 错题优先只作用于同一到期日() {
        val older = state("w_older", due = "2026-12-07", stability = 90.0)
        val wrong = state("w_wrong", due = "2026-12-08", stability = 1.0, lapses = 8)
        val ranked = ReviewScheduler.rankDueStates(listOf(wrong, older), setOf("w_wrong"))
        assertEquals(listOf("w_older", "w_wrong"), ranked.map { it.wordId })
    }

    @Test
    fun 同一单词在队列里只保留一条() {
        val first = state("w_same", due = "2026-12-08", stability = 2.0)
        val duplicate = state("w_same", due = "2026-12-08", stability = 50.0)
        val ranked = ReviewScheduler.rankDueStates(listOf(first, duplicate))
        assertEquals(1, ranked.size)
        assertEquals("w_same", ranked.single().wordId)
    }

    @Test
    fun 相同输入的排序结果保持一致() {
        val states = listOf(
            state("w_b", due = "2026-12-08", stability = 4.0),
            state("w_a", due = "2026-12-08", stability = 4.0),
            state("w_c", due = "2026-12-08", stability = 4.0),
        )
        val first = ReviewScheduler.rankDueStates(states).map { it.wordId }
        val second = ReviewScheduler.rankDueStates(states).map { it.wordId }
        assertEquals(listOf("w_a", "w_b", "w_c"), first)
        assertEquals(first, second)
    }

    private fun state(
        wordId: String,
        due: String,
        stability: Double,
        difficulty: Double = ReviewAlgorithm.INITIAL_DIFFICULTY,
        lapses: Int = 0,
    ): ReviewState = ReviewState(
        dbName = "CET4_1",
        wordId = wordId,
        level = 0,
        stabilityDays = stability,
        difficulty = difficulty,
        nextReviewDate = due,
        lastReviewedDate = null,
        totalReviews = 1,
        correctReviews = 0,
        lapses = lapses,
        meanLogSeconds = ReviewAlgorithm.coldStartLogSeconds(),
        lastDurationMs = 4000L,
        lastQuizMode = null,
        lastCrazySource = null,
        lastSourceKey = null,
    )
}
