package com.ssjq.english.data

import android.os.SystemClock

/**
 * 前台答题计时器。
 * 页面可见时累计，页面进入后台时暂停，回到前台后继续累计。
 * 时间源可注入，便于单元测试验证暂停与恢复的累加结果。
 */
class AnswerTimer(private val clock: () -> Long = { SystemClock.elapsedRealtime() }) {

    private var segmentStartMs: Long = 0L
    private var accumulatedMs: Long = 0L
    private var running: Boolean = false

    /** 重新开始计时，清零已累计的时间 */
    fun restart() {
        accumulatedMs = 0L
        segmentStartMs = clock()
        running = true
    }

    /** 暂停计时，把当前片段并入累计时间 */
    fun pause() {
        if (!running) return
        accumulatedMs += (clock() - segmentStartMs).coerceAtLeast(0L)
        running = false
    }

    /** 回到前台继续累计 */
    fun resume() {
        if (running) return
        segmentStartMs = clock()
        running = true
    }

    /** 当前累计的前台耗时，单位毫秒 */
    fun elapsedMs(): Long {
        val current = if (running) (clock() - segmentStartMs).coerceAtLeast(0L) else 0L
        return accumulatedMs + current
    }

    val isRunning: Boolean
        get() = running
}
