package com.ssjq.english.quiz

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ssjq.english.data.DatabaseManager
import com.ssjq.english.data.QuizRecordSummary
import com.ssjq.english.data.UserLibrary
import com.ssjq.english.data.UserManager
import com.ssjq.english.data.WordDetail
import com.ssjq.english.data.WordSource
import com.ssjq.english.ai.embed.EmbeddedAiAvailability
import com.ssjq.english.ai.embed.EmbeddedAiHost
import com.ssjq.english.ai.embed.EmbeddedPrompts
import com.ssjq.english.ai.embed.EmbeddedTipCache
import com.ssjq.english.ai.embed.EmbeddedTipEntry
import com.ssjq.english.ai.embed.EmbeddedTipKind
import com.ssjq.english.ai.embed.EmbeddedTipPolicy
import com.ssjq.english.service.PronunciationPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 测验状态容器（MVI 风格）：
 * 所有状态用 mutableStateOf 托管，UI 自动重组。
 * 通过 dispatch() 触发意图，内部修改 uiState。
 */
class QuizState(
    private val context: Context,
    private val dbName: String,
    private val sourceWords: List<WordDetail>,
    private val questionCount: Int,
    /** null = 7 种模式随机；非 null = 固定该模式 */
    private val fixedMode: QuizMode? = null,
    /** 随机模式下的题型白名单（空 = 全部题型），疯狂刷题自选题型时使用 */
    private val allowedModes: Set<QuizMode> = emptySet(),
    /** 是否自动播放发音 */
    autoPlayAudio: Boolean = false,
    /** 题源标识，疯狂刷题退出后靠它判断能否继续同一批题 */
    private val sourceKey: String? = null,
) {
    var uiState by mutableStateOf(QuizUiState(isLoading = true, selectedMode = fixedMode))
        private set

    private var _autoPlayAudio by mutableStateOf(autoPlayAudio)
    var autoPlayAudio: Boolean
        get() = _autoPlayAudio
        private set(value) { _autoPlayAudio = value }

    fun setAutoPlayAudioEnabled(enabled: Boolean) {
        _autoPlayAudio = enabled
    }

    private var questions: List<QuizQuestion> = emptyList()
    private val modeStats = mutableMapOf<QuizMode, Pair<Int, Int>>()
    private var loadedWords: List<WordDetail> = emptyList()

    /** 初始词源。「再来一轮」必须回到它，否则会被错题回顾永久替换成错题集合 */
    private var originalWords: List<WordDetail> = emptyList()

    /** 完成上报是否已消费过：防止同一轮结果被重复累加打卡与刷题记录 */
    private var reported: Boolean = false

    /** 已加载标记：从单词详情返回时复用同一状态，不能重新出题把用户送回第 1 题 */
    private var loaded: Boolean = false

    /** 本轮开始前的上一次测验记录，跟随状态一起复用 */
    var previousRecord: QuizRecordSummary? = null
        private set

    /** 当前题量上限，测验中可调整；调整后下一轮生效 */
    private var _questionCountLimit by mutableStateOf(questionCount)
    private var pendingQuestionCountLimit by mutableStateOf<Int?>(null)
    val questionCountLimit: Int get() = pendingQuestionCountLimit ?: _questionCountLimit

    /** 本轮题目的随机种子：断点续做靠它重建出同一套题 */
    private var currentSeed: Long = 0L

    /**
     * 题量截断提示：题量大于可用（去重后）词数时，本轮按实际词数出题并告知用户。
     * null 表示没有截断，界面不展示任何提示。
     */
    var countNotice by mutableStateOf<String?>(null)
        private set

    /**
     * 无法出题的原因说明：词组测验要求的词组在当前词源里一个都没有时给出。
     * 空题页必须说清「为什么没题」，否则用户只会看到 0 题，以为按钮坏了。
     */
    var emptyReason by mutableStateOf<String?>(null)
        private set

    /**
     * 依据去重后可用词数计算截断提示；题目数由 QuizEngine.effectiveQuestionCount 同步截断。
     * 词组模式可出的题只来自「带可用词组的词条」，口径必须与出题一致，
     * 否则用户会拿词库总词数去对，觉得题数被无理由砍掉。
     */
    private fun updateCountNotice(words: List<WordDetail>) {
        val phraseMode = phraseOnlyMode()
        val available = if (phraseMode != null) {
            QuizEngine.phraseReadyWordCount(words, phraseMode)
        } else {
            QuizEngine.dedupeWords(words).size
        }
        countNotice = QuizEngine.countNoticeFor(
            availableCount = available,
            requestedCount = _questionCountLimit,
            unit = if (phraseMode != null) "词组" else "单词",
        )
    }

    /**
     * 本轮「只会出词组题」时返回用于统计可用题数的题型，否则返回 null。
     * 固定题型取 fixedMode；随机题型在疯狂刷题里只勾了词组题时成立，
     * 那种轮次同样会把没有词组的词条跳过去，题量提示必须用同一个口径。
     */
    private fun phraseOnlyMode(): QuizMode? {
        fixedMode?.let { return if (it.isPhraseMode) it else null }
        if (allowedModes.isEmpty()) return null
        return allowedModes.firstOrNull { it.isPhraseMode }
            ?.takeIf { allowedModes.all { mode -> mode.isPhraseMode } }
    }

    /**
     * 已作答（并已上报）的题号。
     * 断点恢复后若落在这些题上，再作答不会二次统计、二次上报 FSRS，
     * 也不会重复写错题本 —— 旧实现只靠 index 前进，最后一题会被 coerceIn
     * 压回 lastIndex，恢复后重答即造成重复计入。
     */
    private val answeredIndexes = mutableSetOf<Int>()

    /** 词库名与单词编号共同标识题源，跨词库刷题恢复时不会取错词 */
    private fun WordDetail.sourceId(): String = WordSource.id(dbName, wordId)

    /** 当前轮错题的稳定标识，供结果页与错题本互相刷新 */
    fun wrongSourceIds(): List<String> =
        uiState.wrongWords.map { it.sourceId() }.distinct()

    /** 从错题本重建当前轮错题，删除记录后结果页与回顾队列同步变化 */
    fun wrongWordsFromBook(): List<WordDetail> =
        UserLibrary.wrongWordsBySourceIds(wrongSourceIds()).map { it.toWordDetail() }

    /**
     * 给错题本恢复出来的词条补上词组。
     *
     * `WordEntry.toWordDetail()` 只能还原单词本身的字段，phrases 一律为空；
     * 词组测验的题面与选项全部取自词组，不补的话固定词组模式在错题回顾里必然空题。
     * 回填按「词条自带的 dbName + wordId」定位原词库，跨词库的错题各回各库，不会串库。
     * 回填只用于本轮出题，不写回错题本，错题本的数据结构保持原样。
     */
    private fun hydratePhrases(words: List<WordDetail>): List<WordDetail> {
        if (words.isEmpty()) return words
        // 只有词组模式需要词组，其它模式不必为回填付一次开库开销
        if (fixedMode?.isPhraseMode != true) return words
        val cache = HashMap<String, android.database.sqlite.SQLiteDatabase?>()
        return try {
            words.map { word ->
                if (word.phrases.isNotEmpty()) {
                    word
                } else {
                    // 错题条目的 dbName 理论上都在，缺失时落回本轮词库，避免拿空库名去开库
                    val ownerDb = word.dbName?.takeIf { it.isNotBlank() } ?: dbName
                    val key = WordSource.canonicalDb(ownerDb)
                    val db = if (cache.containsKey(key)) {
                        cache[key]
                    } else {
                        val opened = runCatching {
                            DatabaseManager.openDatabase(context, ownerDb)
                        }.getOrNull()
                        cache[key] = opened
                        opened
                    }
                    val detail = if (db == null) {
                        null
                    } else {
                        runCatching {
                            DatabaseManager.getWordDetail(db, word.wordId, ownerDb)
                        }.getOrNull()
                    }
                    // 读不到时保持原样：宁可这一题出不来，也不能编造词组
                    if (detail != null && detail.phrases.isNotEmpty()) {
                        word.copy(phrases = detail.phrases)
                    } else {
                        word
                    }
                }
            }
        } finally {
            cache.values.filterNotNull().forEach { DatabaseManager.release(it) }
        }
    }

    /** 当前是否处于「错题回顾」轮：回顾轮不参与打卡统计 */
    private var isReviewRound: Boolean = false

    /** 发音播放器：单词与例句共用，例句播完回调用来开始计时 */
    private val pronunciationPlayer = PronunciationPlayer()

    /**
     * 本轮已经发起过例句生成的题目标识。
     *
     * 页面重建（从单词详情返回）会让界面侧的 Effect 重跑，只靠题目状态判断会重复推理；
     * 记下请求标识后，同一道题只向本地模型要一次例句。
     */
    private var sentenceRequestKey: String? = null

    /**
     * 例句播放序号：每次发起朗读自增，旧朗读被打断时的失败回调据此丢弃，
     * 避免重播时上一段音频的 false 回调把计时提前放开。
     */
    private var sentenceSpeechToken = 0

    /** 状态机互斥锁：保证 dispatch 内的「判断 + 计数 + 落盘」整体原子 */
    private val stateLock = Any()

    /**
     * 本题作答的 FSRS 上报闸门。
     *
     * 旧实现只靠 UI 侧的 `LaunchedEffect(answerResult, currentIndex, reportAnswered)` 上报，
     * 一旦从单词详情返回、或离开测验页后再次进入而复用了 QuizScreen 里的 QuizState 缓存，
     * 新 composition 里三个 key 全都不是初始值，Effect 立即重跑 —— 用户还没作答，
     * FSRS 就被第二次写入（实测 CET4_3_107 / CET4_3_644 出现 totalReviews 1→2、
     * stability 2→2.4、lastDurationMs 被改成 800）。闸门记在状态对象内部，
     * 跨 composition 存活，保证同一道题的作答只上报一次。
     */
    private val answerReportGate = ReportGate()

    /** 错题本就地写入闸门，防止状态复用后重复写/重复移除 */
    private val wrongBookGate = ReportGate()

    /** 取走「本题作答需要写 FSRS」许可，重复调用返回 false */
    fun consumeAnswerReport(): Boolean = answerReportGate.tryConsume()

    /** 取走「本题作答需要同步错题本」许可，重复调用返回 false */
    fun consumeWrongBookSync(): Boolean = wrongBookGate.tryConsume()

    /**
     * 两段式取许可的第一步：只查看待上报事件序号，不消费。
     * 供 UI 侧「先校验题源、再写盘、写盘成功后才 commit」的顺序使用，
     * 避免校验失败或写盘被取消时许可被白白用掉（修复 FSRS 零写入与补报永久丢失）。
     */
    fun peekAnswerReportEpoch(): Long? = answerReportGate.peekPending()

    /** 两段式第二步：FSRS 写盘成功后提交消费 */
    fun commitAnswerReport(epoch: Long) = answerReportGate.commit(epoch)

    /** 错题本同步的两段式第一步 */
    fun peekWrongBookEpoch(): Long? = wrongBookGate.peekPending()

    /** 错题本同步的两段式第二步 */
    fun commitWrongBookSync(epoch: Long) = wrongBookGate.commit(epoch)

    /** 真正作答（非重答）时登记一次待上报事件 */
    private fun markReportPending() {
        answerReportGate.markPending()
        wrongBookGate.markPending()
    }

    /**
     * 状态被缓存复用、页面重新进入时调用：把停留在「已作答题目」上的旧状态前进到
     * 第一道未答题，并清掉上一题的反馈态。
     *
     * 需要它的原因：QuizStateCache 复用同一个实例，`answerResult` 仍是
     * Correct/Wrong、`reportAnswered` 仍是 true，界面会停在上一道已答题上，
     * 且新 composition 的 Effect 会把这题再上报一次。这里在 composition 阶段
     * （Effect 启动之前）一次性收敛，恢复后直接落在未答题上。
     */
    fun settleReusedAnswer() {
        if (questions.isEmpty()) return
        if (uiState.isFinished) return
        if (uiState.answerResult is AnswerResult.Idle) {
            // 停在未作答的题上回到页面：听音题与例句题必须重新出声，否则题面无解
            presentQuestion(questions[uiState.currentIndex.coerceIn(0, questions.lastIndex)])
            return
        }
        val from = uiState.currentIndex.coerceIn(0, questions.lastIndex)
        // 全部题都已作答时 resumeIndex 会停在最后一题，此时只需清掉反馈，避免重复上报
        val target = QuizProgress.resumeIndex(from, questions.lastIndex, answeredIndexes)
        // 修复：最后一题刚答完、还没点「下一题」时页面重建，resumeIndex 会停在
        // 原题、且该题已在 answeredIndexes 里。旧实现无条件把 answerResult 清成 Idle，
        // 反馈卡消失、题目回到未作答外观，用户重答又会被判成重答静默丢弃，
        // 还可能卡住完成流程。这里原样保留反馈，只刷新断点。
        if (target == from && from in answeredIndexes) {
            uiState = uiState.copy(reportAnswered = false)
            persistProgress()
            return
        }
        uiState = uiState.copy(
            currentIndex = target,
            currentQuestion = questions[target],
            answerResult = AnswerResult.Idle,
            spellingInput = "",
            selectedOption = null,
            reportAnswered = false,
        )
        if (target != from) {
            presentQuestion(questions[target])
        }
        persistProgress()
    }

    /** 加载题目（异步）。已经加载过则保持当前进度 */
    suspend fun load() {
        if (loaded) return
        uiState = uiState.copy(isLoading = true)
        previousRecord = withContext(Dispatchers.IO) { UserManager.getLastQuizRecord() }
        // 出题用的种子：有断点就沿用断点里的 seed，没有就现在定一个。
        // 抽候选池与生成题目必须共用同一个值 —— 恢复时靠它抽到同一批词、
        // 再把 sourceIds 映射回同一套题，否则断点里的题序会全部错位
        val poolSeed = withContext(Dispatchers.IO) {
            val saved = runCatching {
                UserManager.getQuizProgress()
                    ?.let { org.json.JSONObject(it).optLong("seed", 0L) }
                    ?: 0L
            }.getOrDefault(0L)
            if (saved != 0L) saved else System.nanoTime()
        }
        val words = if (sourceWords.isNotEmpty()) {
            sourceWords
        } else {
            withContext(Dispatchers.IO) {
                val db = DatabaseManager.openDatabase(context, dbName)
                try {
                    val list = DatabaseManager.getWordList(db)
                    // 固定取前 80 个词会让每轮都只考词库开头那一小段，
                    // 改为按 seed 从全库随机抽同样大小的池，随机性才落到「考哪些词」上
                    val poolIds = QuizEngine.sampleWordIds(
                        wordIds = list.map { it.wordId },
                        size = maxOf(80, _questionCountLimit),
                        seed = poolSeed,
                    )
                    poolIds.mapNotNull { DatabaseManager.getWordDetail(db, it, dbName) }
                } finally {
                    DatabaseManager.release(db)
                }
            }
        }
        // 词源都先按单词去重：错题/收藏跨词库合并时同一个词可能带不同 wordId 出现，
        // 只按 id 抽池挡不住重复题；去重后抽题、断点恢复、题量截断才用同一份词表
        val uniqueWords = QuizEngine.dedupeWords(words)
        loadedWords = uniqueWords
        originalWords = uniqueWords
        isReviewRound = false
        reported = false
        // 有可用断点就回到上次的题号，否则用同一个种子重新出题（题序随机但本轮内稳定）
        if (!tryRestore()) regenerateQuestions(poolSeed)
        loaded = true
    }

    /** 加载出错时解除加载态，避免界面一直停在空白进度圈 */
    fun resetLoadingOnFailure() {
        uiState = uiState.copy(isLoading = false)
    }

    /** 根据 fixedMode 生成题目。seed 决定题序，断点恢复时传入同一个值 */
    private fun regenerateQuestions(seed: Long = System.nanoTime()) {
        val words = loadedWords
        // 新一轮从头开始：已答题标记必须清空，否则新出的同号题会被当成重答而不计数
        answeredIndexes.clear()
        if (words.isEmpty()) {
            uiState = QuizUiState(isLoading = false, isFinished = true, selectedMode = fixedMode)
            return
        }
        val count = QuizEngine.effectiveQuestionCount(words, _questionCountLimit)
            .coerceAtLeast(1)
        // 词组模式的有效题源只有「能出成词组题」的词条：没有可用词组的词条按要求跳过，
        // 既不填占位词组、也不顶替成单词题；整批都凑不出词组时明确告知用户，而不是静默 0 题
        val phraseMode = phraseOnlyMode()
        val phraseReady = phraseMode?.let { QuizEngine.phraseReadyWordCount(words, it) }
        emptyReason = if (phraseReady == 0) {
            "当前词库没有可用词组，暂时无法进行${phraseMode?.label ?: "词组"}测验"
        } else {
            null
        }
        // 题量大于可用词数时按实际词数截断，避免为了凑题循环填充出重复题
        updateCountNotice(words)
        questions = QuizEngine.generateQuestions(
            words = words,
            count = count,
            fixedMode = fixedMode,
            allowedModes = allowedModes,
            seed = seed,
        )
        currentSeed = seed
        modeStats.clear()
        questions.groupBy { it.mode }.forEach { (mode, qs) ->
            modeStats[mode] = 0 to qs.size
        }
        uiState = if (questions.isEmpty()) {
            QuizUiState(isLoading = false, isFinished = true, selectedMode = fixedMode)
        } else {
            QuizUiState(
                isLoading = false,
                currentIndex = 0,
                totalQuestions = questions.size,
                currentQuestion = questions[0],
                modeStats = modeStats.toMap(),
                selectedMode = fixedMode,
            )
        }
        // 听音类题目必须自动发音，否则题目无解
        if (questions.isNotEmpty()) presentQuestion(questions[0])
    }

    /**
     * 用上次保存的断点恢复：同词库、同模式、同 seed 才能重建出同一套题。
     * 数据损坏或参数不匹配时返回 false，由调用方重新出题。
     */
    private suspend fun tryRestore(): Boolean {
        val raw = withContext(Dispatchers.IO) { UserManager.getQuizProgress() } ?: return false
        val obj = try {
            org.json.JSONObject(raw)
        } catch (e: Exception) {
            // 存档损坏时按重新开始处理，不能让解析异常冒到界面
            return false
        }
        if (WordSource.canonicalDb(obj.optString("dbName")) !=
            WordSource.canonicalDb(dbName)
        ) return false
        // 题型集合的版本：加入新题型会改变随机模式下的题目构成，
        // 旧断点里的已答题号与重建出来的题不再对应，必须重新出题而不是错位恢复
        if (obj.optInt("modesVersion", 0) != QUIZ_MODES_VERSION) return false
        if (obj.optString("mode") != (fixedMode?.label ?: "")) return false
        // 所选题型也必须一致：否则续做上一轮进度时会冒出用户已取消的题型
        if (obj.optString("modes", "") != allowedModesKey()) return false
        if (obj.optString("sourceKey") != (sourceKey ?: "")) return false
        // 题量校验：正常存档记录的是用户选择的题量；旧版本恢复后会把截断后的
        // 实际题数写回 requestedCount（例如选 20 题、词库只剩 14 词时存 14），
        // 这种存档在重新进入时也要能恢复，否则断点会被直接丢弃。
        val savedRequested = obj.optInt("requestedCount", 0)
        val savedCount = obj.optInt("count", 0)
        val effectiveLimit = QuizEngine.effectiveQuestionCount(loadedWords, _questionCountLimit)
        if (!QuizProgress.acceptsRequestedCount(
                savedRequested = savedRequested,
                savedCount = savedCount,
                selectedCount = _questionCountLimit,
                effectiveCount = effectiveLimit,
            )
        ) return false
        val seed = obj.optLong("seed", 0L)
        // 存档题数同样按去重后可用词数截断：词表去重后重建出的题不会多于可用词数，
        // 直接沿用同 seed + 截断题数，恢复出的题序与去重结果和新一轮完全一致
        val count = savedCount.coerceAtMost(effectiveLimit)
        val index = obj.optInt("index", 0)
        if (seed == 0L || count <= 0) return false
        updateCountNotice(loadedWords)
        val sourceIds = obj.optJSONArray("sourceIds")
            ?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        if (sourceIds.isNotEmpty()) {
            val bySourceId = loadedWords.associateBy { it.sourceId() }
            val byWordId = loadedWords.associateBy { it.wordId }
            val restored = sourceIds.mapNotNull { rawId ->
                val normalized = WordSource.canonicalSourceId(rawId)
                bySourceId[normalized] ?: byWordId[normalized]
            }
            if (restored.size == sourceIds.size) {
                // 旧存档的 sourceIds 可能自带重复词，恢复时同样去重，
                // 保证「恢复后的题序与去重结果」与新开一轮一致
                val restoredUnique = QuizEngine.dedupeWords(restored)
                loadedWords = restoredUnique
                originalWords = restoredUnique
            }
        }
        val rebuilt = QuizEngine.generateQuestions(loadedWords, count, fixedMode, allowedModes, seed = seed)
        if (rebuilt.isEmpty()) return false
        // 兼容旧存档：旧版本没有 answered 数组，只把 index 当作「下一题」位置，
        // 故 index 之前的题都视为已答，避免升级用户重答一遍已答题目。
        val answeredList = obj.optJSONArray("answered")
            ?.let { arr -> (0 until arr.length()).map { arr.optInt(it) } }
            ?: emptyList()
        answeredIndexes.clear()
        if (answeredList.isNotEmpty()) {
            answeredIndexes.addAll(answeredList.filter { it in rebuilt.indices })
        } else {
            answeredIndexes.addAll(QuizProgress.legacyAnswered(obj.optInt("index", 0), rebuilt.size))
        }
        // 断点位置：优先用保存的 index；若它落在已答过的题上，向后找第一道未答题，
        // 找不到（本轮已全部答完）就停在最后一题，此时作答不会再计入统计。
        val startIndex = QuizProgress.resumeIndex(index, rebuilt.lastIndex, answeredIndexes)
        questions = rebuilt
        currentSeed = seed
        // 这里不能把 _questionCountLimit 改成截断后的实际题数：
        // 下一轮存档会把这个值当作「用户选择题量」写入，之后重新进入时
        // 题量对不上，断点会被 tryRestore 拒绝。显示题数一直取 questions.size / totalQuestions。
        // 各模式分母来自重建后的题目；分子从存档读回并夹到 0..total。
        // 旧实现只恢复了分母、把分子一律清零，于是恢复轮出现
        // 「结果页答对 4 / 20」但「各模式表现」全是 0 的口径分裂。
        val totalsByLabel = rebuilt.groupBy { it.mode }.mapValues { it.value.size }
            .entries.associate { it.key.label to it.value }
        val savedModeRaw = obj.optJSONObject("modeCorrect")
        // 没有 modeCorrect 字段（旧存档）时保持空表，交给 consistentCorrectCount 退回聚合值；
        // 不能补出一堆 0，否则旧存档的答对数会被抹平
        val normalizedCorrect = if (savedModeRaw == null) {
            emptyMap()
        } else {
            val raw = totalsByLabel.keys.associateWith { savedModeRaw.optInt(it, 0) }
            QuizProgress.normalizeModeCorrect(raw, totalsByLabel)
        }
        modeStats.clear()
        rebuilt.groupBy { it.mode }.forEach { (mode, qs) ->
            modeStats[mode] = (normalizedCorrect[mode.label] ?: 0) to qs.size
        }
        val aggregateCorrect = QuizProgress.consistentCorrectCount(
            normalizedCorrect,
            obj.optInt("correct", 0),
            rebuilt.size,
        )
        val wrongKeys = obj.optJSONArray("wrongSourceIds")
            ?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }
            ?: obj.optJSONArray("wrongIds")
                ?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }
            ?: emptyList()
        val wantedWrong = wrongKeys.map(WordSource::canonicalSourceId).toSet()
        val wantedWordIds = wrongKeys.filter { WordSource.parseId(it) == null }.toSet()
        val wrongDetails = rebuilt.map { it.word }
            .filter { it.sourceId() in wantedWrong || it.wordId in wantedWordIds }
            .distinctBy { it.sourceId() }

        // ── 反馈卡与重答：历史缺陷的修复点 ──────────────────────────────
        // savedIndex 是存档时的「当前显示题号」，它和恢复点相同时说明用户就停在这道题上。
        val savedIndex = index.coerceIn(0, rebuilt.lastIndex)
        val savedKind = QuizProgress.decodeAnswerKind(obj.optString("answerKind", ""))
        val answeredAtResume = startIndex in answeredIndexes
        val restoreFeedback = QuizProgress.shouldRestoreFeedback(
            savedIndex = savedIndex,
            resumeIndex = startIndex,
            answered = answeredAtResume,
            hasSavedKind = savedKind != null,
        )
        if (QuizProgress.shouldReopenAnswered(
                savedIndex = savedIndex,
                resumeIndex = startIndex,
                answered = answeredAtResume,
                hasSavedKind = savedKind != null,
            )
        ) {
            // 旧存档没记反馈类型：把这道题重新开放作答。
            // 否则界面上是「未作答」外观、状态里却算已答，用户作答会被静默丢弃
            // （界面显示答对，FSRS 零写入、本轮统计不加）。
            answeredIndexes.remove(startIndex)
        }
        val restoredResult = if (restoreFeedback) {
            decodeAnswerResult(
                kind = savedKind,
                question = rebuilt[startIndex],
                savedOption = obj.optString("answerOption", ""),
                savedSpelling = obj.optString("spellingInput", ""),
                savedTip = obj.optString("answerTip", ""),
            )
        } else {
            AnswerResult.Idle
        }
        val hasFeedback = restoredResult !is AnswerResult.Idle
        uiState = QuizUiState(
            isLoading = false,
            currentIndex = startIndex,
            totalQuestions = rebuilt.size,
            currentQuestion = rebuilt[startIndex],
            answerResult = restoredResult,
            spellingInput = if (hasFeedback) obj.optString("spellingInput", "") else "",
            correctCount = aggregateCorrect,
            // 错题数同样按「已答 - 答对」推导，保证顶栏与结果页口径一致；
            // 旧实现照抄存档字段，与校正后的答对数可能对不上
            wrongCount = (answeredIndexes.size - aggregateCorrect).coerceIn(0, rebuilt.size),
            wrongWords = wrongDetails,
            selectedOption = if (hasFeedback) {
                obj.optString("answerOption", "").ifBlank { null }
            } else {
                null
            },
            modeStats = modeStats.toMap(),
            selectedMode = fixedMode,
            reportAnswered = false,
        )
        // 恢复出来的题同样要发声：听音题不出声就无解，例句题不出声计时不会开始
        if (restoredResult is AnswerResult.Idle) presentQuestion(rebuilt[startIndex])
        return true
    }

    /**
     * 把断点里的反馈类型还原成 UI 反馈对象。
     * 正确答案由重建后的题目提供，用户作答内容来自存档（选项 / 拼写输入 / 提示文案）。
     */
    private fun decodeAnswerResult(
        kind: SavedAnswerKind?,
        question: QuizQuestion,
        savedOption: String,
        savedSpelling: String,
        savedTip: String,
    ): AnswerResult = when (kind) {
        null -> AnswerResult.Idle
        SavedAnswerKind.CORRECT -> AnswerResult.Correct
        SavedAnswerKind.ALMOST_CORRECT -> AnswerResult.AlmostCorrect(tip = savedTip)
        SavedAnswerKind.SKIPPED -> AnswerResult.Skipped(markedWrong = true)
        SavedAnswerKind.WRONG -> AnswerResult.Wrong(
            userAnswer = savedOption.ifBlank { savedSpelling },
            correct = question.correctAnswer,
        )
    }

    /** 所选题型集合的稳定指纹，用于断点校验与存档比对 */
    private fun allowedModesKey(): String = allowedModes.map { it.label }.sorted().joinToString(",")

    /**
     * 保存断点：答题与切题后调用，进程被杀也能接着做。
     *
     * 旧实现保存的是 `currentIndex + 1` 再 `coerceIn(0, lastIndex)`：
     * 最后一题作答后会被压回 lastIndex，恢复后重答同一题并二次上报；
     * 其它位置又因 exitQuiz 的重复保存而错位，表现为「恢复点固定回退一题」。
     * 现在保存的是「当前显示的题号」+「已作答题号集合」，恢复后既不会回退，
     * 也不会在已上报的题上重复计入。
     */
    fun persistProgress() {
        if (!loaded || isReviewRound || questions.isEmpty() || uiState.isFinished) return
        val json = org.json.JSONObject().apply {
            put("dbName", dbName)
            put("mode", fixedMode?.label ?: "")
            put("modes", allowedModesKey())
            put("modesVersion", QUIZ_MODES_VERSION)
            put("sourceKey", sourceKey ?: "")
            put("requestedCount", _questionCountLimit)
            put("count", questions.size)
            put("seed", currentSeed)
            put("index", uiState.currentIndex.coerceIn(0, questions.lastIndex))
            put("answered", org.json.JSONArray(answeredIndexes.sorted()))
            put("correct", uiState.correctCount)
            put("wrong", uiState.wrongCount)
            // 上一题的反馈类型与作答内容：不落盘的话，页面重建/进程被杀后恢复
            // 会退化成「题目未作答」外观，反馈卡消失且再作答会被判成重答丢掉。
            put("answerKind", QuizProgress.encodeAnswerKind(uiState.answerResult))
            put("answerOption", uiState.selectedOption ?: "")
            put("spellingInput", uiState.spellingInput)
            put("answerTip", (uiState.answerResult as? AnswerResult.AlmostCorrect)?.tip ?: "")
            // 各模式答对数：与「答对 X / Y」同源落盘，恢复后两个口径仍一致
            put(
                "modeCorrect",
                org.json.JSONObject().apply {
                    modeStats.forEach { (mode, stat) -> put(mode.label, stat.first) }
                },
            )
            put("wrongIds", org.json.JSONArray(uiState.wrongWords.map { it.wordId }))
            put(
                "wrongSourceIds",
                org.json.JSONArray(uiState.wrongWords.map { it.sourceId() }.distinct()),
            )
            put("sourceIds", org.json.JSONArray(loadedWords.map { it.sourceId() }))
        }.toString()
        UserManager.saveQuizProgress(json)
    }

    /** 调整下一轮题量；当前轮的题目与断点保持不变 */
    fun setQuestionCount(count: Int) {
        require(count > 0) { "题量必须大于 0" }
        pendingQuestionCountLimit = if (count == _questionCountLimit) null else count
    }

    /**
     * 是否需要自动发音。
     *
     * 旧实现漏掉了 AudioSpelling（听音拼写）：题干写着「请听发音拼写单词」，
     * 却从不自动播放，而该题又没有音标提示，重播按钮在无音标时也不显示 ——
     * 抽到这道题直接无解，只能瞎填。
     */
    private fun shouldAutoSpeak(mode: QuizMode): Boolean = when {
        // 词组题的题面是整个词组，播放器只会读主词：读音与题面不符，
        // 还会把词组里的核心单词念出来，等于提前给提示。词组题一律不自动发音。
        mode.isPhraseMode -> false
        // 例句题朗读的是整条例句，由 [presentQuestion] 交给例句朗读器，不走单词发音
        mode.isSentenceMode -> false
        else -> autoPlayAudio || mode is QuizMode.AudioSelect || mode is QuizMode.AudioSpelling
    }

    /**
     * 把一道题呈现出来：需要出声的题型在这里发声。
     *
     * 例句听力题必须听完句子再作答，听清句子之前的停留不属于思考时间，
     * 因此朗读期间 [QuizUiState.speechReady] 保持 false，朗读结束或失败才置 true，
     * 界面侧的计时器据此开始累计。
     */
    private fun presentQuestion(question: QuizQuestion) {
        if (!question.mode.isSentenceMode) {
            uiState = uiState.copy(speechReady = true, speechFailed = false)
            if (shouldAutoSpeak(question.mode)) speakWordAudio(question)
            return
        }
        speakSentence(question)
    }

    /** 朗读当前题的例句；例句还没生成出来时等生成完成后再读 */
    private fun speakSentence(question: QuizQuestion) {
        val text = question.sentence
        if (text.isNullOrBlank()) {
            sentenceSpeechToken++
            uiState = uiState.copy(speechReady = false, speechFailed = false)
            return
        }
        uiState = uiState.copy(speechReady = false, speechFailed = false)
        val token = ++sentenceSpeechToken
        pronunciationPlayer.speak(text, type = 2) { success ->
            // 播放回调在主线程触发，与 dispatch 同线程；不要在这里再抢 stateLock，
            // 否则播放器内部锁与状态锁存在反向获取的死锁风险。
            if (token != sentenceSpeechToken) return@speak
            val current = uiState.currentQuestion ?: return@speak
            // 回调可能晚于切题到达：题已经换掉时不能把新题的计时提前放开
            if (current.id != question.id || current.sentence != text) return@speak
            uiState = uiState.copy(speechReady = true, speechFailed = !success)
        }
    }

    /**
     * 当前题缺例句时向本地模型要一条。
     *
     * 词库例句优先；没有时先读缓存，未命中才走 [EmbeddedAiHost] 生成并写回同一份提示缓存。
     * 生成超时、模型不可用或输出里挑不出含目标词的句子时，把当前题标记为失败，
     * 界面给出重试与跳过，不会让用户卡在一道无解题上。
     */
    suspend fun ensureSentence() {
        val question = uiState.currentQuestion ?: return
        // 门禁统一走 SentenceGate：题型、已有例句、上次失败、同题重复进入都在这里拦，
        // 判定是纯函数，单测可固定「失败后不自动重试、手动重试能再发起」的行为
        val requestKey = SentenceGate.requestKey(currentSeed, uiState.currentIndex, question.word.wordId)
        val decision = SentenceGate.decide(
            isSentenceMode = question.mode.isSentenceMode,
            sentence = question.sentence,
            failed = question.sentenceFailed,
            lastRequestKey = sentenceRequestKey,
            requestKey = requestKey,
        )
        if (decision == SentenceGate.Decision.SKIP) return
        sentenceRequestKey = requestKey

        val ownerDb = question.word.dbName?.takeIf { it.isNotBlank() } ?: dbName
        val cacheKey = EmbeddedTipPolicy.sentenceKey(ownerDb, question.word.wordId)
        val cached = withContext(Dispatchers.IO) { EmbeddedTipCache.read(context, cacheKey) }
        val cachedText = SentenceGate.cachedOrNull(cached?.text, question.word.headWord)
        if (cachedText != null) {
            dispatch(QuizIntent.UpdateSentence(cachedText, SentenceSource.LOCAL_AI))
            return
        }
        // 模型未就绪时不空等一次完整超时，直接进入可操作的失败态，
        // 用户可以重新生成、跳过，或把本题改成听音辨意
        if (EmbeddedAiHost.availability(context) != EmbeddedAiAvailability.AVAILABLE) {
            dispatch(QuizIntent.SentenceFailed)
            return
        }
        val raw = EmbeddedAiHost.generate(
            context = context,
            messages = EmbeddedPrompts.sentenceGen(
                headWord = question.word.headWord,
                translation = EmbeddedPrompts.summarizeTranslation(question.word),
            ),
            timeoutMillis = EmbeddedTipPolicy.timeoutMillis(EmbeddedTipKind.SENTENCE_GEN),
        )
        val cleaned = SentenceGate.generatedOrEmpty(raw, question.word.headWord)
        if (cleaned.isEmpty()) {
            dispatch(QuizIntent.SentenceFailed)
            return
        }
        withContext(Dispatchers.IO) {
            EmbeddedTipCache.write(
                context,
                EmbeddedTipEntry(
                    key = cacheKey,
                    kind = EmbeddedTipKind.SENTENCE_GEN.name,
                    text = cleaned,
                    day = EmbeddedTipPolicy.dayStamp(System.currentTimeMillis()),
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
        dispatch(QuizIntent.UpdateSentence(cleaned, SentenceSource.LOCAL_AI))
    }

    /** 把生成好的例句写进当前题并开始朗读 */
    private fun handleUpdateSentence(text: String, source: SentenceSource) {
        val current = uiState.currentQuestion ?: return
        if (!current.mode.isSentenceMode) return
        if (!current.sentence.isNullOrBlank()) return
        val updated = current.copy(
            sentence = text,
            sentenceLoading = false,
            sentenceFailed = false,
            sentenceSource = source,
        )
        questions = questions.map { if (it.id == updated.id) updated else it }
        uiState = uiState.copy(currentQuestion = updated, speechFailed = false)
        speakSentence(updated)
    }

    /** 例句生成失败：放开计时，让用户可以跳过本题 */
    private fun handleSentenceFailed() {
        val current = uiState.currentQuestion ?: return
        if (!current.mode.isSentenceMode) return
        if (!current.sentence.isNullOrBlank()) return
        val updated = current.copy(sentenceLoading = false, sentenceFailed = true)
        questions = questions.map { if (it.id == updated.id) updated else it }
        uiState = uiState.copy(
            currentQuestion = updated,
            speechReady = true,
            speechFailed = false,
        )
    }

    /**
     * 例句不可用时的降级：保留同一组中文释义选项，改为播放单词发音。
     * 题型统计按实际作答的听音辨意记录，避免把降级题算成例句听力。
     */
    private fun handleFallbackToAudio() {
        val current = uiState.currentQuestion ?: return
        if (!current.mode.isSentenceMode) return
        val updated = current.copy(
            mode = QuizMode.AudioSelect,
            promptText = "请听发音，选择正确释义",
            sentence = null,
            sentenceCn = null,
            sentenceLoading = false,
            sentenceFailed = false,
            sentenceSource = SentenceSource.NONE,
        )
        questions = questions.map { if (it.id == updated.id) updated else it }
        uiState = uiState.copy(
            currentQuestion = updated,
            speechReady = true,
            speechFailed = false,
        )
        speakWordAudio(updated)
    }

    /** 重试：清掉失败标记并允许再次发起生成 */
    private fun handleRetrySentence() {
        val current = uiState.currentQuestion ?: return
        if (!current.mode.isSentenceMode) return
        if (!current.sentence.isNullOrBlank()) return
        val updated = current.copy(sentenceLoading = true, sentenceFailed = false)
        questions = questions.map { if (it.id == updated.id) updated else it }
        uiState = uiState.copy(currentQuestion = updated, speechFailed = false)
        sentenceRequestKey = null
    }

    /** 处理意图 */
    fun dispatch(intent: QuizIntent) {
        // 修复（quiz H-1）：各 handleXxx 都是「读 uiState → 判断 → 写 uiState」的
        // 非原子序列。答题页存在多个入口并发派发意图（点击选项、软键盘提交、
        // 计时协程超时提交、动画过渡期旧按钮）。两次调用同时读到 answerResult=Idle
        // 时会各自加一次分并各插一条错题，表现为得分虚高、错题重复、
        // 甚至 currentIndex 被连跳。这里用一把锁把整段状态迁移串行化。
        synchronized(stateLock) {
            when (intent) {
                is QuizIntent.SelectOption -> handleSelectOption(intent.option)
                is QuizIntent.UpdateSpelling -> handleUpdateSpelling(intent.input)
                is QuizIntent.SubmitSpelling -> handleSubmitSpelling()
                is QuizIntent.NextQuestion -> handleNextQuestion()
                is QuizIntent.ReplayAudio -> handleReplayAudio()
                is QuizIntent.SkipQuestion -> handleSkip(intent.markWrong)
                is QuizIntent.Restart -> handleRestart()
                is QuizIntent.ReviewWrong -> handleReviewWrong()
                is QuizIntent.UpdateSentence -> handleUpdateSentence(intent.text, intent.source)
                is QuizIntent.SentenceFailed -> handleSentenceFailed()
                is QuizIntent.RetrySentence -> handleRetrySentence()
                is QuizIntent.FallbackToAudio -> handleFallbackToAudio()
            }
        }
    }

    private fun handleSelectOption(option: String) {
        val q = uiState.currentQuestion ?: return
        if (uiState.answerResult !is AnswerResult.Idle) return
        // 该题在断点里已上报过（重答场景）：允许作答看反馈，但不再计入统计与上报
        val repeatAnswer = !answeredIndexes.add(uiState.currentIndex)
        val isCorrect = option == q.correctAnswer
        val result = if (isCorrect) AnswerResult.Correct
        else AnswerResult.Wrong(userAnswer = option, correct = q.correctAnswer)
        if (!repeatAnswer) {
            updateStats(q.mode, isCorrect)
            markReportPending()
        }
        uiState = uiState.copy(
            answerResult = result,
            selectedOption = option,
            reportAnswered = !repeatAnswer,
            correctCount = uiState.correctCount + if (isCorrect && !repeatAnswer) 1 else 0,
            wrongCount = uiState.wrongCount + if (!isCorrect && !repeatAnswer) 1 else 0,
            streak = when {
                repeatAnswer -> uiState.streak
                isCorrect -> uiState.streak + 1
                else -> 0
            },
            wrongWords = if (isCorrect || repeatAnswer) uiState.wrongWords else uiState.wrongWords + q.word,
        )
        persistProgress()
    }

    private fun handleUpdateSpelling(input: String) {
        if (uiState.answerResult !is AnswerResult.Idle) return
        uiState = uiState.copy(spellingInput = input)
    }

    private fun handleSubmitSpelling() {
        val q = uiState.currentQuestion ?: return
        if (uiState.answerResult !is AnswerResult.Idle) return
        val repeatAnswer = !answeredIndexes.add(uiState.currentIndex)
        val result = QuizEngine.checkSpelling(uiState.spellingInput, q.correctAnswer)
        val isCorrect = result is AnswerResult.Correct || result is AnswerResult.AlmostCorrect
        if (!repeatAnswer) {
            updateStats(q.mode, isCorrect)
            markReportPending()
        }
        uiState = uiState.copy(
            answerResult = result,
            selectedOption = uiState.spellingInput,
            reportAnswered = !repeatAnswer,
            correctCount = uiState.correctCount + if (isCorrect && !repeatAnswer) 1 else 0,
            wrongCount = uiState.wrongCount + if (!isCorrect && !repeatAnswer) 1 else 0,
            streak = when {
                repeatAnswer -> uiState.streak
                isCorrect -> uiState.streak + 1
                else -> 0
            },
            wrongWords = if (isCorrect || repeatAnswer) uiState.wrongWords else uiState.wrongWords + q.word,
        )
        persistProgress()
    }

    private fun handleNextQuestion() {
        // 防重复提交：反馈卡的 AnimatedContent 在退出过渡期间旧按钮仍可点击，
        // 若此时再次触发会让 currentIndex 连跳、跳过整道题并使统计错乱。
        // 只有「已作答」（answerResult != Idle）时才允许切到下一题。
        if (uiState.isFinished || uiState.answerResult is AnswerResult.Idle) return
        val next = uiState.currentIndex + 1
        if (next >= uiState.totalQuestions) {
            uiState = uiState.copy(isFinished = true)
            // 本轮已完成，断点不再有意义
            UserManager.clearQuizProgress()
            return
        }
        val nextQ = questions[next]
        uiState = uiState.copy(
            currentIndex = next,
            currentQuestion = nextQ,
            answerResult = AnswerResult.Idle,
            spellingInput = "",
            selectedOption = null,
        )
        presentQuestion(nextQ)
        persistProgress()
    }

    private fun handleReplayAudio() {
        val q = uiState.currentQuestion ?: return
        // 例句题重播的是整条例句，其余题型重播单词发音
        if (q.mode.isSentenceMode) {
            speakSentence(q)
            return
        }
        // 传英文单词（correctAnswer 在 AudioSelect 模式下是中文释义，有道 API 不支持）
        speakWordAudio(q)
    }

    /** 朗读单词发音并把失败状态写入界面；单词音频不阻塞答题计时 */
    private fun speakWordAudio(question: QuizQuestion) {
        uiState = uiState.copy(speechReady = true, speechFailed = false)
        pronunciationPlayer.speak(question.word.headWord, type = 2) { success ->
            if (uiState.currentQuestion?.id == question.id) {
                uiState = uiState.copy(speechReady = true, speechFailed = !success)
            }
        }
    }

    /**
     * 主动跳过本题。
     *
     * 跳过＝没答上来，一律计入错误计数并写入错题本。
     * 旧实现区分「仅跳过」与「我不会」两个按钮，普通跳过既不计数也不进错题本，
     * 实测连跳 19 题后错误数仍为 0、错题本无新增，用户无法靠跳过暴露薄弱词。
     */
    private fun handleSkip(@Suppress("UNUSED_PARAMETER") markWrong: Boolean) {
        val q = uiState.currentQuestion ?: return
        if (uiState.answerResult !is AnswerResult.Idle) return
        val repeatAnswer = !answeredIndexes.add(uiState.currentIndex)
        if (!repeatAnswer) {
            updateStats(q.mode, false)
            markReportPending()
        }
        uiState = uiState.copy(
            answerResult = AnswerResult.Skipped(markedWrong = true),
            reportAnswered = !repeatAnswer,
            streak = if (repeatAnswer) uiState.streak else 0,
            wrongCount = uiState.wrongCount + if (repeatAnswer) 0 else 1,
            wrongWords = if (repeatAnswer) uiState.wrongWords else uiState.wrongWords + q.word,
        )
        persistProgress()
    }

    /**
     * 再来一轮：回到**初始词源**重新出题。
     *
     * 旧实现把「当前这一轮的题目词」当成新词源，于是走完错题回顾之后再点
     * 再来一轮，词库就被永久替换成那几道错题，再也回不到完整词库。
     */
    private fun handleRestart() {
        loadedWords = originalWords
        isReviewRound = false
        reported = false
        pendingQuestionCountLimit?.let { _questionCountLimit = it }
        pendingQuestionCountLimit = null
        // 新一轮从头开始，旧断点作废
        UserManager.clearQuizProgress()
        regenerateQuestions()
    }

    private fun handleReviewWrong() {
        // 错题本条目只存词条本身，phrases 永远为空；词组题的题面与选项全靠词组，
        // 不回填词组的话固定词组模式在回顾轮里一道题都出不来。这里按 dbName + wordId 回读音库词组。
        val wrong = hydratePhrases(wrongWordsFromBook())
        if (wrong.isEmpty()) {
            uiState = uiState.copy(isFinished = true)
            return
        }
        val count = wrong.size.coerceAtLeast(1)
        questions = QuizEngine.generateQuestions(wrong, count, fixedMode = fixedMode, allowedModes = allowedModes)
        loadedWords = questions.map { it.word }.distinctBy { it.sourceId() }.ifEmpty { wrong }
        // 词组轮次在回顾里同样只认带可用词组的词条；一个都没有时给出原因，不让用户面对空题页
        val reviewPhraseMode = phraseOnlyMode()
        emptyReason = if (reviewPhraseMode != null && questions.isEmpty()) {
            "这些错题在词库里没有可用词组，暂时无法进行${reviewPhraseMode.label}回顾"
        } else {
            null
        }
        // 回顾轮不参与打卡统计，也不允许再次上报
        isReviewRound = true
        answeredIndexes.clear()
        modeStats.clear()
        questions.groupBy { it.mode }.forEach { (mode, qs) ->
            modeStats[mode] = 0 to qs.size
        }
        uiState = QuizUiState(
            isLoading = false,
            currentIndex = 0,
            totalQuestions = questions.size,
            // 生成器理论上不会返回空，但空了也不能越界取 questions[0]
            currentQuestion = questions.firstOrNull(),
            modeStats = modeStats.toMap(),
            selectedMode = fixedMode,
        )
        if (questions.isEmpty()) {
            uiState = uiState.copy(isFinished = true)
            return
        }
        presentQuestion(questions[0])
    }

    private fun updateStats(mode: QuizMode, correct: Boolean) {
        val (correctCount, total) = modeStats[mode] ?: (0 to 0)
        modeStats[mode] = (correctCount + if (correct) 1 else 0) to total
        uiState = uiState.copy(modeStats = modeStats.toMap())
    }

    fun speak(word: String, type: Int = 2) = pronunciationPlayer.speak(word, type)

    /** 释放播放器与例句朗读器。必须在页面销毁时调用 */
    fun release() {
        pronunciationPlayer.release()
    }

    /** 一轮测验的结果快照，供完成时上报打卡与刷题记录 */
    data class FinishReport(
        val correctCount: Int,
        val totalQuestions: Int,
        val wrongCount: Int,
        /**
         * 本轮题目涉及的单词去重数。
         * 小题库会循环出词（同一单词可能被出成多道不同题型），
         * 若直接把总题数当「学习单词数」累加，学习单词会被重复计数虚增。
         */
        val distinctWordCount: Int,
        /** 本轮答错的单词，用于写入错题本与结果页快捷入口 */
        val wrongWords: List<WordDetail>,
    )

    /** 去重后的错题数（小题库会循环出词，同一词可能被错多次） */
    fun distinctWrongCount(): Int = wrongSourceIds().size

    /**
     * 取走「完成上报」许可，同一轮只会成功一次。
     *
     * 旧实现在 UI 侧用 `LaunchedEffect(uiState.isFinished)` 上报，而 isFinished
     * 会在「进入错题回顾」「空词库直接结束」等路径上被反复置为 true，
     * 于是打卡数据与刷题记录被重复累加 —— CheckInManager.accumulate 是纯累加，
     * 无法区分主轮与回顾轮，统计结果虚高且不可恢复。
     *
     * @return 需要上报时返回结果快照，否则返回 null
     */
    fun consumeFinishReport(): FinishReport? {
        val report = peekFinishReport() ?: return null
        commitFinishReport()
        return report
    }

    /**
     * 两段式第一步：只读取本轮完成快照，不置上报标记。
     * 打卡（CheckInManager）与刷题记录（saveQuizRecord）都要先落盘成功，
     * 再调 [commitFinishReport]；旧实现先置 reported=true 再写盘，
     * 协程被取消时打卡与刷题记录永久丢失且无法重试。
     */
    fun peekFinishReport(): FinishReport? {
        if (reported) return null
        if (!uiState.isFinished) return null
        if (isReviewRound) return null
        val total = uiState.totalQuestions
        if (total <= 0) return null      // 空词库不产生打卡记录
        val wrong = wrongWordsFromBook()
        return FinishReport(
            correctCount = uiState.correctCount,
            totalQuestions = total,
            wrongCount = wrong.size,
            distinctWordCount = questions.map { it.word }.distinctBy { it.sourceId() }.size,
            wrongWords = wrong,
        )
    }

    /** 两段式第二步：打卡与刷题记录写盘成功后提交，之后不再重复上报 */
    fun commitFinishReport() {
        reported = true
    }

    private companion object {
        /**
         * 题型集合的版本号，写进断点。
         *
         * 题型集合一旦变化（新增或删除题型），随机模式下的题目构成随之改变，
         * 旧断点里的已答题号与按同一 seed 重建出的题不再对应；版本号不同就重新出题，
         * 避免恢复后把已答题与未答题对错位。
         */
        const val QUIZ_MODES_VERSION = 2
    }
}
