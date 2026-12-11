package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 错题本「累计答对 5 次才可移出」的口径单测。
 *
 * 重点覆盖三个容易出错的地方：
 * 1. 旧数据没有计数（null）不能被当成「已达标」直接放行；
 * 2. 恰好第 5 次答对才移出，第 4 次必须拦住；
 * 3. 计数到阈值后再答对不溢出，remaining / 文案不能出现负数。
 */
class WrongBookPolicyTest {

    @Test
    fun 阈值固定为五次() {
        assertEquals(5, WrongBookPolicy.CLEAR_THRESHOLD)
    }

    @Test
    fun 缺省与非法计数统一规范到零() {
        assertEquals(0, WrongBookPolicy.normalize(null))
        assertEquals(0, WrongBookPolicy.normalize(-3))
        assertEquals(3, WrongBookPolicy.normalize(3))
        // 超过阈值的脏数据截断到阈值
        assertEquals(5, WrongBookPolicy.normalize(9))
    }

    @Test
    fun 旧数据没有计数时不能直接移出() {
        assertFalse(WrongBookPolicy.shouldClear(null))
        assertEquals(5, WrongBookPolicy.remaining(null))
    }

    @Test
    fun 答对四次仍不可移出() {
        var count: Int? = null
        repeat(4) { count = WrongBookPolicy.afterCorrect(count) }
        assertEquals(4, count)
        assertFalse("第 4 次答对后仍不能移出", WrongBookPolicy.shouldClear(count))
        assertEquals(1, WrongBookPolicy.remaining(count))
    }

    @Test
    fun 恰好答对五次允许移出() {
        var count: Int? = null
        repeat(5) { count = WrongBookPolicy.afterCorrect(count) }
        assertEquals(5, count)
        assertTrue("第 5 次答对后应可移出", WrongBookPolicy.shouldClear(count))
        assertEquals(0, WrongBookPolicy.remaining(count))
    }

    @Test
    fun 超过阈值不溢出() {
        var count: Int? = null
        repeat(8) { count = WrongBookPolicy.afterCorrect(count) }
        assertEquals(5, count)
        assertEquals(0, WrongBookPolicy.remaining(count))
    }

    @Test
    fun 进度文案随次数变化() {
        assertEquals("已答对 0/5，还需 5 次", WrongBookPolicy.progressText(null))
        assertEquals("已答对 3/5，还需 2 次", WrongBookPolicy.progressText(3))
        assertEquals("已答对 5/5，可移出", WrongBookPolicy.progressText(5))
        // 脏数据也不会出现负数
        assertEquals("已答对 5/5，可移出", WrongBookPolicy.progressText(12))
        assertEquals("已答对 0/5，还需 5 次", WrongBookPolicy.progressText(-1))
    }
}
