package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 持久化可靠性修复的 JVM 单测：
 * ① 学习时长增量结算器（秒级落盘、不重不漏）；
 * ② 复习调度写线程必须是非 daemon（避免进程结束时丢最后一次写入）。
 */
class WriteReliabilityTest {

    private fun ms(seconds: Int) = seconds * 1000L

    // ---------- StudySecondsReporter ----------

    @Test
    fun `首次结算返回全部累计秒数`() {
        val reporter = StudySecondsReporter()
        assertEquals(7, reporter.consume(StudyDuration.toSeconds(ms(7))))
        assertEquals(7, reporter.reportedSeconds)
    }

    @Test
    fun `同一时间点重复结算不重复上报`() {
        val reporter = StudySecondsReporter()
        assertEquals(5, reporter.consume(5))
        // 周期任务与 ON_PAUSE 都可能落在同一秒，第二次必须返回 0
        assertEquals(0, reporter.consume(5))
        assertEquals(0, reporter.consume(5))
        assertEquals(5, reporter.reportedSeconds)
    }

    @Test
    fun `按五秒周期增量结算只返回新增秒数`() {
        val reporter = StudySecondsReporter()
        // 模拟 5 秒一落地：0→5→10→15，每次只报新增的 5 秒
        val reported = (5..15 step 5).map { elapsed -> reporter.consume(elapsed) }
        assertEquals(listOf(5, 5, 5), reported)
        assertEquals(15, reporter.reportedSeconds)
    }

    @Test
    fun `多次结算的补报总和等于计时器最终秒数`() {
        val reporter = StudySecondsReporter()
        // 一次 4 分钟学习：每 5 秒结算一次，末尾不足 5 秒的余数也在退出时结算
        var total = 0
        for (elapsed in 5..240 step 5) total += reporter.consume(elapsed)
        total += reporter.consume(243)
        assertEquals(243, total)
        assertEquals(243, reporter.reportedSeconds)
    }

    @Test
    fun `计时器回退或负数不产生负补报`() {
        val reporter = StudySecondsReporter()
        assertEquals(20, reporter.consume(20))
        // 重新计时/时钟回退后当前秒数变小，不能把已上报时长冲成负数
        assertEquals(0, reporter.consume(3))
        assertEquals(0, reporter.consume(-5))
        assertEquals(20, reporter.reportedSeconds)
        // 水位没被拉低，继续前进时只补差额
        assertEquals(10, reporter.consume(30))
    }

    @Test
    fun `pendingSeconds 只读不推进水位`() {
        val reporter = StudySecondsReporter()
        assertEquals(12, reporter.pendingSeconds(12))
        assertEquals(12, reporter.pendingSeconds(12))
        assertEquals(0, reporter.reportedSeconds)
    }

    @Test
    fun `reset 后重新从零开始计数`() {
        val reporter = StudySecondsReporter()
        reporter.consume(30)
        reporter.reset()
        assertEquals(0, reporter.reportedSeconds)
        assertEquals(4, reporter.consume(4))
    }

    @Test
    fun `多线程回调下补报总和不超过最终秒数`() {
        val reporter = StudySecondsReporter()
        val threads = 16
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val total = java.util.concurrent.atomic.AtomicInteger(0)
        // 周期任务、ON_PAUSE、onDispose 可能并发结算，必须保证不重复记账
        repeat(threads) { index ->
            Thread {
                start.await()
                var i = index + 1
                while (i <= 100) {
                    total.addAndGet(reporter.consume(i))
                    i += threads
                }
                done.countDown()
            }.start()
        }
        start.countDown()
        assertTrue("结算线程未按时结束", done.await(10, TimeUnit.SECONDS))
        assertEquals(100, total.get())
        assertEquals(100, reporter.reportedSeconds)
    }

    // ---------- DurableWriteThreads ----------

    @Test
    fun `写线程必须是非 daemon 线程`() {
        val thread = DurableWriteThreads.newWriter("review-schedule-writer") { }
        assertNotNull(thread)
        // daemon 线程不会阻止进程退出，队列里最后一次写入会被直接丢掉
        assertFalse("复习调度写线程不能是 daemon 线程", thread.isDaemon)
        assertEquals("review-schedule-writer", thread.name)
    }

    @Test
    fun `写线程优先级不高于主线程默认优先级`() {
        val thread = DurableWriteThreads.newWriter("review-schedule-flush") { }
        assertTrue(thread.priority in Thread.MIN_PRIORITY..Thread.NORM_PRIORITY)
        assertFalse(thread.isDaemon)
    }

    @Test
    fun `非 daemon 线程提交的任务会正常执行`() {
        val executed = CountDownLatch(1)
        val thread = DurableWriteThreads.newWriter("review-schedule-test") { executed.countDown() }
        thread.start()
        assertTrue("排队任务未被执行", executed.await(10, TimeUnit.SECONDS))
    }
}
