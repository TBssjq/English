package com.ssjq.english.data

/**
 * 学习节奏匹配：按做题速度与正确率挑选当前最该用的功能。
 *
 * 纯计算逻辑，不依赖 Android 环境，四象限边界在单元测试里逐条验证。
 */
object StudyPaceMatcher {

    /** 本会话平均作答耗时低于该毫秒数视为「快」 */
    const val FAST_THRESHOLD_MS = 3_500L

    /** 正确认识比例达到该值视为「正确率高」 */
    const val HIGH_ACCURACY = 0.6

    /** 会话至少评过分才具备统计意义 */
    const val MIN_GRADED = 1

    /** 词卡学习时按速度与正确率匹配出的功能推荐 */
    data class FeatureMatch(
        val kind: FeatureKind,
        val title: String,
        val message: String,
        val actionLabel: String,
    )

    /** 可匹配的功能类型，对应词卡里已有的学习能力 */
    enum class FeatureKind {
        /** 拓展刷题：掌握牢固时挑战更高难度 */
        CHALLENGE_QUIZ,
        /** 例句语境：闪过易忘时用句子加深记忆痕迹 */
        EXAMPLE_CONTEXT,
        /** 助记提速：会但犹豫时加速提取 */
        MNEMONIC_BOOST,
        /** 重点突破：又慢又不准时助记加辨析一起上 */
        FOCUS_BREAKTHROUGH,
    }

    /**
     * 按平均作答耗时与正确认识比例匹配功能推荐。
     *
     * @param averageDurationMs 本会话平均作答耗时（毫秒）
     * @param accuracy 本会话正确认识比例，取值 0..1
     */
    fun match(averageDurationMs: Long, accuracy: Double): FeatureMatch {
        require(averageDurationMs >= 0L) { "平均作答耗时不能为负数" }
        require(accuracy in 0.0..1.0) { "正确率必须在 0..1" }
        val fast = averageDurationMs < FAST_THRESHOLD_MS
        val strong = accuracy >= HIGH_ACCURACY
        return when {
            fast && strong -> FeatureMatch(
                kind = FeatureKind.CHALLENGE_QUIZ,
                title = "拓展刷题",
                message = "你答得又快又准，这批词掌握得不错，试试更高难度的刷题。",
                actionLabel = "要几道难题",
            )
            fast && !strong -> FeatureMatch(
                kind = FeatureKind.EXAMPLE_CONTEXT,
                title = "例句语境",
                message = "速度不错但正确率还不稳，看几个例句能加深记忆痕迹。",
                actionLabel = "看例句",
            )
            !fast && strong -> FeatureMatch(
                kind = FeatureKind.MNEMONIC_BOOST,
                title = "助记提速",
                message = "你会这个词但有点犹豫，用助记技巧加速回忆。",
                actionLabel = "要助记技巧",
            )
            else -> FeatureMatch(
                kind = FeatureKind.FOCUS_BREAKTHROUGH,
                title = "重点突破",
                message = "这一批需要多花时间，助记加辨析一起用效果更好。",
                actionLabel = "怎么区分易混词",
            )
        }
    }
}
