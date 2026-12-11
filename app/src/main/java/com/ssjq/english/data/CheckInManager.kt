package com.ssjq.english.data

import android.content.Context
import androidx.core.content.edit
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 单日打卡记录。
 * @param date 日期键（yyyy-MM-dd），全应用唯一
 * @param studyMinutes 学习时长（分钟）
 * @param studyRemainderSeconds 学习时长的秒级余数（0..59），不足 1 分钟的部分不再丢弃也不再向上取整
 * @param wordsLearned 学习过的单词数（翻过的卡片）
 * @param wordsMastered 标记为「认识」的单词数
 * @param quizCorrect 测验答对题数
 * @param quizTotal 测验答题总题数（含答错与跳过）
 * @param quizSessions 当日完成的刷题轮数（一轮 = 一次答完整套题）
 * @param checkedAt 首次打卡时间戳
 * @param updatedAt 最后更新时间戳
 */
data class CheckInRecord(
    val date: String,
    val studyMinutes: Int = 0,
    val studyRemainderSeconds: Int = 0,
    val wordsLearned: Int = 0,
    val wordsMastered: Int = 0,
    val quizCorrect: Int = 0,
    val quizTotal: Int = 0,
    val quizSessions: Int = 0,
    val checkedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * 学习时长累加的纯逻辑。
 *
 * 旧实现只按整分钟补报，且收尾时把 30 秒以上的余数向上取整成 1 分钟。
 * 结果是：反复进出词卡（每次停留 30~59 秒）每进一次就白送 1 分钟，
 * 实测一天能凭空多出十几分钟；反过来 29 秒就完全丢弃。
 *
 * 现在落盘时保留秒级余数（[CheckInRecord.studyRemainderSeconds]），
 * 满 60 秒才进位成 1 分钟，毫秒按四舍五入折算成秒，既不虚高也不丢时长。
 * 旧记录缺该字段时按 0 处理，历史数据照常可读。
 */
object StudyDuration {

    const val SECONDS_PER_MINUTE = 60
    const val MILLIS_PER_MINUTE = 60_000L

    /** 毫秒 → 秒（四舍五入）；负值按 0 处理，避免计时器异常造成负时长 */
    fun toSeconds(elapsedMs: Long): Int =
        ((elapsedMs.coerceAtLeast(0L) + 500L) / 1000L).toInt()

    /**
     * 秒数拆成「可进位分钟 + 剩余秒数」。
     * 例：150 秒 → 2 分钟 + 30 秒；59 秒 → 0 分钟 + 59 秒。
     */
    fun splitSeconds(totalSeconds: Int): Pair<Int, Int> {
        val safe = totalSeconds.coerceAtLeast(0)
        return safe / SECONDS_PER_MINUTE to safe % SECONDS_PER_MINUTE
    }

    /** 把秒级余数规范化到 0..59，防止脏数据把余数写成整分钟 */
    fun normalizeRemainder(seconds: Int): Int = seconds.coerceIn(0, SECONDS_PER_MINUTE - 1)
}

/**
 * 打卡汇总统计。
 */
data class CheckInStats(
    val todayRecord: CheckInRecord?,
    val isCheckedInToday: Boolean,
    val currentStreak: Int,
    val longestStreak: Int,
    val totalDays: Int,
    val totalMinutes: Int,
    val totalWordsLearned: Int,
    val totalWordsMastered: Int,
    val totalQuizCorrect: Int,
    val totalQuizTotal: Int,
    val totalQuizSessions: Int,
)

/**
 * 打卡系统：每日学习记录 + 连续天数 + 累计统计。
 * 单例 + SharedPreferences，通过 [init] 初始化。
 *
 * 设计要点：
 * - 自动打卡：学习/测验时调用 [accumulate]，自动累加当天数据，无需手动点击
 * - 连续天数：根据相邻日期计算，断签后归零
 * - 跨天容错：以本地日期（yyyy-MM-dd）为唯一键
 */
object CheckInManager {

    private const val PREF_NAME = "check_in"
    private const val KEY_RECORDS = "check_in_records"

    /** 保留的最近记录天数上限：防止 SP 里的 JSON 随使用年限线性膨胀 */
    private const val MAX_RECORDS = 400

    /** 空统计：供 UI 在首次加载前展示，避免主线程解析 SP 里的 JSON 卡顿 */
    val EmptyStats: CheckInStats = CheckInStats(
        todayRecord = null,
        isCheckedInToday = false,
        currentStreak = 0,
        longestStreak = 0,
        totalDays = 0,
        totalMinutes = 0,
        totalWordsLearned = 0,
        totalWordsMastered = 0,
        totalQuizCorrect = 0,
        totalQuizTotal = 0,
        totalQuizSessions = 0,
    )

    @Volatile
    private var appContext: Context? = null

    /**
     * 日期键格式（yyyy-MM-dd）。
     * 旧实现共享一个 `SimpleDateFormat` —— 它是**可变且非线程安全**的，
     * 打卡累加常在 IO 线程被并发调用，会产生错乱日期甚至抛异常，
     * 一旦写进脏日期键，连续天数与历史记录就永久损坏。
     * `DateTimeFormatter` 不可变且线程安全。
     */
    private val dateFormat: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    /** 必须在 Application / Activity 启动时调用一次 */
    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private fun ensureInit() {
        if (appContext == null) error("CheckInManager 未初始化，请先调用 init(context)")
    }

    private val prefs: SharedPreferences
        get() = appContext?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            ?: error("CheckInManager 未初始化，请先调用 init(context)")

    /** 今日日期键 */
    fun todayKey(): String = LocalDate.now().format(dateFormat)

    /** 任意时间戳对应的日期键 */
    fun dateKey(timestamp: Long): String =
        Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFormat)

    // ---------- 读写 ----------

    /** 读取全部打卡记录（按日期升序） */
    fun allRecords(): List<CheckInRecord> {
        ensureInit()
        val raw = prefs.getString(KEY_RECORDS, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        // 缺日期或结构损坏的条目直接跳过：一条坏数据不该让整份打卡记录不可用
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val date = o.optString("date")
            if (date.isBlank()) return@mapNotNull null
            CheckInRecord(
                date = date,
                studyMinutes = o.optInt("studyMinutes", 0),
                // 旧记录没有秒级余数字段，按 0 处理；脏数据夹到 0..59
                studyRemainderSeconds = StudyDuration.normalizeRemainder(
                    o.optInt("studyRemainderSeconds", 0),
                ),
                wordsLearned = o.optInt("wordsLearned", 0),
                wordsMastered = o.optInt("wordsMastered", 0),
                quizCorrect = o.optInt("quizCorrect", 0),
                quizTotal = o.optInt("quizTotal", 0),
                quizSessions = o.optInt("quizSessions", 0),
                checkedAt = o.optLong("checkedAt", System.currentTimeMillis()),
                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            )
        }.sortedBy { it.date }
    }

    /** 获取某天的记录，不存在返回 null */
    fun recordOf(date: String): CheckInRecord? = allRecords().find { it.date == date }

    /** 今日记录 */
    fun todayRecord(): CheckInRecord? = recordOf(todayKey())

    /** 今日是否已打卡 */
    fun isCheckedInToday(): Boolean = todayRecord() != null

    // ---------- 累加（自动打卡核心） ----------

    /**
     * 累加今日学习数据。若今日无记录则创建（即「打卡」）。
     * 所有学习行为（翻卡片、标记认识/不认识、完成测验）都调用此方法。
     *
     * @param addMinutes 本次补报的整分钟数
     * @param addSeconds 本次补报的秒数，与 [addMinutes] 一并进位；
     *        与已存的 [CheckInRecord.studyRemainderSeconds] 相加满 60 秒才进 1 分钟，
     *        避免「30 秒向上取整」反复累加造成学习时长虚高
     */
    @Synchronized
    fun accumulate(
        addMinutes: Int = 0,
        addSeconds: Int = 0,
        addWordsLearned: Int = 0,
        addWordsMastered: Int = 0,
        addQuizCorrect: Int = 0,
        addQuizTotal: Int = 0,
        addQuizSessions: Int = 0,
    ) {
        require(addMinutes >= 0 && addSeconds >= 0 && addWordsLearned >= 0 && addWordsMastered >= 0 &&
            addQuizCorrect >= 0 && addQuizTotal >= 0 && addQuizSessions >= 0) { "累加值不能为负数" }
        require(addQuizCorrect <= addQuizTotal) { "答对题数不能超过总题数" }
        ensureInit()
        val today = todayKey()
        val list = allRecords().toMutableList()
        val now = System.currentTimeMillis()
        val idx = list.indexOfFirst { it.date == today }
        if (idx >= 0) {
            val cur = list[idx]
            // 秒级余数先与历史余数合并，满 60 秒的部分进位成分钟，剩下的继续存余数
            val (carryMinutes, remainder) = StudyDuration.splitSeconds(cur.studyRemainderSeconds + addSeconds)
            list[idx] = cur.copy(
                studyMinutes = cur.studyMinutes + addMinutes + carryMinutes,
                studyRemainderSeconds = remainder,
                wordsLearned = cur.wordsLearned + addWordsLearned,
                wordsMastered = cur.wordsMastered + addWordsMastered,
                quizCorrect = cur.quizCorrect + addQuizCorrect,
                quizTotal = cur.quizTotal + addQuizTotal,
                quizSessions = cur.quizSessions + addQuizSessions,
                updatedAt = now,
            )
        } else {
            val (carryMinutes, remainder) = StudyDuration.splitSeconds(addSeconds)
            list.add(
                CheckInRecord(
                    date = today,
                    studyMinutes = addMinutes + carryMinutes,
                    studyRemainderSeconds = remainder,
                    wordsLearned = addWordsLearned,
                    wordsMastered = addWordsMastered,
                    quizCorrect = addQuizCorrect,
                    quizTotal = addQuizTotal,
                    quizSessions = addQuizSessions,
                    checkedAt = now,
                    updatedAt = now,
                )
            )
        }
        saveList(list.sortedBy { it.date })
    }

    /**
     * 进程级写盘作用域。
     *
     * 补报类写入（页面销毁时的收尾补报）绝对不能挂在 Composable 的
     * `rememberCoroutineScope()` 上：那个作用域在页面退出时被取消，
     * launch 出去的写盘协程会在真正落盘前被打断，用户的学习时长/答题数据直接丢失。
     * 这里用挂在进程上的 SupervisorJob，页面销毁不影响已排队的写入。
     */
    private val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 异步累加，供页面销毁等无法等待挂起的场景使用（fire-and-forget）。
     * 语义与 [accumulate] 完全一致，只是一个失败不影响其它写入。
     */
    fun accumulateAsync(
        addMinutes: Int = 0,
        addSeconds: Int = 0,
        addWordsLearned: Int = 0,
        addWordsMastered: Int = 0,
        addQuizCorrect: Int = 0,
        addQuizTotal: Int = 0,
        addQuizSessions: Int = 0,
    ) {
        if (addMinutes == 0 && addSeconds == 0 && addWordsLearned == 0 && addWordsMastered == 0 &&
            addQuizCorrect == 0 && addQuizTotal == 0 && addQuizSessions == 0
        ) {
            return
        }
        writeScope.launch {
            runCatching {
                accumulate(
                    addMinutes = addMinutes,
                    addSeconds = addSeconds,
                    addWordsLearned = addWordsLearned,
                    addWordsMastered = addWordsMastered,
                    addQuizCorrect = addQuizCorrect,
                    addQuizTotal = addQuizTotal,
                    addQuizSessions = addQuizSessions,
                )
            }
        }
    }

    /** 清空所有打卡记录（设置页使用） */
    fun clearAll() {
        ensureInit()
        prefs.edit { remove(KEY_RECORDS) }
    }

    // ---------- 统计 ----------

    /** 计算完整统计 */
    fun stats(): CheckInStats {
        val records = allRecords()
        val today = todayKey()
        val todayRec = records.find { it.date == today }
        val streak = calcCurrentStreak(records)
        val longest = calcLongestStreak(records)
        return CheckInStats(
            todayRecord = todayRec,
            isCheckedInToday = todayRec != null,
            currentStreak = streak,
            longestStreak = longest,
            totalDays = records.size,
            totalMinutes = records.sumOf { it.studyMinutes },
            totalWordsLearned = records.sumOf { it.wordsLearned },
            totalWordsMastered = records.sumOf { it.wordsMastered },
            totalQuizCorrect = records.sumOf { it.quizCorrect },
            totalQuizTotal = records.sumOf { it.quizTotal },
            totalQuizSessions = records.sumOf { it.quizSessions },
        )
    }

    /** 当前连续打卡天数（从今天往回数，今天没打卡则从昨天开始数） */
    private fun calcCurrentStreak(records: List<CheckInRecord>): Int {
        if (records.isEmpty()) return 0
        val dates = records.map { it.date }.toSet()
        var cursor = LocalDate.now()
        // 今天还没学不算断签，从昨天开始数
        if (todayKey() !in dates) cursor = cursor.minusDays(1)
        var streak = 0
        while (cursor.format(dateFormat) in dates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    /** 历史最长连续打卡天数 */
    private fun calcLongestStreak(records: List<CheckInRecord>): Int {
        val sorted = records
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .distinct()
            .sorted()
        if (sorted.isEmpty()) return 0
        var longest = 1
        var cur = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1].plusDays(1)) {
                cur++
                if (cur > longest) longest = cur
            } else {
                cur = 1
            }
        }
        return longest
    }

    /** 获取最近 N 天的记录（含今天，按日期升序），缺失日期补空 */
    fun recentDays(n: Int): List<CheckInRecord?> {
        val map = allRecords().associateBy { it.date }
        val today = LocalDate.now()
        val count = n.coerceAtLeast(1)
        return (0 until count)
            .map { i -> map[today.minusDays(i.toLong()).format(dateFormat)] }
            .reversed()
    }

    private fun saveList(list: List<CheckInRecord>) {
        // 只保留最近 MAX_RECORDS 天：每天一条记录，否则 SP 里的 JSON 会随
        // 使用年限线性膨胀，每次累加都要全量反序列化 + 整串写回，最终卡顿
        val sorted = list.sortedBy { it.date }
        val kept = if (sorted.size > MAX_RECORDS) sorted.takeLast(MAX_RECORDS) else sorted
        val arr = JSONArray()
        kept.forEach { r ->
            arr.put(JSONObject().apply {
                put("date", r.date)
                put("studyMinutes", r.studyMinutes)
                put("studyRemainderSeconds", r.studyRemainderSeconds)
                put("wordsLearned", r.wordsLearned)
                put("wordsMastered", r.wordsMastered)
                put("quizCorrect", r.quizCorrect)
                put("quizTotal", r.quizTotal)
                put("quizSessions", r.quizSessions)
                put("checkedAt", r.checkedAt)
                put("updatedAt", r.updatedAt)
            })
        }
        // commit = true：打卡数据是用户可见的学习成果，必须等真正落盘再返回。
        // apply 是异步落盘，学习时长改成秒级周期上报后写频率明显变高，
        // 进程在异步写盘完成前被强杀就会丢掉最后一次（可能只有几秒的）时长。
        // 所有 accumulate() 调用点都在 IO 线程（页面 IO 协程 / 进程级写盘作用域），
        // 同步提交不会阻塞主线程。
        prefs.edit(commit = true) { putString(KEY_RECORDS, arr.toString()) }
    }
}
