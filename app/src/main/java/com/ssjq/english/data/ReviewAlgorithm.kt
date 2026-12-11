package com.ssjq.english.data

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * 复习调度的纯计算部分。
 * 所有函数不依赖 Android 环境，边界条件在单元测试里逐条验证。
 */
object ReviewAlgorithm {

    const val MIN_STABILITY_DAYS = 1.0
    const val MAX_STABILITY_DAYS = 365.0
    const val MIN_DIFFICULTY = 1.0
    const val MAX_DIFFICULTY = 10.0
    const val INITIAL_DIFFICULTY = 5.0
    const val DESIRED_RECALL = 0.90
    const val MIN_STD_LOG_SECONDS = 0.25
    const val DEFAULT_STD_LOG_SECONDS = 0.35
    const val FUZZY_HESITATION_FLOOR = 0.6
    /** 冷启动阶段还没有个人耗时数据，按典型词条估算基线 */
    const val DEFAULT_WORD_LENGTH = 6
    const val DEFAULT_MEANING_CHARS = 0
    /** 样本量达到该值后才启用个人耗时基线 */
    const val MIN_SAMPLE_COUNT = 5
    /** 答错时稳定性的衰减系数 */
    const val LAPSE_DECAY = 0.35
    /** 答错时难度增量 */
    const val WRONG_DIFFICULTY_DELTA = 1.5
    /** 答对时的记忆强化奖励：在原有增长结果上再放大一档 */
    const val REINFORCEMENT_REWARD = 1.10
    /** 弱词排序权重里稳定性项的系数 */
    const val WEAK_STABILITY_WEIGHT = 1.0
    /** 弱词排序权重里难度项的系数 */
    const val WEAK_DIFFICULTY_WEIGHT = 0.5
    /** 弱词排序权重里遗忘次数项的系数 */
    const val WEAK_LAPSE_WEIGHT = 0.25
    /** 遗忘次数参与权重计算的计数上限，超出部分不再提高权重 */
    const val WEAK_LAPSE_CAP = 8

    /**
     * 单次答题耗时的有效区间。
     *
     * 低于 [MIN_VALID_DURATION_MS] 视为「秒答」（自动化点击、误触、题还没看完就打分），
     * 高于 [MAX_VALID_DURATION_MS] 视为离题或熄屏/切后台长停留。
     * 这两类耗时都不能直接进入犹豫度计算，也不能写进个人耗时基线，
     * 否则会系统性拉偏评分与后续的间隔安排。
     * 下限取冷启动估算里最短的基线（800ms，0 词长 0 释义），
     * 即「再快也不该快过最简单的词」，避免 718ms 这类极快点击被当成极度熟练。
     */
    const val MIN_VALID_DURATION_MS = 800L
    const val MAX_VALID_DURATION_MS = 60_000L

    /** 把单次答题耗时夹取到有效区间后再参与评分 */
    fun clampDuration(durationMs: Long): Long =
        durationMs.coerceIn(MIN_VALID_DURATION_MS, MAX_VALID_DURATION_MS)

    /** 原始耗时是否落在有效区间内；只有真值才允许更新个人耗时基线 */
    fun isDurationSane(durationMs: Long): Boolean =
        durationMs in MIN_VALID_DURATION_MS..MAX_VALID_DURATION_MS

    /**
     * 本次答题耗时是否允许进入个人耗时基线（词条 EWMA / 题型 EWMA / 全局 EWMA）。
     *
     * @param durationMs 原始停留耗时
     * @param recordSample 本次耗时是否算「一次有效作答样本」。
     *        跳过题传 false：跳过时的停留时间里混着「看题犹豫但没作答」的部分，
     *        它不是一次真实的作答耗时，写进 EWMA 会把该词、该题型乃至全局的
     *        耗时基线永久拉偏（实测把 CET4 词条的 meanLogSeconds 从 1.06 拉到 0.95）。
     */
    fun shouldUpdateBaseline(durationMs: Long, recordSample: Boolean = true): Boolean =
        recordSample && isDurationSane(durationMs)

    /** 冷启动基线：由词条长度与释义长度估算识别一个词需要的毫秒数 */
    fun coldStartMs(wordLength: Int, meaningChars: Int): Double {
        require(wordLength >= 0) { "词条长度不能为负数" }
        require(meaningChars >= 0) { "释义长度不能为负数" }
        return 800.0 + 220.0 * wordLength + 6.0 * meaningChars
    }

    fun coldStartLogSeconds(
        wordLength: Int = DEFAULT_WORD_LENGTH,
        meaningChars: Int = DEFAULT_MEANING_CHARS,
    ): Double = ln(coldStartMs(wordLength, meaningChars) / 1000.0)

    /** 距上次复习 t 天后的可回忆概率 */
    fun retrievability(elapsedDays: Double, stabilityDays: Double): Double {
        require(stabilityDays > 0.0) { "稳定性必须大于 0" }
        val elapsed = elapsedDays.coerceAtLeast(0.0)
        return 1.0 / (1.0 + elapsed / (9.0 * stabilityDays))
    }

    /** 耗时标准化后的犹豫度，取值 [0,1]；点过「模糊」时不低于 0.6 */
    fun hesitation(
        durationMs: Long,
        meanLogSeconds: Double,
        stdLogSeconds: Double,
        fuzzyHint: Boolean,
    ): Double {
        require(durationMs >= 0L) { "答题耗时不能为负数" }
        val seconds = (durationMs / 1000.0).coerceAtLeast(0.001)
        val z = (ln(seconds) - meanLogSeconds) / max(stdLogSeconds, MIN_STD_LOG_SECONDS)
        val raw = ((z + 1.0) / 2.0).coerceIn(0.0, 1.0)
        return if (fuzzyHint) max(raw, FUZZY_HESITATION_FLOOR) else raw
    }

    /** 词条掌握度，遗忘次数越多掌握度越低 */
    fun mastery(totalReviews: Int, correctReviews: Int, lapses: Int): Double {
        require(totalReviews >= 0) { "复习次数不能为负数" }
        require(correctReviews in 0..totalReviews) { "正确次数必须在 0..复习次数" }
        require(lapses >= 0) { "遗忘次数不能为负数" }
        val accuracy = (correctReviews + 2.0) / (totalReviews + 4.0)
        return accuracy / (1.0 + 0.15 * lapses)
    }

    /** 内部四级评分，只在调度中使用 */
    fun grade(correct: Boolean, hesitation: Double, mastery: Double): Int {
        if (!correct) return 1
        require(hesitation in 0.0..1.0) { "犹豫度必须在 0..1" }
        require(mastery in 0.0..1.0) { "掌握度必须在 0..1" }
        return when {
            hesitation >= 0.65 || mastery <= 0.35 -> 2
            hesitation <= 0.35 && mastery >= 0.5 -> 4
            else -> 3
        }
    }

    /** 首次复习的稳定性 */
    fun initialStabilityDays(grade: Int): Double = when (grade) {
        1 -> 1.0
        2 -> 2.0
        3 -> 3.0
        4 -> 5.0
        else -> throw IllegalArgumentException("内部评分必须是 1..4，实际为 $grade")
    }

    /** 答对时按可回忆概率与犹豫度增长，答错时按衰减系数缩小 */
    fun nextStabilityDays(
        current: Double,
        grade: Int,
        retrievability: Double,
        hesitation: Double,
        mastery: Double,
    ): Double {
        require(current > 0.0) { "稳定性必须大于 0" }
        require(grade in 1..4) { "内部评分必须是 1..4" }
        require(retrievability in 0.0..1.0) { "可回忆概率必须在 0..1" }
        require(hesitation in 0.0..1.0) { "犹豫度必须在 0..1" }
        require(mastery in 0.0..1.0) { "掌握度必须在 0..1" }
        if (grade == 1) {
            return (LAPSE_DECAY * current).coerceIn(MIN_STABILITY_DAYS, MAX_STABILITY_DAYS)
        }
        var growth = 1.0 + 2.5 * (1.0 - retrievability) * (1.3 - hesitation) * (0.5 + 0.5 * mastery)
        growth *= when (grade) {
            2 -> 0.75
            3 -> 1.00
            else -> 1.20
        }
        // 答对时稳定性只能持平或增长
        val bounded = growth.coerceAtLeast(1.0)
        // 答对获得记忆强化：在原有增长结果上再乘奖励系数，下限与上限保持不变。
        // 答错路径在上面的 grade == 1 分支里提前返回，仍按 LAPSE_DECAY 衰减。
        return (current * bounded * REINFORCEMENT_REWARD)
            .coerceIn(MIN_STABILITY_DAYS, MAX_STABILITY_DAYS)
    }

    /** 答错提高难度，答对按犹豫度与掌握度微调 */
    fun nextDifficulty(
        current: Double,
        grade: Int,
        hesitation: Double,
        mastery: Double,
    ): Double {
        require(current in MIN_DIFFICULTY..MAX_DIFFICULTY) { "难度必须在 1..10" }
        require(grade in 1..4) { "内部评分必须是 1..4" }
        require(hesitation in 0.0..1.0) { "犹豫度必须在 0..1" }
        require(mastery in 0.0..1.0) { "掌握度必须在 0..1" }
        val delta = if (grade == 1) {
            WRONG_DIFFICULTY_DELTA
        } else {
            1.2 * (hesitation - 0.4) - 0.8 * (mastery - 0.5)
        }
        return (current + delta).coerceIn(MIN_DIFFICULTY, MAX_DIFFICULTY)
    }

    /** 稳定性换算成下一次复习的自然日间隔 */
    fun intervalDays(stabilityDays: Double): Long {
        require(stabilityDays > 0.0) { "稳定性必须大于 0" }
        val days = 9.0 * stabilityDays * (1.0 / DESIRED_RECALL - 1.0)
        return days.roundToLong().coerceIn(1L, MAX_STABILITY_DAYS.toLong())
    }

    /**
     * 弱词强化权重，数值越大越该先复习。
     *
     * 三项按「稳定性取倒数、难度归一化、遗忘次数封顶归一化」相加，
     * 稳定性取倒数是必须的：熟词的稳定性可以到数百天，弱词只有一两天，
     * 直接用差值会被难度项与遗忘次数项抹平，弱词反而排不到前面。
     */
    fun weaknessWeight(
        stabilityDays: Double,
        difficulty: Double,
        lapses: Int,
    ): Double {
        require(stabilityDays > 0.0) { "稳定性必须大于 0" }
        require(difficulty in MIN_DIFFICULTY..MAX_DIFFICULTY) { "难度必须在 1..10" }
        require(lapses >= 0) { "遗忘次数不能为负数" }
        val stabilityTerm = WEAK_STABILITY_WEIGHT / stabilityDays
        val difficultyTerm = WEAK_DIFFICULTY_WEIGHT *
            (difficulty - MIN_DIFFICULTY) / (MAX_DIFFICULTY - MIN_DIFFICULTY)
        val lapseTerm = WEAK_LAPSE_WEIGHT *
            lapses.coerceAtMost(WEAK_LAPSE_CAP).toDouble() / WEAK_LAPSE_CAP
        return stabilityTerm + difficultyTerm + lapseTerm
    }

    /** 旧记录没有 stabilityDays 时，由等级估算 */
    fun legacyStabilityDays(level: Int): Double {
        require(level >= 0) { "复习等级不能为负数" }
        val estimate = 2.0.pow(level.toDouble())
        return estimate.coerceIn(MIN_STABILITY_DAYS, MAX_STABILITY_DAYS)
    }

    /** 旧记录没有 difficulty 时，由历史正确率估算 */
    fun legacyDifficulty(totalReviews: Int, correctReviews: Int): Double {
        require(totalReviews >= 0) { "复习次数不能为负数" }
        require(correctReviews in 0..totalReviews) { "正确次数必须在 0..复习次数" }
        val accuracy = (correctReviews + 2.0) / (totalReviews + 4.0)
        return (MIN_DIFFICULTY + (MAX_DIFFICULTY - MIN_DIFFICULTY) * (1.0 - accuracy))
            .coerceIn(MIN_DIFFICULTY, MAX_DIFFICULTY)
    }

    /** 对数耗时的指数滑动平均，样本为 0 时直接取当前值 */
    fun ewmaMean(previousMean: Double, sampleCount: Int, value: Double): Double =
        if (sampleCount <= 0) value else 0.9 * previousMean + 0.1 * value

    /** 与均值同步更新的指数滑动标准差 */
    fun ewmaStd(
        previousStd: Double,
        sampleCount: Int,
        previousMean: Double,
        newMean: Double,
        value: Double,
    ): Double {
        if (sampleCount <= 0) return 0.0
        val previousVariance = previousStd * previousStd
        val deviation = value - newMean
        return sqrt(0.9 * previousVariance + 0.1 * deviation * deviation)
    }

    /** 题型耗时统计：按题型标签各自累计 */
    fun updateModeStats(
        stats: Map<String, ModeStat>,
        label: String,
        logSeconds: Double,
    ): Map<String, ModeStat> {
        require(label.isNotBlank()) { "题型标签不能为空" }
        val previous = stats[label]
        val mean = ewmaMean(previous?.meanLogSeconds ?: 0.0, previous?.sampleCount ?: 0, logSeconds)
        val std = ewmaStd(
            previous?.stdLogSeconds ?: 0.0,
            previous?.sampleCount ?: 0,
            previous?.meanLogSeconds ?: 0.0,
            mean,
            logSeconds,
        )
        return stats + (label to ModeStat(mean, std, (previous?.sampleCount ?: 0) + 1))
    }

    /** 疯狂刷题题源统计：按题源各自累计正确与总次数 */
    fun updateCrazySourceStats(
        stats: Map<String, CorrectStat>,
        source: String,
        correct: Boolean,
    ): Map<String, CorrectStat> {
        require(source.isNotBlank()) { "题源不能为空" }
        val previous = stats[source] ?: CorrectStat(0, 0)
        val updated = CorrectStat(
            correct = previous.correct + if (correct) 1 else 0,
            total = previous.total + 1,
        )
        return stats + (source to updated)
    }
}
