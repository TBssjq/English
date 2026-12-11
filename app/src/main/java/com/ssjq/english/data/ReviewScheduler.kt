package com.ssjq.english.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * 间隔重复复习调度。
 * 稳定性、难度与作答耗时共同决定下一次复习日期，状态保存在独立 SharedPreferences。
 * 单词级状态写在 [KEY_STATES]，用户级统计写在 [KEY_PROFILE]，写入统一经过 [save]，缓存随之更新。
 */
object ReviewScheduler {

    private const val TAG = "ReviewScheduler"
    private const val PREF_NAME = "review_schedule"
    private const val KEY_STATES = "states"
    private const val KEY_STATES_BACKUP = "states_backup"
    private const val KEY_PROFILE = "profile"
    private const val KEY_PROFILE_BACKUP = "profile_backup"
    private const val MAX_LEVEL = 8
    private const val AWAY_TIMEOUT_MS = 3_000L

    @Volatile
    private var stateCache: List<ReviewState>? = null

    @Volatile
    private var profileCache: ReviewProfile? = null

    /**
     * 答题上报集中在单线程执行，界面线程不必等待完整状态序列化。
     *
     * 旧实现把线程设成 daemon：daemon 线程不会阻止进程退出，进程被系统回收
     * 或被强杀时，队列里最后一批（往往只有一次）复习调度写入会被直接丢弃，
     * 用户看到的现象就是「刚点过认识的词，下次进来还是新词」。
     * 这里改为常驻**非 daemon** 线程（见 [DurableWriteThreads]），
     * 配合 [save] 的同步提交与 [awaitIdleAsync] 的退出刷盘，
     * 保证一次写入在返回时已经真正落到磁盘。
     */
    private val writeExecutor = Executors.newSingleThreadExecutor { runnable ->
        DurableWriteThreads.newWriter("review-schedule-writer", runnable)
    }

    /**
     * 等待刷盘用的后台线程：页面退出/切后台时需要等队列写空，
     * 但主线程绝不能被阻塞，所以在独立线程里等 [awaitIdle]。
     * 同样是非 daemon，保证等待动作本身不会中途被吞掉。
     */
    private val flushExecutor = Executors.newSingleThreadExecutor { runnable ->
        DurableWriteThreads.newWriter("review-schedule-flush", runnable)
    }

    private fun prefs() = UserLibrary.applicationContext()
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    /** 清空内存缓存，强制从存储重新读取 */
    fun reloadFromPrefs() {
        stateCache = null
        profileCache = null
    }

    /** grade: 0 不认识 / 1 模糊 / 2 认识 */
    fun nextLevel(current: Int, grade: Int): Int {
        require(grade in 0..2) { "复习评分必须是 0..2" }
        require(current >= 0) { "复习等级不能为负数" }
        return when (grade) {
            0 -> 0
            1 -> (current - 1).coerceAtLeast(0)
            else -> (current + 1).coerceAtMost(MAX_LEVEL)
        }
    }

    /** 「模糊」比「认识」短一档，保证同一天内能再见到 */
    fun intervalDays(level: Int, grade: Int): Long {
        require(grade in 0..2) { "复习评分必须是 0..2" }
        require(level >= 0) { "复习等级不能为负数" }
        return when (grade) {
            0 -> 1L
            1 -> 1L shl (level - 1).coerceAtLeast(0)
            else -> 1L shl level.coerceAtMost(MAX_LEVEL)
        }
    }

    /**
     * 词库名统一去掉 .db 后缀。
     * 路由里既有 "CET4_1" 也有 "CET4_1.db" 两种写法，不统一会让同一词库分裂出两套记录。
     */
    private fun canonicalDb(name: String): String = name.removeSuffix(".db")

    private fun allStates(): List<ReviewState> {
        stateCache?.let { return it }
        val raw = prefs().getString(KEY_STATES, null)
        if (raw == null) {
            stateCache = emptyList()
            return emptyList()
        }
        val arr = parseStatesArray(raw)
        if (arr == null) {
            stateCache = emptyList()
            return emptyList()
        }
        val list = ArrayList<ReviewState>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val dbName = canonicalDb(o.optString("dbName"))
            val wordId = o.optString("wordId")
            val next = o.optString("nextReviewDate")
            // 主键或到期日缺失的记录跳过：空到期日会被判成「永远到期」
            if (wordId.isBlank() || dbName.isBlank() || next.isBlank()) continue
            val level = o.optInt("level", 0).coerceAtLeast(0)
            val totalReviews = o.optInt("totalReviews", 0).coerceAtLeast(0)
            val correctReviews = o.optInt("correctReviews", 0).coerceIn(0, totalReviews)
            list.add(
                ReviewState(
                    dbName = dbName,
                    wordId = wordId,
                    level = level,
                    // 旧记录缺少新字段时按等级与历史正确率估算，下次写入补齐
                    stabilityDays = o.positiveDoubleOr(
                        "stabilityDays",
                        ReviewAlgorithm.legacyStabilityDays(level),
                    ).coerceIn(
                        ReviewAlgorithm.MIN_STABILITY_DAYS,
                        ReviewAlgorithm.MAX_STABILITY_DAYS,
                    ),
                    difficulty = o.positiveDoubleOr(
                        "difficulty",
                        ReviewAlgorithm.legacyDifficulty(totalReviews, correctReviews),
                    ).coerceIn(
                        ReviewAlgorithm.MIN_DIFFICULTY,
                        ReviewAlgorithm.MAX_DIFFICULTY,
                    ),
                    nextReviewDate = next,
                    lastReviewedDate = o.optString("lastReviewedDate").takeIf { it.isNotBlank() },
                    totalReviews = totalReviews,
                    correctReviews = correctReviews,
                    lapses = if (o.has("lapses")) {
                        o.optInt("lapses", 0).coerceAtLeast(0)
                    } else {
                        (totalReviews - correctReviews).coerceAtLeast(0)
                    },
                    meanLogSeconds = o.doubleOr("meanLogSeconds", ReviewAlgorithm.coldStartLogSeconds()),
                    lastDurationMs = o.optLong("lastDurationMs", 0L).coerceAtLeast(0L),
                    lastQuizMode = o.textOrNull("lastQuizMode"),
                    lastCrazySource = o.textOrNull("lastCrazySource"),
                    lastSourceKey = o.textOrNull("lastSourceKey"),
                )
            )
        }
        return list.also { stateCache = it }
    }

    /**
     * 解析状态数组。
     * JSON 结构损坏时把原始内容保存到 [KEY_STATES_BACKUP]，本次按空状态处理，
     * 用户的复习进度不会被静默丢弃。
     */
    private fun parseStatesArray(raw: String): JSONArray? {
        try {
            return JSONArray(raw)
        } catch (e: JSONException) {
            Log.e(TAG, "复习状态 JSON 损坏，原始内容已保存到 $KEY_STATES_BACKUP", e)
            prefs().edit { putString(KEY_STATES_BACKUP, raw) }
            return null
        }
    }

    /** 用户级统计，字段缺失时按冷启动默认值处理 */
    fun profile(): ReviewProfile {
        profileCache?.let { return it }
        val raw = prefs().getString(KEY_PROFILE, null)
        val obj = if (raw == null) null else parseProfileObject(raw)
        if (obj == null) {
            val fresh = ReviewProfile()
            profileCache = fresh
            return fresh
        }
        val modeStats = LinkedHashMap<String, ModeStat>()
        val modeJson = obj.optJSONObject("modeStats")
        if (modeJson != null) {
            val labels = modeJson.keys()
            while (labels.hasNext()) {
                val label = labels.next()
                val item = modeJson.optJSONObject(label) ?: continue
                val sampleCount = item.optInt("sampleCount", 0)
                if (sampleCount <= 0) continue
                modeStats[label] = ModeStat(
                    meanLogSeconds = item.doubleOr("meanLogSeconds", ReviewAlgorithm.coldStartLogSeconds()),
                    stdLogSeconds = item.positiveDoubleOr(
                        "stdLogSeconds",
                        ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS,
                    ),
                    sampleCount = sampleCount,
                )
            }
        }
        val crazySourceStats = LinkedHashMap<String, CorrectStat>()
        val crazyJson = obj.optJSONObject("crazySourceStats")
        if (crazyJson != null) {
            val sources = crazyJson.keys()
            while (sources.hasNext()) {
                val source = sources.next()
                val item = crazyJson.optJSONObject(source) ?: continue
                val total = item.optInt("total", 0)
                if (total <= 0) continue
                crazySourceStats[source] = CorrectStat(
                    correct = item.optInt("correct", 0).coerceIn(0, total),
                    total = total,
                )
            }
        }
        val loaded = ReviewProfile(
            meanLogSeconds = obj.doubleOr("meanLogSeconds", ReviewAlgorithm.coldStartLogSeconds()),
            stdLogSeconds = obj.positiveDoubleOr("stdLogSeconds", ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS),
            sampleCount = obj.optInt("sampleCount", 0).coerceAtLeast(0),
            modeStats = modeStats,
            crazySourceStats = crazySourceStats,
        )
        profileCache = loaded
        return loaded
    }

    private fun parseProfileObject(raw: String): JSONObject? {
        try {
            return JSONObject(raw)
        } catch (e: JSONException) {
            Log.e(TAG, "用户统计 JSON 损坏，原始内容已保存到 $KEY_PROFILE_BACKUP", e)
            prefs().edit { putString(KEY_PROFILE_BACKUP, raw) }
            return null
        }
    }

    private fun save(list: List<ReviewState>, profile: ReviewProfile) {
        val arr = JSONArray()
        list.forEach { s -> arr.put(stateToJson(s)) }
        val statesJson = arr.toString()
        val profileJson = profileToJson(profile).toString()
        // commit 而不是 apply：apply 只是把改动丢给后台异步落盘，
        // 进程在异步写盘完成前被回收，这次复习调度就白写了（用户感知为
        // 「刚评过分，重启后又变成新词」）。这里必须等真正写进磁盘再返回，
        // 于是 recordAnswer() 一返回就代表已持久化，不需要额外等待。
        // 所有写入都在 review-schedule-writer 线程上串行执行，不会阻塞主线程。
        val committed = prefs().edit().apply {
            putString(KEY_STATES, statesJson)
            putString(KEY_PROFILE, profileJson)
        }.commit()
        if (!committed) {
            Log.w(TAG, "复习调度提交磁盘失败，本次写入可能未持久化")
        }
        stateCache = list
        profileCache = profile
    }

    private fun stateToJson(s: ReviewState): JSONObject = JSONObject().apply {
        put("dbName", s.dbName)
        put("wordId", s.wordId)
        put("level", s.level)
        put("stabilityDays", s.stabilityDays)
        put("difficulty", s.difficulty)
        put("nextReviewDate", s.nextReviewDate)
        put("lastReviewedDate", s.lastReviewedDate ?: "")
        put("totalReviews", s.totalReviews)
        put("correctReviews", s.correctReviews)
        put("lapses", s.lapses)
        put("meanLogSeconds", s.meanLogSeconds)
        put("lastDurationMs", s.lastDurationMs)
        put("lastQuizMode", s.lastQuizMode ?: "")
        put("lastCrazySource", s.lastCrazySource ?: "")
        put("lastSourceKey", s.lastSourceKey ?: "")
    }

    private fun profileToJson(profile: ReviewProfile): JSONObject = JSONObject().apply {
        put("meanLogSeconds", profile.meanLogSeconds)
        put("stdLogSeconds", profile.stdLogSeconds)
        put("sampleCount", profile.sampleCount)
        put(
            "modeStats",
            JSONObject().apply {
                profile.modeStats.forEach { (label, stat) ->
                    put(
                        label,
                        JSONObject().apply {
                            put("meanLogSeconds", stat.meanLogSeconds)
                            put("stdLogSeconds", stat.stdLogSeconds)
                            put("sampleCount", stat.sampleCount)
                        },
                    )
                }
            },
        )
        put(
            "crazySourceStats",
            JSONObject().apply {
                profile.crazySourceStats.forEach { (source, stat) ->
                    put(
                        source,
                        JSONObject().apply {
                            put("correct", stat.correct)
                            put("total", stat.total)
                        },
                    )
                }
            },
        )
    }

    /**
     * 答题上报入口。
     * [wordLength] 与 [meaningChars] 只在冷启动阶段用于估算个人耗时基线。
     * @param recordDurationSample 本次耗时是否算一次有效作答样本；跳过题传 false，
     *        停留时间仍参与本题评分，但不写入任何 EWMA 复习基线。
     */
    @Synchronized
    fun recordAnswer(
        dbName: String,
        wordId: String,
        correct: Boolean,
        durationMs: Long,
        source: AnswerSource,
        quizMode: String? = null,
        crazySource: String? = null,
        sourceKey: String? = null,
        fuzzyHint: Boolean = false,
        wordLength: Int = ReviewAlgorithm.DEFAULT_WORD_LENGTH,
        meaningChars: Int = ReviewAlgorithm.DEFAULT_MEANING_CHARS,
        recordDurationSample: Boolean = true,
    ) {
        require(dbName.isNotBlank()) { "词库名不能为空" }
        require(wordId.isNotBlank()) { "单词编号不能为空" }
        // 单次答题耗时先夹取到有效区间：秒答（<300ms，多为误触/自动化点击）与
        // 离题、熄屏、切后台造成的长停留（>60s）都不能原样进入犹豫度计算，
        // 否则会把「认识」判成高犹豫、把高犹豫判成不认识，间隔也被带偏。
        val sanitizedDurationMs = ReviewAlgorithm.clampDuration(durationMs)
        // 只有落在有效区间内、且确实是「作答样本」的耗时才允许更新个人耗时基线
        // （单词 EWMA 与题型/全局 EWMA），异常耗时与跳过题都不污染后续比较基准。
        val updateBaseline = ReviewAlgorithm.shouldUpdateBaseline(durationMs, recordDurationSample)
        val event = AnswerEvent(
            dbName = canonicalDb(dbName),
            wordId = wordId,
            correct = correct,
            durationMs = sanitizedDurationMs,
            source = source,
            quizMode = quizMode?.takeIf { it.isNotBlank() },
            crazySource = crazySource?.takeIf { it.isNotBlank() },
            sourceKey = sourceKey?.takeIf { it.isNotBlank() },
            fuzzyHint = fuzzyHint,
            answeredAtMillis = System.currentTimeMillis(),
        )
        applyEvent(event, wordLength, meaningChars, updateBaseline)
    }

    /** 界面线程使用的上报入口，写入在单线程依次执行 */
    fun recordAnswerAsync(
        dbName: String,
        wordId: String,
        correct: Boolean,
        durationMs: Long,
        source: AnswerSource,
        quizMode: String? = null,
        crazySource: String? = null,
        sourceKey: String? = null,
        fuzzyHint: Boolean = false,
        wordLength: Int = ReviewAlgorithm.DEFAULT_WORD_LENGTH,
        meaningChars: Int = ReviewAlgorithm.DEFAULT_MEANING_CHARS,
        recordDurationSample: Boolean = true,
    ) {
        writeExecutor.execute {
            recordAnswer(
                dbName = dbName,
                wordId = wordId,
                correct = correct,
                durationMs = durationMs,
                source = source,
                quizMode = quizMode,
                crazySource = crazySource,
                sourceKey = sourceKey,
                fuzzyHint = fuzzyHint,
                wordLength = wordLength,
                meaningChars = meaningChars,
                recordDurationSample = recordDurationSample,
            )
        }
    }

    /**
     * 阻塞等待已排队的异步写入全部完成。
     *
     * 只能在**后台线程**调用（首页刷新、退出页面的刷盘线程都在 IO/后台），
     * 主线程调用最长会卡住 [timeoutMillis]。旧实现只有这个方法、
     * 且没有任何退出时机调用它，队列空不了就随进程一起消失；
     * 现在由 [awaitIdleAsync] 在不在主线程的前提下补上这个调用点。
     */
    fun awaitIdle(timeoutMillis: Long = AWAY_TIMEOUT_MS) {
        try {
            writeExecutor.submit(Runnable { }).get(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            // 等待被中断时不能吞掉中断标记，否则后续写入线程的退出语义会失真
            Thread.currentThread().interrupt()
            Log.w(TAG, "等待复习调度写盘被中断", e)
        } catch (e: Exception) {
            Log.w(TAG, "等待复习调度写盘超时（${timeoutMillis}ms）", e)
        }
    }

    /**
     * 后台等待队列刷空（不阻塞调用线程）。
     *
     * 页面退出（onDispose）/切后台（ON_PAUSE、ON_STOP）时调用：
     * 主线程不能等，但必须有线程等到排队写入真正落盘，
     * 否则进程随后被回收就丢掉最后一次复习调度。
     */
    fun awaitIdleAsync() {
        try {
            flushExecutor.execute { awaitIdle() }
        } catch (e: Exception) {
            Log.w(TAG, "提交复习调度刷盘任务失败", e)
        }
    }

    private fun applyEvent(
        event: AnswerEvent,
        wordLength: Int,
        meaningChars: Int,
        updateBaseline: Boolean = true,
    ) {
        val today = LocalDate.now()
        val states = allStates().toMutableList()
        val currentProfile = profile()
        val index = states.indexOfFirst { it.dbName == event.dbName && it.wordId == event.wordId }
        val previous = if (index >= 0) states[index] else null

        val baseline = baselineFor(currentProfile, event.quizMode, wordLength, meaningChars)
        val hesitation = ReviewAlgorithm.hesitation(
            durationMs = event.durationMs,
            meanLogSeconds = baseline.first,
            stdLogSeconds = baseline.second,
            fuzzyHint = event.fuzzyHint,
        )
        val mastery = ReviewAlgorithm.mastery(
            totalReviews = previous?.totalReviews ?: 0,
            correctReviews = previous?.correctReviews ?: 0,
            lapses = previous?.lapses ?: 0,
        )
        val grade = ReviewAlgorithm.grade(event.correct, hesitation, mastery)

        val elapsedDays = previous?.let { earlier ->
            val recorded = parseRecordedDate(earlier.lastReviewedDate)
            if (recorded == null) {
                0.0
            } else {
                ChronoUnit.DAYS.between(recorded, today).toDouble().coerceAtLeast(0.0)
            }
        } ?: 0.0
        val stabilityBefore = previous?.stabilityDays
        val stability = if (stabilityBefore == null) {
            ReviewAlgorithm.initialStabilityDays(grade)
        } else {
            ReviewAlgorithm.nextStabilityDays(
                current = stabilityBefore,
                grade = grade,
                retrievability = ReviewAlgorithm.retrievability(elapsedDays, stabilityBefore),
                hesitation = hesitation,
                mastery = mastery,
            )
        }
        val difficulty = if (previous == null) {
            ReviewAlgorithm.nextDifficulty(
                ReviewAlgorithm.INITIAL_DIFFICULTY,
                grade,
                hesitation,
                mastery,
            )
        } else {
            ReviewAlgorithm.nextDifficulty(previous.difficulty, grade, hesitation, mastery)
        }

        val logSeconds = ln((event.durationMs / 1000.0).coerceAtLeast(0.001))
        val updated = ReviewState(
            dbName = event.dbName,
            wordId = event.wordId,
            level = nextLevel(previous?.level ?: 0, legacyGradeOf(grade)),
            stabilityDays = stability,
            difficulty = difficulty,
            nextReviewDate = today.plusDays(ReviewAlgorithm.intervalDays(stability)).toString(),
            lastReviewedDate = today.toString(),
            totalReviews = (previous?.totalReviews ?: 0) + 1,
            correctReviews = (previous?.correctReviews ?: 0) + if (event.correct) 1 else 0,
            lapses = (previous?.lapses ?: 0) + if (event.correct) 0 else 1,
            // 单词自身的耗时基线只接受有效区间内的样本，
            // 秒答与后台长停留不参与 EWMA，避免把该词的基准永久拉偏
            meanLogSeconds = if (updateBaseline) {
                ReviewAlgorithm.ewmaMean(
                    previous?.meanLogSeconds ?: 0.0,
                    previous?.totalReviews ?: 0,
                    logSeconds,
                )
            } else {
                previous?.meanLogSeconds ?: 0.0
            },
            // 「上次作答耗时」同样只在样本被采纳时刷新：跳过题、秒答、后台长停留
            // 都不是真实作答耗时，写进来会同时污染展示值和下一次的对比基准
            lastDurationMs = if (updateBaseline) {
                event.durationMs
            } else {
                previous?.lastDurationMs ?: event.durationMs
            },
            lastQuizMode = event.quizMode,
            lastCrazySource = event.crazySource,
            lastSourceKey = event.sourceKey,
        )
        if (index >= 0) states[index] = updated else states.add(updated)
        save(states, updateProfile(currentProfile, event, logSeconds, updateBaseline))
    }

    private fun updateProfile(
        profile: ReviewProfile,
        event: AnswerEvent,
        logSeconds: Double,
        updateBaseline: Boolean = true,
    ): ReviewProfile {
        // 异常耗时同样不进入题型/全局耗时基线，但答题正误仍计入正确率统计
        val modeStats = event.quizMode?.takeIf { updateBaseline }?.let { label ->
            ReviewAlgorithm.updateModeStats(profile.modeStats, label, logSeconds)
        } ?: profile.modeStats
        val crazySourceStats = event.crazySource?.let { source ->
            ReviewAlgorithm.updateCrazySourceStats(profile.crazySourceStats, source, event.correct)
        } ?: profile.crazySourceStats
        if (!event.correct || !updateBaseline) {
            return profile.copy(modeStats = modeStats, crazySourceStats = crazySourceStats)
        }
        val mean = ReviewAlgorithm.ewmaMean(profile.meanLogSeconds, profile.sampleCount, logSeconds)
        val std = ReviewAlgorithm.ewmaStd(
            previousStd = profile.stdLogSeconds,
            sampleCount = profile.sampleCount,
            previousMean = profile.meanLogSeconds,
            newMean = mean,
            value = logSeconds,
        )
        return ReviewProfile(
            meanLogSeconds = mean,
            stdLogSeconds = std,
            sampleCount = profile.sampleCount + 1,
            modeStats = modeStats,
            crazySourceStats = crazySourceStats,
        )
    }

    /** 题型样本足够时用题型基线，其次用全局基线，冷启动阶段按词条长度估算 */
    private fun baselineFor(
        profile: ReviewProfile,
        quizMode: String?,
        wordLength: Int,
        meaningChars: Int,
    ): Pair<Double, Double> {
        val modeStat = quizMode?.let { profile.modeStats[it] }
        if (modeStat != null && modeStat.sampleCount >= ReviewAlgorithm.MIN_SAMPLE_COUNT) {
            return modeStat.meanLogSeconds to max(modeStat.stdLogSeconds, ReviewAlgorithm.MIN_STD_LOG_SECONDS)
        }
        if (profile.sampleCount >= ReviewAlgorithm.MIN_SAMPLE_COUNT) {
            return profile.meanLogSeconds to max(profile.stdLogSeconds, ReviewAlgorithm.MIN_STD_LOG_SECONDS)
        }
        return ReviewAlgorithm.coldStartLogSeconds(wordLength, meaningChars) to
            ReviewAlgorithm.DEFAULT_STD_LOG_SECONDS
    }

    /** 内部四级评分换算回旧版等级制使用的一到三档 */
    private fun legacyGradeOf(grade: Int): Int = when (grade) {
        1 -> 0
        2 -> 1
        else -> 2
    }

    private fun parseRecordedDate(text: String?): LocalDate? {
        if (text.isNullOrBlank()) return null
        try {
            return LocalDate.parse(text)
        } catch (e: DateTimeParseException) {
            Log.w(TAG, "复习日期无法识别，按未知日期处理：$text", e)
            return null
        }
    }

    private fun JSONObject.positiveDoubleOr(key: String, fallback: Double): Double {
        val raw = optDouble(key, Double.NaN)
        return if (raw.isNaN() || raw <= 0.0) fallback else raw
    }

    private fun JSONObject.doubleOr(key: String, fallback: Double): Double {
        val raw = optDouble(key, Double.NaN)
        return if (raw.isNaN()) fallback else raw
    }

    private fun JSONObject.textOrNull(key: String): String? =
        optString(key).takeIf { it.isNotBlank() }

    /**
     * 旧评分入口：0 不认识 / 1 模糊 / 2 认识。
     * 内部转换到 [recordAnswer]，耗时使用冷启动基线。
     */
    @Synchronized
    fun record(dbName: String, wordId: String, grade: Int) {
        require(grade in 0..2) { "复习评分必须是 0..2" }
        recordAnswer(
            dbName = dbName,
            wordId = wordId,
            correct = grade == 2,
            durationMs = ReviewAlgorithm.coldStartMs(
                ReviewAlgorithm.DEFAULT_WORD_LENGTH,
                ReviewAlgorithm.DEFAULT_MEANING_CHARS,
            ).roundToLong(),
            source = AnswerSource.REVIEW,
            fuzzyHint = grade == 1,
        )
    }

    /**
     * 到期队列的强化权重排序。
     *
     * 到期日仍然是最先比较的基准，任何时候都不会被强化权重顶掉；
     * 同一到期日内先排错题本里的词，再按 [ReviewAlgorithm.weaknessWeight]
     * 让稳定性低、难度高、遗忘次数多的弱词排在熟词前面。
     * 同一个单词只保留一条，本轮内不会重复安排。
     *
     * 纯函数，不读 SharedPreferences，边界条件在单元测试里逐条验证。
     */
    fun rankDueStates(
        states: List<ReviewState>,
        wrongWordIds: Set<String> = emptySet(),
    ): List<ReviewState> = states
        .distinctBy { it.wordId }
        .sortedWith(
            compareBy<ReviewState> { it.nextReviewDate }
                .thenByDescending { it.wordId in wrongWordIds }
                .thenByDescending {
                    ReviewAlgorithm.weaknessWeight(it.stabilityDays, it.difficulty, it.lapses)
                }
                .thenBy { it.wordId },
        )

    /** 今日到期且今天尚未复习过的单词：到期日升序，同日错题优先、弱词优先 */
    fun dueWordIds(dbName: String): List<String> {
        val db = canonicalDb(dbName)
        val today = LocalDate.now().toString()
        val due = allStates()
            .filter { it.dbName == db && it.nextReviewDate <= today && it.lastReviewedDate != today }
        val wrongIds = UserLibrary.wrongWords(db).map { it.wordId }.toSet()
        return rankDueStates(due, wrongIds).map { it.wordId }
    }

    fun dueCount(dbName: String): Int = dueWordIds(dbName).size

    fun stateOf(dbName: String, wordId: String): ReviewState? {
        val db = canonicalDb(dbName)
        return allStates().firstOrNull { it.dbName == db && it.wordId == wordId }
    }
}
