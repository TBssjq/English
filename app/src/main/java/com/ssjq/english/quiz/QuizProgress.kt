package com.ssjq.english.quiz

/**
 * 断点里保存的「上一题反馈」类型。
 *
 * 只存类型不存完整 UI 状态：正确选项、错选内容都能从重建后的题目还原，
 * 但「这道题刚才被答过」这一事实无法从题目本身推断出来，必须落盘，
 * 否则页面重建 / 进程被杀后恢复会退化成「题目未作答」外观，
 * 用户点选项又被已答集合判成重答，反馈与统计两头都丢。
 */
enum class SavedAnswerKind { CORRECT, ALMOST_CORRECT, WRONG, SKIPPED }

/**
 * 断点恢复相关的纯计算逻辑。
 *
 * 抽成纯函数是为了能在 JVM 单元测试里直接验证「恢复点不回退」「已答题不重复计入」
 * 「恢复轮统计口径一致」，而不需要拉起 Android 环境。
 */
object QuizProgress {

    /**
     * 计算恢复后应停留的题号。
     *
     * @param savedIndex 存档里记录的当前题号
     * @param lastIndex 本轮题目集合的最后一个下标
     * @param answered 已作答题号集合
     * @return 恢复起点。存档题号本身未作答时直接沿用（不回退）；
     *         已作答时向后找第一道未答题；本轮已全部答完则停在最后一题。
     */
    fun resumeIndex(savedIndex: Int, lastIndex: Int, answered: Set<Int>): Int {
        if (lastIndex < 0) return 0
        val base = savedIndex.coerceIn(0, lastIndex)
        if (base !in answered) return base
        return (base..lastIndex).firstOrNull { it !in answered } ?: lastIndex
    }

    /**
     * 旧存档（没有 answered 数组）的已答推导：存档的 index 是「下一题」位置，
     * 因此 index 之前的题都视为已答，避免升级用户重答一遍。
     */
    fun legacyAnswered(savedIndex: Int, size: Int): Set<Int> {
        if (size <= 0) return emptySet()
        return (0 until savedIndex.coerceIn(0, size)).toSet()
    }

    /**
     * 该题本次作答是否需要计入统计与上报。
     *
     * @param alreadyAnswered 该题此前是否已经作答并上报过
     * @return true = 首次作答，正常计数；false = 重答，只给反馈不再计数
     */
    fun shouldReport(alreadyAnswered: Boolean): Boolean = !alreadyAnswered

    /**
     * 作答上报是否需要执行：待上报事件序号大于已消费序号时才需要。
     *
     * @param pendingEpoch 已产生但尚未消费的作答事件序号
     * @param consumedEpoch 已消费到的作答事件序号
     */
    fun shouldReportAnswer(pendingEpoch: Long, consumedEpoch: Long): Boolean =
        pendingEpoch > consumedEpoch

    /** 把作答反馈编码成断点里的短字符串；Idle（未作答）返回空串，不落盘 */
    fun encodeAnswerKind(result: AnswerResult): String = when (result) {
        is AnswerResult.Idle -> ""
        is AnswerResult.Correct -> "correct"
        is AnswerResult.AlmostCorrect -> "almost"
        is AnswerResult.Wrong -> "wrong"
        is AnswerResult.Skipped -> "skipped"
    }

    /** 解码断点里的反馈类型；空串或未知值返回 null，调用方按「无反馈」处理 */
    fun decodeAnswerKind(raw: String?): SavedAnswerKind? = when (raw?.trim()?.lowercase()) {
        "correct" -> SavedAnswerKind.CORRECT
        "almost" -> SavedAnswerKind.ALMOST_CORRECT
        "wrong" -> SavedAnswerKind.WRONG
        "skipped" -> SavedAnswerKind.SKIPPED
        else -> null
    }

    /**
     * 恢复时是否要把上一题的反馈卡一并恢复。
     *
     * 触发条件（实测稳定复现）：答完最后一题但还没点「下一题」时页面重建。
     * 此时存档题号就是恢复点、该题已在已答集合里、且存档记录了反馈类型 ——
     * 三者同时成立才恢复反馈卡，让它能继续点「下一题」进入结果页。
     */
    fun shouldRestoreFeedback(
        savedIndex: Int,
        resumeIndex: Int,
        answered: Boolean,
        hasSavedKind: Boolean,
    ): Boolean = answered && hasSavedKind && savedIndex.coerceAtLeast(0) == resumeIndex

    /**
     * 恢复点落在已答题上、但存档没记录反馈类型（旧版本存档）时，
     * 是否把该题重新开放作答。
     *
     * 这类存档恢复后 UI 是「题目未作答」外观，若仍把题号留在已答集合里，
     * 用户作答会被静默丢弃：界面显示答对，FSRS 零写入、本轮统计也不加。
     * 重新开放后这一次作答会正常计数并上报，宁可多记一次也不能静默吞掉。
     */
    fun shouldReopenAnswered(
        savedIndex: Int,
        resumeIndex: Int,
        answered: Boolean,
        hasSavedKind: Boolean,
    ): Boolean = answered && !hasSavedKind && savedIndex.coerceAtLeast(0) == resumeIndex

    /**
     * 各模式答对数校正：不能为负，也不能超过该模式的题数。
     * 恢复轮的模式分母由本次重建的题目决定，与存档里的答对数可能对不上。
     */
    fun normalizeModeCorrect(
        raw: Map<String, Int>,
        totals: Map<String, Int>,
    ): Map<String, Int> = totals.mapValues { (mode, total) ->
        (raw[mode] ?: 0).coerceIn(0, total.coerceAtLeast(0))
    }

    /**
     * 聚合答对数统一取「各模式答对数之和」。
     *
     * 结果页同时展示「答对 X / Y」与「各模式表现」，两者必须同源同口径。
     * 恢复轮曾出现聚合答对 4 而各模式全 0 的分裂：聚合值来自存档字段、
     * 模式明细却只恢复了分母。以模式之和为准即可让两个数字永远一致。
     *
     * 旧存档没有 modeCorrect 字段（明细全为 0）时退回存档里的聚合值，
     * 不能因为「模式之和为 0」就把历史答对数抹平；两种来源都夹到 0..total，
     * 避免出现「答对 5 / 4」这种越界显示。
     */
    fun consistentCorrectCount(
        modeCorrect: Map<String, Int>,
        fallback: Int,
        total: Int,
    ): Int {
        val limit = total.coerceAtLeast(0)
        val hasModeDetail = modeCorrect.isNotEmpty()
        val candidate = if (hasModeDetail) modeCorrect.values.sum() else fallback
        return candidate.coerceIn(0, limit)
    }

    /**
     * 断点题量是否与当前选择兼容。
     *
     * 正常存档的 requestedCount 就是用户选择题量；旧版本恢复后会把截断后的
     * 实际题数写回 requestedCount，此时只要它同时等于存档题数且不超过当前可用题数，
     * 仍应接受这次恢复。
     */
    fun acceptsRequestedCount(
        savedRequested: Int,
        savedCount: Int,
        selectedCount: Int,
        effectiveCount: Int,
    ): Boolean = savedRequested == selectedCount ||
        (savedRequested == savedCount && savedRequested <= effectiveCount)

    /**
     * 题量弹窗的默认题量。
     *
     * 有断点时必须以断点题量为默认值：实测断点在 10 题、弹窗却默认 20 题，
     * 用户直接点「开始刷题」就会用 20 题开一轮全新题目，等于把原断点作废。
     * 没有断点或断点题量不在候选里时，保留当前选择（仍不在候选则取第一项）。
     */
    fun defaultQuestionCount(options: List<Int>, current: Int, savedCount: Int): Int {
        if (savedCount > 0 && savedCount in options) return savedCount
        if (current in options) return current
        return options.firstOrNull() ?: current
    }
}

/**
 * 一次性上报闸门。
 *
 * UI 侧的 `LaunchedEffect` 在「页面重建」和「状态缓存复用」两种情况下都会重新触发，
 * 而它的 key（answerResult / currentIndex / reportAnswered）此时已经不是初始值，
 * 于是同一道题的作答会被重复上报。Compose 侧的 remember 无法跨 composition 存活，
 * 因此把「本次作答是否已上报」记在状态对象内部，由闸门原子取走许可，
 * 第二次调用必然返回 null / false。
 *
 * 两段式（peek + commit）：先取序号做校验与写盘，写盘成功后再提交消费。
 * 旧实现先消费再执行副作用，一旦前置校验不通过（例如词库名为空）或写盘被取消，
 * 许可已经用掉、数据却没写进去，这道题的上报就永久丢失且无法重试。
 */
class ReportGate {

    private var pendingEpoch: Long = 0L
    private var consumedEpoch: Long = 0L

    /** 产生一次待上报事件（真正作答时调用） */
    fun markPending() {
        pendingEpoch += 1
    }

    /** 当前待上报事件的序号；没有待上报事件时返回 null（不消费） */
    fun peekPending(): Long? =
        if (QuizProgress.shouldReportAnswer(pendingEpoch, consumedEpoch)) pendingEpoch else null

    /**
     * 提交消费：副作用写盘成功后调用。
     * 只允许向前推进，重复提交同一序号是幂等的。
     */
    fun commit(epoch: Long) {
        if (epoch > consumedEpoch) consumedEpoch = epoch
    }

    /** 取走许可并立即消费，仅用于无需前置校验的场景 */
    fun tryConsume(): Boolean {
        val epoch = peekPending() ?: return false
        commit(epoch)
        return true
    }

    /** 是否还有未消费的待上报事件，仅供测试断言 */
    fun hasPending(): Boolean = QuizProgress.shouldReportAnswer(pendingEpoch, consumedEpoch)
}
