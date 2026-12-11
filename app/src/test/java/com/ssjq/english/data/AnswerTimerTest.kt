package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 前台答题计时器的单元测试。
 * 计时器注入可变的假时间源，验证「页面进入后台暂停、回到前台继续累计」的口径，
 * 确保切出应用不会把停留时间算进答题耗时。
 */
class AnswerTimerTest {

    private var now = 1_000L

    private fun timer(): AnswerTimer = AnswerTimer { now }

    @Test
    fun 未开始时耗时为零() {
        val timer = timer()
        assertEquals(0L, timer.elapsedMs())
        assertFalse(timer.isRunning)
    }

    @Test
    fun 运行中耗时为当前片段长度() {
        val timer = timer()
        timer.restart()
        now += 1_200L
        assertEquals(1_200L, timer.elapsedMs())
        assertTrue(timer.isRunning)
    }

    @Test
    fun 暂停后不再累计后台时间() {
        val timer = timer()
        timer.restart()
        now += 800L
        timer.pause()
        // 切到后台停留 30 秒，这段不应计入答题耗时
        now += 30_000L
        assertEquals(800L, timer.elapsedMs())
        assertFalse(timer.isRunning)
    }

    @Test
    fun 恢复后继续累加前台时间() {
        val timer = timer()
        timer.restart()
        now += 800L
        timer.pause()
        now += 30_000L
        timer.resume()
        now += 400L
        assertEquals(1_200L, timer.elapsedMs())
    }

    @Test
    fun 重复暂停与重复恢复不改变累计结果() {
        val timer = timer()
        timer.restart()
        now += 500L
        timer.pause()
        timer.pause()
        now += 10_000L
        timer.resume()
        timer.resume()
        now += 500L
        assertEquals(1_000L, timer.elapsedMs())
    }

    @Test
    fun 重新开始会清零已累计时间() {
        val timer = timer()
        timer.restart()
        now += 5_000L
        timer.pause()
        timer.restart()
        now += 300L
        assertEquals(300L, timer.elapsedMs())
    }

    @Test
    fun 时间源回退时不产生负数耗时() {
        val timer = timer()
        timer.restart()
        now -= 500L
        assertEquals(0L, timer.elapsedMs())
    }

    @Test
    fun 暂停态下重新开始可以继续计时() {
        val timer = timer()
        timer.restart()
        timer.pause()
        timer.resume()
        now += 200L
        assertEquals(200L, timer.elapsedMs())
    }
}
