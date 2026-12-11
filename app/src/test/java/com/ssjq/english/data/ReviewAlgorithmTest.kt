package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

/**
 * 复习调度纯计算部分的单元测试。
 * 覆盖冷启动基线、耗时标准化、内部四级评分、稳定性、难度与个性化统计，
 * 对应方案第 12.1 节逐条列出。
 */
class ReviewAlgorithmTest {

    private val coldBaselineLog = ln(2.12)

    // ---------------------------------------------------------------- 冷启动基线

    @Test
    fun 冷启动基线按词长与释义长度线性估算() {
        assertEquals(800.0, ReviewAlgorithm.coldStartMs(0, 0), 1e-9)
        assertEquals(2120.0, ReviewAlgorithm.coldStartMs(6, 0), 1e-9)
        assertEquals(800.0 + 220.0 * 12 + 6.0 * 10, ReviewAlgorithm.coldStartMs(12, 10), 1e-9)
    }

    @Test
    fun 冷启动对数基线等于基线毫秒数的自然对数() {
        assertEquals(ln(2.12), ReviewAlgorithm.coldStartLogSeconds(6, 0), 1e-9)
        assertEquals(
            ln(ReviewAlgorithm.coldStartMs(9, 20) / 1000.0),
            ReviewAlgorithm.coldStartLogSeconds(9, 20),
            1e-9,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun 词长为负时冷启动基线抛出异常() {
        ReviewAlgorithm.coldStartMs(-1, 0)
    }

    // ---------------------------------------------------------------- 耗时标准化

    @Test
    fun 耗时等于基线时犹豫度取中值() {
        val hesitation = ReviewAlgorithm.hesitation(
            durationMs = 2120L,
            meanLogSeconds = coldBaselineLog,
            stdLogSeconds = ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS,
            fuzzyHint = false,
        )
        assertEquals(0.5, hesitation, 1e-6)
    }

    @Test
    fun 极快与极慢的耗时都被限制在零到一之间() {
        val fast = ReviewAlgorithm.hesitation(
            durationMs = 1L,
            meanLogSeconds = coldBaselineLog,
            stdLogSeconds = ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS,
            fuzzyHint = false,
        )
        val slow = ReviewAlgorithm.hesitation(
            durationMs = 120_000L,
            meanLogSeconds = coldBaselineLog,
            stdLogSeconds = ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS,
            fuzzyHint = false,
        )
        assertEquals(0.0, fast, 1e-9)
        assertEquals(1.0, slow, 1e-9)
        assertTrue(fast in 0.0..1.0)
        assertTrue(slow in 0.0..1.0)
    }

    @Test
    fun 标准差过小时按最小标准差参与标准化() {
        // 标准差为 0 时不取最小标准差会除零，这里必须退化为 0.25
        val hesitation = ReviewAlgorithm.hesitation(
            durationMs = 2120L,
            meanLogSeconds = coldBaselineLog,
            stdLogSeconds = 0.0,
            fuzzyHint = false,
        )
        assertEquals(0.5, hesitation, 1e-6)
    }

    @Test
    fun 点过模糊后犹豫度不低于零点六() {
        val hesitation = ReviewAlgorithm.hesitation(
            durationMs = 100L,
            meanLogSeconds = coldBaselineLog,
            stdLogSeconds = ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS,
            fuzzyHint = true,
        )
        assertEquals(ReviewAlgorithm.FUZZY_HESITATION_FLOOR, hesitation, 1e-9)
        assertEquals(0.6, hesitation, 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun 耗时为负时抛出异常() {
        ReviewAlgorithm.hesitation(-1L, coldBaselineLog, 0.35, false)
    }

    // ---------------------------------------------------------------- 掌握度与内部评分

    @Test
    fun 无历史时掌握度取先验中值() {
        assertEquals(0.5, ReviewAlgorithm.mastery(0, 0, 0), 1e-9)
    }

    @Test
    fun 遗忘次数降低掌握度() {
        val withoutLapse = ReviewAlgorithm.mastery(10, 8, 0)
        val withLapse = ReviewAlgorithm.mastery(10, 8, 3)
        assertTrue(withLapse < withoutLapse)
        assertEquals((10.0 / 14.0) / (1.0 + 0.15 * 3), withLapse, 1e-9)
    }

    @Test
    fun 答错得到内部评分一() {
        assertEquals(1, ReviewAlgorithm.grade(correct = false, hesitation = 0.0, mastery = 1.0))
    }

    @Test
    fun 快速正确得到内部评分四() {
        assertEquals(4, ReviewAlgorithm.grade(correct = true, hesitation = 0.2, mastery = 0.8))
    }

    @Test
    fun 慢速正确得到内部评分二() {
        assertEquals(2, ReviewAlgorithm.grade(correct = true, hesitation = 0.85, mastery = 0.8))
    }

    @Test
    fun 历史掌握度低时即使答对也只给二() {
        assertEquals(2, ReviewAlgorithm.grade(correct = true, hesitation = 0.2, mastery = 0.3))
    }

    @Test
    fun 表现接近个人基线时得到内部评分三() {
        assertEquals(3, ReviewAlgorithm.grade(correct = true, hesitation = 0.5, mastery = 0.6))
    }

    // ---------------------------------------------------------------- 稳定性

    @Test
    fun 首次稳定的稳定性按内部评分分档() {
        assertEquals(1.0, ReviewAlgorithm.initialStabilityDays(1), 1e-9)
        assertEquals(2.0, ReviewAlgorithm.initialStabilityDays(2), 1e-9)
        assertEquals(3.0, ReviewAlgorithm.initialStabilityDays(3), 1e-9)
        assertEquals(5.0, ReviewAlgorithm.initialStabilityDays(4), 1e-9)
    }

    @Test
    fun 答对后稳定性不下降且按增长系数放大() {
        val current = 4.0
        val next = ReviewAlgorithm.nextStabilityDays(
            current = current,
            grade = 3,
            retrievability = 0.5,
            hesitation = 0.5,
            mastery = 0.5,
        )
        assertTrue(next >= current)
        // growth = 1 + 2.5 * 0.5 * (1.3 - 0.5) * (0.5 + 0.5 * 0.5) = 1.75
        // 再乘强化奖励 1.10：4 * 1.75 * 1.10 = 7.7
        assertEquals(7.7, next, 1e-9)
    }

    @Test
    fun 答对后的稳定性高于没有强化奖励的结果() {
        val next = ReviewAlgorithm.nextStabilityDays(4.0, 3, 0.5, 0.5, 0.5)
        val withoutReward = 4.0 * 1.75
        assertTrue(next > withoutReward)
        assertEquals(withoutReward * ReviewAlgorithm.REINFORCEMENT_REWARD, next, 1e-9)
        assertEquals(1.10, ReviewAlgorithm.REINFORCEMENT_REWARD, 1e-9)
    }

    @Test
    fun 答对完全没有增长空间时仍获得强化奖励() {
        // growth 被夹到 1.0 之后仍要乘奖励系数，稳定性不会停在原值
        val next = ReviewAlgorithm.nextStabilityDays(
            current = 10.0,
            grade = 3,
            retrievability = 1.0,
            hesitation = 1.0,
            mastery = 0.0,
        )
        assertEquals(11.0, next, 1e-9)
    }

    @Test
    fun 答错后的稳定性仍低于答对结果() {
        val correct = ReviewAlgorithm.nextStabilityDays(6.0, 4, 0.7, 0.2, 0.7)
        val wrong = ReviewAlgorithm.nextStabilityDays(6.0, 1, 0.7, 0.2, 0.7)
        assertTrue(wrong < correct)
        assertEquals(6.0 * ReviewAlgorithm.LAPSE_DECAY, wrong, 1e-9)
        // 答错不经过强化奖励，衰减系数原样生效
        assertEquals(3.5, ReviewAlgorithm.nextStabilityDays(10.0, 1, 0.9, 0.5, 0.5), 1e-9)
    }

    @Test
    fun 快速正确的稳定性增幅高于慢速正确() {
        val fast = ReviewAlgorithm.nextStabilityDays(5.0, 4, 0.7, 0.2, 0.7)
        val slow = ReviewAlgorithm.nextStabilityDays(5.0, 2, 0.7, 0.9, 0.7)
        assertTrue(fast > slow)
    }

    @Test
    fun 答错后稳定性下降到衰减系数且最低一天() {
        assertEquals(3.5, ReviewAlgorithm.nextStabilityDays(10.0, 1, 0.9, 0.5, 0.5), 1e-9)
        assertEquals(1.0, ReviewAlgorithm.nextStabilityDays(1.0, 1, 0.9, 0.5, 0.5), 1e-9)
    }

    @Test
    fun 稳定性不超过上限() {
        assertEquals(
            365.0,
            ReviewAlgorithm.nextStabilityDays(360.0, 4, 0.0, 0.0, 1.0),
            1e-9,
        )
    }

    @Test
    fun 强化奖励同样受稳定性上限约束() {
        // 350 * 1.0 * 1.10 = 385，必须被夹回上限
        assertEquals(
            ReviewAlgorithm.MAX_STABILITY_DAYS,
            ReviewAlgorithm.nextStabilityDays(350.0, 4, 1.0, 1.0, 0.0),
            1e-9,
        )
    }

    // ---------------------------------------------------------------- 弱词强化权重

    @Test
    fun 稳定性越低弱词权重越高() {
        val weak = ReviewAlgorithm.weaknessWeight(1.0, 5.0, 0)
        val medium = ReviewAlgorithm.weaknessWeight(10.0, 5.0, 0)
        val strong = ReviewAlgorithm.weaknessWeight(120.0, 5.0, 0)
        assertTrue(weak > medium)
        assertTrue(medium > strong)
    }

    @Test
    fun 难度越高弱词权重越高() {
        val easy = ReviewAlgorithm.weaknessWeight(5.0, 1.0, 0)
        val hard = ReviewAlgorithm.weaknessWeight(5.0, 10.0, 0)
        assertTrue(hard > easy)
        assertEquals(0.5, hard - easy, 1e-9)
    }

    @Test
    fun 遗忘次数越多弱词权重越高且存在封顶() {
        val fresh = ReviewAlgorithm.weaknessWeight(5.0, 5.0, 0)
        val lapsed = ReviewAlgorithm.weaknessWeight(5.0, 5.0, 3)
        val capped = ReviewAlgorithm.weaknessWeight(5.0, 5.0, ReviewAlgorithm.WEAK_LAPSE_CAP)
        val beyond = ReviewAlgorithm.weaknessWeight(5.0, 5.0, ReviewAlgorithm.WEAK_LAPSE_CAP + 5)
        assertTrue(lapsed > fresh)
        assertEquals(0.25, capped - fresh, 1e-9)
        assertEquals(capped, beyond, 1e-9)
    }

    @Test
    fun 弱词与熟词权重按三项叠加() {
        // 1/2 + 0.5 * (7/9) + 0.25 * (3/8)
        val weak = ReviewAlgorithm.weaknessWeight(2.0, 8.0, 3)
        assertEquals(0.5 + 0.5 * 7.0 / 9.0 + 0.25 * 3.0 / 8.0, weak, 1e-9)
        assertTrue(weak > ReviewAlgorithm.weaknessWeight(60.0, 2.0, 0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun 稳定性为零时弱词权重抛出异常() {
        ReviewAlgorithm.weaknessWeight(0.0, 5.0, 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun 难度越界时弱词权重抛出异常() {
        ReviewAlgorithm.weaknessWeight(5.0, 11.0, 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun 遗忘次数为负时弱词权重抛出异常() {
        ReviewAlgorithm.weaknessWeight(5.0, 5.0, -1)
    }

    // ---------------------------------------------------------------- 难度

    @Test
    fun 答错时难度提高一点五并限制上限() {
        assertEquals(6.5, ReviewAlgorithm.nextDifficulty(5.0, 1, 0.5, 0.5), 1e-9)
        assertEquals(10.0, ReviewAlgorithm.nextDifficulty(9.5, 1, 0.5, 0.5), 1e-9)
        assertEquals(10.0, ReviewAlgorithm.nextDifficulty(10.0, 1, 0.5, 0.5), 1e-9)
    }

    @Test
    fun 快速答对时难度下降且不低于一下限() {
        assertEquals(4.52, ReviewAlgorithm.nextDifficulty(5.0, 4, 0.0, 0.5), 1e-9)
        assertEquals(1.0, ReviewAlgorithm.nextDifficulty(1.0, 4, 0.0, 0.5), 1e-9)
    }

    @Test
    fun 难度始终落在一到十之间() {
        var difficulty = ReviewAlgorithm.INITIAL_DIFFICULTY
        val grades = listOf(1, 2, 3, 4, 4, 1, 1, 3, 4, 2)
        grades.forEach { grade ->
            difficulty = ReviewAlgorithm.nextDifficulty(difficulty, grade, 0.9, 0.1)
            assertTrue(difficulty in ReviewAlgorithm.MIN_DIFFICULTY..ReviewAlgorithm.MAX_DIFFICULTY)
        }
        grades.forEach { grade ->
            difficulty = ReviewAlgorithm.nextDifficulty(difficulty, grade, 0.0, 0.9)
            assertTrue(difficulty in ReviewAlgorithm.MIN_DIFFICULTY..ReviewAlgorithm.MAX_DIFFICULTY)
        }
    }

    // ---------------------------------------------------------------- 间隔与可回忆概率

    @Test
    fun 间隔按目标可回忆概率换算并限制在一到三百六十五天() {
        assertEquals(1L, ReviewAlgorithm.intervalDays(1.0))
        assertEquals(30L, ReviewAlgorithm.intervalDays(30.0))
        assertEquals(365L, ReviewAlgorithm.intervalDays(365.0))
        assertEquals(365L, ReviewAlgorithm.intervalDays(10_000.0))
    }

    @Test
    fun 可回忆概率随间隔衰减() {
        assertEquals(1.0, ReviewAlgorithm.retrievability(0.0, 5.0), 1e-9)
        assertEquals(0.5, ReviewAlgorithm.retrievability(45.0, 5.0), 1e-9)
        assertTrue(ReviewAlgorithm.retrievability(90.0, 5.0) < 0.5)
    }

    @Test(expected = IllegalArgumentException::class)
    fun 稳定性为零时可回忆概率抛出异常() {
        ReviewAlgorithm.retrievability(1.0, 0.0)
    }

    // ---------------------------------------------------------------- 旧数据兼容

    @Test
    fun 旧等级换算稳定性保持二次幂规则() {
        assertEquals(1.0, ReviewAlgorithm.legacyStabilityDays(0), 1e-9)
        assertEquals(8.0, ReviewAlgorithm.legacyStabilityDays(3), 1e-9)
        assertEquals(256.0, ReviewAlgorithm.legacyStabilityDays(8), 1e-9)
        assertEquals(365.0, ReviewAlgorithm.legacyStabilityDays(10), 1e-9)
    }

    @Test
    fun 旧正确率换算难度落在合法区间() {
        assertEquals(5.5, ReviewAlgorithm.legacyDifficulty(0, 0), 1e-9)
        val perfect = ReviewAlgorithm.legacyDifficulty(10, 10)
        val broken = ReviewAlgorithm.legacyDifficulty(10, 0)
        assertTrue(perfect in ReviewAlgorithm.MIN_DIFFICULTY..ReviewAlgorithm.MAX_DIFFICULTY)
        assertTrue(broken in ReviewAlgorithm.MIN_DIFFICULTY..ReviewAlgorithm.MAX_DIFFICULTY)
        assertTrue(perfect < broken)
    }

    // ---------------------------------------------------------------- 个性化统计

    @Test
    fun 均值滑动平均在无样本时直接取当前值() {
        assertEquals(1.5, ReviewAlgorithm.ewmaMean(0.0, 0, 1.5), 1e-9)
        assertEquals(1.1, ReviewAlgorithm.ewmaMean(1.0, 5, 2.0), 1e-9)
    }

    @Test
    fun 标准差滑动平均在无样本时为零() {
        assertEquals(0.0, ReviewAlgorithm.ewmaStd(0.0, 0, 0.0, 1.0, 1.0), 1e-9)
        val std = ReviewAlgorithm.ewmaStd(0.0, 1, 1.0, 1.1, 2.0)
        assertEquals(kotlin.math.sqrt(0.1 * 0.81), std, 1e-9)
    }

    @Test
    fun 题型耗时统计按题型标签分开累计() {
        var stats = ReviewAlgorithm.updateModeStats(emptyMap(), "EnSelectCn", 1.0)
        stats = ReviewAlgorithm.updateModeStats(stats, "Spelling", 2.5)
        assertEquals(2, stats.size)
        assertEquals(1, stats.getValue("EnSelectCn").sampleCount)
        assertEquals(2.5, stats.getValue("Spelling").meanLogSeconds, 1e-9)

        stats = ReviewAlgorithm.updateModeStats(stats, "EnSelectCn", 2.0)
        val select = stats.getValue("EnSelectCn")
        assertEquals(2, select.sampleCount)
        assertEquals(1.1, select.meanLogSeconds, 1e-9)
        // 拼写题的统计不受选择题影响
        assertEquals(1, stats.getValue("Spelling").sampleCount)
    }

    @Test
    fun 疯狂刷题题源统计按题源分开累计() {
        var stats = ReviewAlgorithm.updateCrazySourceStats(emptyMap(), "WRONG", true)
        stats = ReviewAlgorithm.updateCrazySourceStats(stats, "WRONG", false)
        stats = ReviewAlgorithm.updateCrazySourceStats(stats, "FAVORITE", true)
        assertEquals(2, stats.size)
        assertEquals(1, stats.getValue("WRONG").correct)
        assertEquals(2, stats.getValue("WRONG").total)
        assertEquals(1, stats.getValue("FAVORITE").correct)
        assertEquals(1, stats.getValue("FAVORITE").total)
    }

    @Test(expected = IllegalArgumentException::class)
    fun 空题型标签抛出异常() {
        ReviewAlgorithm.updateModeStats(emptyMap(), " ", 1.0)
    }

    // ---------------------------------------------------------------- 单次耗时上下限

    @Test
    fun 秒答与后台长时间停留的耗时都被夹取到有效区间() {
        assertEquals(ReviewAlgorithm.MIN_VALID_DURATION_MS, ReviewAlgorithm.clampDuration(0L))
        assertEquals(ReviewAlgorithm.MIN_VALID_DURATION_MS, ReviewAlgorithm.clampDuration(718L))
        // 37 秒（前台 7 秒 + 熄屏 30 秒）仍在有效区间内，配合前后台暂停后已是真实停留
        assertEquals(37_281L, ReviewAlgorithm.clampDuration(37_281L))
        assertEquals(
            ReviewAlgorithm.MAX_VALID_DURATION_MS,
            ReviewAlgorithm.clampDuration(192_438L),
        )
        // 正常作答的耗时原样保留
        assertEquals(4_500L, ReviewAlgorithm.clampDuration(4_500L))
    }

    @Test
    fun 只有落在有效区间内的耗时才允许更新基线() {
        assertTrue(ReviewAlgorithm.isDurationSane(ReviewAlgorithm.MIN_VALID_DURATION_MS))
        assertTrue(ReviewAlgorithm.isDurationSane(ReviewAlgorithm.MAX_VALID_DURATION_MS))
        assertTrue(ReviewAlgorithm.isDurationSane(4_500L))
        assertTrue(!ReviewAlgorithm.isDurationSane(299L))
        assertTrue(!ReviewAlgorithm.isDurationSane(60_001L))
    }

    @Test
    fun 夹取后的慢答耗时不会被判成极快() {
        // 熄屏 30 秒再答（前台 7 秒 + 后台 30 秒）经夹取后仍属于「久思」，
        // 不应因为后台时间被算成低犹豫，从而拿到偏高的评分
        val hesitation = ReviewAlgorithm.hesitation(
            durationMs = ReviewAlgorithm.clampDuration(37_281L),
            meanLogSeconds = coldBaselineLog,
            stdLogSeconds = ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS,
            fuzzyHint = false,
        )
        assertTrue(hesitation >= 0.99)
    }
}