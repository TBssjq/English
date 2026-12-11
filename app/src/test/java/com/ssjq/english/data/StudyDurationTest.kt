package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 学习时长秒级补报口径的单元测试。
 *
 * 对应缺陷：收尾补报旧实现把 30~59 秒向上取整成 1 分钟，
 * 反复进出词卡会凭空刷出大量时长。修复后由 [StudyDuration] 保留秒级余数，
 * 满 60 秒才进位到分钟。
 */
class StudyDurationTest {

    @Test
    fun 毫秒换算秒四舍五入且负值归零() {
        assertEquals(0, StudyDuration.toSeconds(0L))
        assertEquals(0, StudyDuration.toSeconds(499L))
        assertEquals(1, StudyDuration.toSeconds(500L))
        assertEquals(1, StudyDuration.toSeconds(999L))
        assertEquals(1, StudyDuration.toSeconds(1_000L))
        assertEquals(2, StudyDuration.toSeconds(1_500L))
        assertEquals(30, StudyDuration.toSeconds(29_600L))
        assertEquals(0, StudyDuration.toSeconds(-5_000L))
    }

    @Test
    fun 秒数拆分为分钟与余数() {
        assertEquals(0 to 59, StudyDuration.splitSeconds(59))
        assertEquals(1 to 0, StudyDuration.splitSeconds(60))
        assertEquals(2 to 30, StudyDuration.splitSeconds(150))
        assertEquals(0 to 0, StudyDuration.splitSeconds(0))
        assertEquals(0 to 0, StudyDuration.splitSeconds(-10))
    }

    @Test
    fun 不足一分钟不再向上取整为整分钟() {
        // 旧实现：30 秒 → 1 分钟，30 秒被虚增 100%
        val (carry, remainder) = StudyDuration.splitSeconds(30)
        assertEquals(0, carry)
        assertEquals(30, remainder)
    }

    @Test
    fun 余数累加满六十秒才进位() {
        // 两次 30 秒的进出词卡：各不虚增，合计正确进位 1 分钟
        var total = 0
        var minutes = 0
        listOf(30, 30).forEach { delta ->
            total += delta
            val (carry, rest) = StudyDuration.splitSeconds(total)
            minutes = carry
            total = rest
        }
        assertEquals(1, minutes)
        assertEquals(0, total)
    }

    @Test
    fun 余数规范化落在零到五十九() {
        assertEquals(0, StudyDuration.normalizeRemainder(-3))
        assertEquals(0, StudyDuration.normalizeRemainder(0))
        assertEquals(59, StudyDuration.normalizeRemainder(59))
        assertEquals(59, StudyDuration.normalizeRemainder(60))
        assertEquals(59, StudyDuration.normalizeRemainder(9_999))
    }
}
