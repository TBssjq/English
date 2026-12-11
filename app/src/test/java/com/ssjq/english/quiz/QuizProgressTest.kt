package com.ssjq.english.quiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 断点恢复纯逻辑的单元测试。
 * 对应 MuMu 现场问题：疯狂刷题恢复点固定回退一题、已上报题被重复计入。
 */
class QuizProgressTest {

    // ------------------------------------------------------------ 恢复点不回退

    @Test
    fun 存档题号未作答时不回退() {
        // 第 3 题（下标 2）已作答后退出，下次应停在第 4 题（下标 3），不能再回到第 3 题
        assertEquals(3, QuizProgress.resumeIndex(savedIndex = 3, lastIndex = 9, answered = setOf(0, 1, 2)))
    }

    @Test
    fun 存档题号落在已答题上时向后找第一道未答题() {
        assertEquals(2, QuizProgress.resumeIndex(savedIndex = 1, lastIndex = 9, answered = setOf(0, 1)))
    }

    @Test
    fun 本轮全部答完时停在最后一题且不越界() {
        assertEquals(9, QuizProgress.resumeIndex(savedIndex = 10, lastIndex = 9, answered = (0..9).toSet()))
        assertEquals(9, QuizProgress.resumeIndex(savedIndex = 99, lastIndex = 9, answered = emptySet()))
    }

    @Test
    fun 题号为负或题目为空时给出安全值() {
        // 负数先收敛到 0；0 已作答则顺延到下一道未答题
        assertEquals(1, QuizProgress.resumeIndex(savedIndex = -5, lastIndex = 9, answered = setOf(0)))
        assertEquals(0, QuizProgress.resumeIndex(savedIndex = 3, lastIndex = -1, answered = emptySet()))
    }

    // ------------------------------------------------------------ 旧存档兼容

    @Test
    fun 旧存档按下一题位置推导已答题() {
        assertEquals(setOf(0, 1, 2), QuizProgress.legacyAnswered(savedIndex = 3, size = 10))
    }

    @Test
    fun 旧存档位置越界时被收敛() {
        assertEquals((0..9).toSet(), QuizProgress.legacyAnswered(savedIndex = 50, size = 10))
        assertEquals(emptySet<Int>(), QuizProgress.legacyAnswered(savedIndex = -3, size = 10))
        assertEquals(emptySet<Int>(), QuizProgress.legacyAnswered(savedIndex = 3, size = 0))
    }

    // ------------------------------------------------------------ 重复作答不计数

    @Test
    fun 首次作答需要计数而重答不计数() {
        assertTrue(QuizProgress.shouldReport(alreadyAnswered = false))
        assertFalse(QuizProgress.shouldReport(alreadyAnswered = true))
    }

    // ------------------------------------------------------------ 缓存复用后的恢复点

    @Test
    fun 缓存复用后从已答题前进到下一道未答题() {
        // 答完第 1~3 题（下标 0..2）就离开测验页，再进入时复用了同一个 QuizState：
        // 恢复点必须是第 4 题（下标 3），不能停在刚答完的第 3 题上
        assertEquals(3, QuizProgress.resumeIndex(savedIndex = 2, lastIndex = 9, answered = setOf(0, 1, 2)))
        // 连续复用时继续顺延，不会来回抖动
        assertEquals(4, QuizProgress.resumeIndex(savedIndex = 3, lastIndex = 9, answered = setOf(0, 1, 2, 3)))
    }

    @Test
    fun 缓存复用且全部答完时停在最后一题() {
        // 已全部作答：resumeIndex 收敛到 lastIndex，界面不清空但也不会越界
        assertEquals(9, QuizProgress.resumeIndex(savedIndex = 9, lastIndex = 9, answered = (0..9).toSet()))
    }

    // ------------------------------------------------------------ 上报闸门

    @Test
    fun 作答上报闸门对同一题只放行一次() {
        val gate = ReportGate()
        gate.markPending()
        assertTrue(gate.tryConsume())
        // 页面重建 / 状态缓存复用导致 Effect 重跑：第二次必须被拦下
        assertFalse(gate.tryConsume())
        assertFalse(gate.tryConsume())
        assertFalse(gate.hasPending())
    }

    @Test
    fun 上报闸门对每次新作答各放行一次() {
        val gate = ReportGate()
        assertFalse(gate.tryConsume()) // 尚未作答时不允许上报
        gate.markPending()
        assertTrue(gate.tryConsume())
        gate.markPending()
        assertTrue(gate.tryConsume())
        assertFalse(gate.tryConsume())
    }

    @Test
    fun 上报闸门序号比较纯逻辑() {
        assertFalse(QuizProgress.shouldReportAnswer(pendingEpoch = 0, consumedEpoch = 0))
        assertTrue(QuizProgress.shouldReportAnswer(pendingEpoch = 1, consumedEpoch = 0))
        assertFalse(QuizProgress.shouldReportAnswer(pendingEpoch = 1, consumedEpoch = 1))
    }

    // ------------------------------------------------------------ 两段式闸门

    @Test
    fun 两段式闸门先校验后提交且失败可重试() {
        val gate = ReportGate()
        gate.markPending()
        val epoch = gate.peekPending()
        assertEquals(1L, epoch)
        // 前置校验失败 / 写盘抛错：没有 commit，许可仍在
        assertEquals(1L, gate.peekPending())
        assertTrue(gate.hasPending())
        gate.commit(epoch!!)
        assertEquals(null, gate.peekPending())
        // 重复提交同一序号是幂等的
        gate.commit(epoch)
        assertEquals(null, gate.peekPending())
    }

    @Test
    fun 两段式闸门不因旧序号提交而吞掉新作答() {
        val gate = ReportGate()
        gate.markPending()
        val first = gate.peekPending()!!
        gate.commit(first)
        gate.markPending()
        // 旧序号晚到的 commit 不能把新事件一起消费掉
        gate.commit(first)
        assertEquals(2L, gate.peekPending())
    }

    // ------------------------------------------------------------ 末题反馈恢复

    @Test
    fun 末题已答且存档带反馈类型时恢复反馈卡() {
        // 答完最后一题但未点「下一题」时页面重建：题号就是恢复点，反馈必须留着
        assertTrue(
            QuizProgress.shouldRestoreFeedback(
                savedIndex = 19,
                resumeIndex = 19,
                answered = true,
                hasSavedKind = true,
            ),
        )
        // 恢复点被顺延到别的题（说明最后一题之后还有未答题）时不恢复
        assertFalse(
            QuizProgress.shouldRestoreFeedback(
                savedIndex = 5,
                resumeIndex = 6,
                answered = true,
                hasSavedKind = true,
            ),
        )
        assertFalse(
            QuizProgress.shouldRestoreFeedback(
                savedIndex = 19,
                resumeIndex = 19,
                answered = false,
                hasSavedKind = true,
            ),
        )
        assertFalse(
            QuizProgress.shouldRestoreFeedback(
                savedIndex = 19,
                resumeIndex = 19,
                answered = true,
                hasSavedKind = false,
            ),
        )
    }

    @Test
    fun 旧存档缺反馈类型时重开该题避免作答被吞() {
        assertTrue(
            QuizProgress.shouldReopenAnswered(
                savedIndex = 3,
                resumeIndex = 3,
                answered = true,
                hasSavedKind = false,
            ),
        )
        assertFalse(
            QuizProgress.shouldReopenAnswered(
                savedIndex = 3,
                resumeIndex = 3,
                answered = true,
                hasSavedKind = true,
            ),
        )
        assertFalse(
            QuizProgress.shouldReopenAnswered(
                savedIndex = 3,
                resumeIndex = 4,
                answered = true,
                hasSavedKind = false,
            ),
        )
    }

    // ------------------------------------------------------------ 反馈类型编解码

    @Test
    fun 反馈类型编解码可往返() {
        assertEquals("correct", QuizProgress.encodeAnswerKind(AnswerResult.Correct))
        assertEquals("almost", QuizProgress.encodeAnswerKind(AnswerResult.AlmostCorrect("差一个字母")))
        assertEquals("", QuizProgress.encodeAnswerKind(AnswerResult.Idle))
        assertEquals(SavedAnswerKind.CORRECT, QuizProgress.decodeAnswerKind("correct"))
        assertEquals(SavedAnswerKind.ALMOST_CORRECT, QuizProgress.decodeAnswerKind(" ALMOST "))
        assertEquals(SavedAnswerKind.SKIPPED, QuizProgress.decodeAnswerKind("skipped"))
        assertEquals(null, QuizProgress.decodeAnswerKind(""))
        assertEquals(null, QuizProgress.decodeAnswerKind(null))
        assertEquals(null, QuizProgress.decodeAnswerKind("unknown"))
    }

    // ------------------------------------------------------------ 模式统计口径

    @Test
    fun 模式答对数被夹在题数范围内() {
        val totals = mapOf("英选中" to 5, "拼写测试" to 3, "未出现的模式" to 4)
        val normalized = QuizProgress.normalizeModeCorrect(
            mapOf("英选中" to 9, "拼写测试" to -2, "未出现的模式" to 4, "多余模式" to 7),
            totals,
        )
        // 超过题数的被夹到题数上限，负数归零，多余模式被丢弃
        assertEquals(mapOf("英选中" to 5, "拼写测试" to 0, "未出现的模式" to 4), normalized)
    }

    @Test
    fun 聚合答对数与各模式之和保持一致() {
        // 恢复轮出现「答对 4 / 20」而各模式全 0：明细存在时以明细之和为准
        assertEquals(
            0,
            QuizProgress.consistentCorrectCount(
                mapOf("英选中" to 0, "拼写测试" to 0),
                fallback = 4,
                total = 20,
            ),
        )
        assertEquals(
            4,
            QuizProgress.consistentCorrectCount(
                mapOf("英选中" to 3, "拼写测试" to 1),
                fallback = 0,
                total = 20,
            ),
        )
        // 明细缺失（旧存档）时退回聚合值，不能抹平成 0
        assertEquals(7, QuizProgress.consistentCorrectCount(emptyMap(), fallback = 7, total = 20))
        // 两种来源都夹在本轮题数内，避免「答对 25 / 20」
        assertEquals(20, QuizProgress.consistentCorrectCount(emptyMap(), fallback = 25, total = 20))
        assertEquals(
            20,
            QuizProgress.consistentCorrectCount(
                mapOf("英选中" to 12, "拼写测试" to 12),
                fallback = 0,
                total = 20,
            ),
        )
        assertEquals(0, QuizProgress.consistentCorrectCount(emptyMap(), fallback = 3, total = 0))
    }

    // ------------------------------------------------------------ 断点弹窗默认题量

    @Test
    fun 断点题量弹窗默认值与断点实际题量一致() {
        val options = listOf(10, 20, 30, 50, 100)
        // 断点在 10 题：即使当前选择是 20，也必须以 10 为默认值
        assertEquals(10, QuizProgress.defaultQuestionCount(options, current = 20, savedCount = 10))
        assertEquals(50, QuizProgress.defaultQuestionCount(options, current = 20, savedCount = 50))
    }

    @Test
    fun 无断点或断点题量不在候选时保留当前选择() {
        val options = listOf(10, 20, 30, 50, 100)
        assertEquals(20, QuizProgress.defaultQuestionCount(options, current = 20, savedCount = 0))
        // 断点题量不在候选里（存档被外部改写）：仍用当前选择，不能把题量改坏
        assertEquals(30, QuizProgress.defaultQuestionCount(options, current = 30, savedCount = 77))
        // 当前选择也非法时退回第一项
        assertEquals(10, QuizProgress.defaultQuestionCount(options, current = 0, savedCount = -1))
    }

    // ------------------------------------------------------------ 断点题量兼容

    @Test
    fun 正常存档按用户选择题量恢复() {
        assertTrue(
            QuizProgress.acceptsRequestedCount(
                savedRequested = 20,
                savedCount = 14,
                selectedCount = 20,
                effectiveCount = 14,
            ),
        )
    }

    @Test
    fun 旧存档把截断题数写回时仍可恢复() {
        // 旧版本恢复后把 requestedCount 写成了实际题数 14，存档题数也是 14；
        // 当前可用题数仍够 20，也要接受这次恢复
        assertTrue(
            QuizProgress.acceptsRequestedCount(
                savedRequested = 14,
                savedCount = 14,
                selectedCount = 20,
                effectiveCount = 20,
            ),
        )
        // 词组模式可用题数更少时同样成立
        assertTrue(
            QuizProgress.acceptsRequestedCount(
                savedRequested = 8,
                savedCount = 8,
                selectedCount = 20,
                effectiveCount = 20,
            ),
        )
    }

    @Test
    fun 用户改过题量后旧断点被拒绝() {
        assertFalse(
            QuizProgress.acceptsRequestedCount(
                savedRequested = 14,
                savedCount = 14,
                selectedCount = 10,
                effectiveCount = 10,
            ),
        )
        assertFalse(
            QuizProgress.acceptsRequestedCount(
                savedRequested = 20,
                savedCount = 14,
                selectedCount = 30,
                effectiveCount = 30,
            ),
        )
    }
}
