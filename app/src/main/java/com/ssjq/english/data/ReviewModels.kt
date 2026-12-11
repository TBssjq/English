package com.ssjq.english.data

/** 答题来源 */
enum class AnswerSource {
    STUDY,
    REVIEW,
    QUIZ,
    CRAZY_QUIZ,
}

/** 一次答题的采集字段，只在内存中传递，不单独建表 */
data class AnswerEvent(
    val dbName: String,
    val wordId: String,
    val correct: Boolean,
    val durationMs: Long,
    val source: AnswerSource,
    val quizMode: String? = null,
    val crazySource: String? = null,
    val sourceKey: String? = null,
    val fuzzyHint: Boolean = false,
    val answeredAtMillis: Long = 0L,
)

/** 单词级复习状态，保存在 review_schedule.states */
data class ReviewState(
    val dbName: String,
    val wordId: String,
    val level: Int,
    val stabilityDays: Double,
    val difficulty: Double,
    val nextReviewDate: String,
    val lastReviewedDate: String?,
    val totalReviews: Int,
    val correctReviews: Int,
    val lapses: Int,
    val meanLogSeconds: Double,
    val lastDurationMs: Long,
    val lastQuizMode: String?,
    val lastCrazySource: String?,
    val lastSourceKey: String?,
)

/** 单个题型的耗时统计 */
data class ModeStat(
    val meanLogSeconds: Double,
    val stdLogSeconds: Double,
    val sampleCount: Int,
)

/** 单个疯狂刷题题源的答题统计 */
data class CorrectStat(
    val correct: Int,
    val total: Int,
)

/** 用户级统计，保存在 review_schedule.profile */
data class ReviewProfile(
    val meanLogSeconds: Double = ReviewAlgorithm.coldStartLogSeconds(),
    val stdLogSeconds: Double = ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS,
    val sampleCount: Int = 0,
    val modeStats: Map<String, ModeStat> = emptyMap(),
    val crazySourceStats: Map<String, CorrectStat> = emptyMap(),
)
