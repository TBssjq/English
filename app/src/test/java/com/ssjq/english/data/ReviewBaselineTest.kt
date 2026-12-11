package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 个人耗时基线写入闸门的单元测试。
 *
 * 对应缺陷：跳过题与正常作答共用同一个计时器，跳过的停留时间被当成一次真实作答耗时
 * 写进词条 / 题型的 EWMA 基线，把 meanLogSeconds 与 lastDurationMs 永久拉偏。
 * 修复后由 [ReviewAlgorithm.shouldUpdateBaseline] 统一裁决：
 * 1) 只有「有效作答样本」才允许写入；
 * 2) 耗时本身必须落在 [ReviewAlgorithm.MIN_VALID_DURATION_MS, MAX_VALID_DURATION_MS] 内。
 */
class ReviewBaselineTest {

    @Test
    fun 跳过题不写入耗时基线() {
        // 即使耗时落在有效区间内，只要不是有效作答样本就必须拒绝
        assertFalse(ReviewAlgorithm.shouldUpdateBaseline(2_894L, recordSample = false))
        assertFalse(ReviewAlgorithm.shouldUpdateBaseline(959L, recordSample = false))
    }

    @Test
    fun 正常作答且耗时合理时写入基线() {
        assertTrue(ReviewAlgorithm.shouldUpdateBaseline(2_894L, recordSample = true))
        assertTrue(ReviewAlgorithm.shouldUpdateBaseline(ReviewAlgorithm.MIN_VALID_DURATION_MS))
        assertTrue(ReviewAlgorithm.shouldUpdateBaseline(ReviewAlgorithm.MAX_VALID_DURATION_MS))
    }

    @Test
    fun 秒答与超长停留都不写入基线() {
        // 低于下限：自动化点击 / 误触 / 题还没看完就打分
        assertFalse(ReviewAlgorithm.shouldUpdateBaseline(0L))
        assertFalse(ReviewAlgorithm.shouldUpdateBaseline(799L))
        // 高于上限：离题、熄屏、长停留
        assertFalse(ReviewAlgorithm.shouldUpdateBaseline(60_001L))
        assertFalse(ReviewAlgorithm.shouldUpdateBaseline(600_000L))
    }

    @Test
    fun 有效区间为闭区间且与夹取口径一致() {
        assertEquals(
            ReviewAlgorithm.MIN_VALID_DURATION_MS,
            ReviewAlgorithm.clampDuration(100L),
        )
        assertEquals(
            ReviewAlgorithm.MAX_VALID_DURATION_MS,
            ReviewAlgorithm.clampDuration(999_999L),
        )
        assertEquals(3_000L, ReviewAlgorithm.clampDuration(3_000L))

        listOf(0L, 799L, 800L, 1_000L, 60_000L, 60_001L).forEach { duration ->
            assertEquals(
                "isDurationSane 与 shouldUpdateBaseline 口径必须一致：$duration",
                ReviewAlgorithm.isDurationSane(duration),
                ReviewAlgorithm.shouldUpdateBaseline(duration, recordSample = true),
            )
        }
    }
}
