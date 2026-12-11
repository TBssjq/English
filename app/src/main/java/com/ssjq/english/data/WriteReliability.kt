package com.ssjq.english.data

/**
 * 学习时长增量结算器。
 *
 * 对应缺陷：旧实现只在页面销毁（onDispose）时按墙钟差一次性补报学习时长，
 * 进程被强杀 / 崩溃时 onDispose 根本不会执行，不足 20 秒的最后一段直接丢失。
 *
 * 修复后周期任务（秒级）与 ON_PAUSE / ON_STOP / onDispose 都会调用本结算器：
 * 用「计时器累计秒数」减去「已上报水位」得到本次应补报的差值，
 * 只有差值为正才推进水位并返回需要落盘的秒数，保证同一段时间
 * 既不会被多个回调重复上报，也不会因为某个回调没执行而漏报。
 *
 * 纯逻辑、无 Android 依赖，可直接用 JVM 单测覆盖。
 */
class StudySecondsReporter {

    /** 已上报到打卡记录的累计秒数（单调不减） */
    @Volatile
    var reportedSeconds: Int = 0
        private set

    /** 相对当前水位还差多少秒没上报；计时器回退或为负时按 0 处理 */
    fun pendingSeconds(elapsedSeconds: Int): Int =
        (elapsedSeconds.coerceAtLeast(0) - reportedSeconds).coerceAtLeast(0)

    /**
     * 结算一次：返回本次应当补报的秒数，0 表示无需写盘。
     * 只有确实存在未上报时长时才推进水位，避免把未来时间提前记账。
     */
    @Synchronized
    fun consume(elapsedSeconds: Int): Int {
        val pending = pendingSeconds(elapsedSeconds)
        if (pending > 0) {
            reportedSeconds = elapsedSeconds.coerceAtLeast(0)
        }
        return pending
    }

    /** 计时器重建（切词、重新进入）后重置水位，避免沿用上一段的上报进度 */
    @Synchronized
    fun reset() {
        reportedSeconds = 0
    }
}

/**
 * 后台持久线程工厂。
 *
 * 对应缺陷：复习调度写队列用的是 daemon 线程，父线程（主线程）结束时
 * daemon 线程会被直接终结，队列里最后一批写入来不及落盘 —— 表现就是
 * 「刚答完的题下次进来还是新词」。这里统一创建**非 daemon** 线程，
 * 保证进程存活期间排队任务一定会被执行完。
 *
 * 纯 JDK API，可直接用 JVM 单测覆盖（断言 isDaemon == false）。
 */
object DurableWriteThreads {

    /** 队列线程优先级压低一档：写盘不参与 UI 竞争，但必须能跑完 */
    private const val WRITER_PRIORITY = Thread.NORM_PRIORITY - 1

    fun newWriter(name: String, task: Runnable): Thread =
        Thread(task, name).apply {
            isDaemon = false
            priority = WRITER_PRIORITY
        }
}
