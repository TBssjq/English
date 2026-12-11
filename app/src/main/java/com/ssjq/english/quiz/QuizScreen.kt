package com.ssjq.english.quiz

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.backdrops.layerBackdrop
import com.ssjq.english.ui.glass.LocalAppBackdrop
import com.ssjq.english.ui.common.LiquidGlassDialog
import com.ssjq.english.ui.glass.glassTopBar
import com.ssjq.english.ui.glass.glassTopBarColors
import com.ssjq.english.data.AnswerSource
import com.ssjq.english.data.AnswerTimer
import com.ssjq.english.data.CheckInManager
import com.ssjq.english.data.ReviewScheduler
import com.ssjq.english.data.StudyPaceMatcher
import com.ssjq.english.data.WordDetail
import com.ssjq.english.ai.embed.EmbeddedAskContext
import com.ssjq.english.ai.embed.EmbeddedPrompts
import com.ssjq.english.ui.embed.EmbeddedAskDialog
import com.ssjq.english.ui.embed.PreloadFeatureContent
import com.ssjq.english.ui.embed.StudyFeatureMatchBar
import com.ssjq.english.ui.embed.rememberCoreAiAvailability
import com.ssjq.english.ui.motion.MochiMotionTokens
import com.ssjq.english.data.UserLibrary
import com.ssjq.english.data.WordEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun modeFromString(mode: String?): QuizMode? = when (mode) {
    "EnSelectCn" -> QuizMode.EnSelectCn
    "CnSelectEn" -> QuizMode.CnSelectEn
    "AudioSelect" -> QuizMode.AudioSelect
    "Spelling" -> QuizMode.Spelling
    "AudioSpelling" -> QuizMode.AudioSpelling
    // 词组双向题型：路由字符串与 QuizMode 子类名保持一致，便于导航参数直接透传
    "PhraseEnSelectCn" -> QuizMode.PhraseEnSelectCn
    "PhraseCnSelectEn" -> QuizMode.PhraseCnSelectEn
    "SentenceSelect" -> QuizMode.SentenceSelect
    else -> null
}

/**
 * 测验页入口：
 * @param dbName 词库名
 * @param questionCount 题目数量
 * @param sourceWords 可选：自定义词源（为空时从词库取前 80 词）
 * @param onBack 返回
 */
/**
 * 同一组出题参数对应的测验状态缓存。
 * 从测验页点「查看单词」再返回时 Compose 会重建页面，不复用状态就会重新出题，
 * 把用户送回第 1 题。最多保留 8 轮，避免长会话持续累积。
 */
private object QuizStateCache {
    // 只保留当前与上一轮：一轮含上百个完整词条，留太多会明显占内存
    private val states = object : LinkedHashMap<String, QuizState>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, QuizState>?) = size > 2
    }

    fun get(key: String): QuizState? = states[key]

    fun put(key: String, state: QuizState) {
        states[key] = state
    }

    fun remove(key: String) {
        states.remove(key)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizScreen(
    dbName: String,
    questionCount: Int = 20,
    /** 模式名：null/空=随机，"EnSelectCn"/"CnSelectEn"/"AudioSelect"/"Spelling"=固定 */
    mode: String? = null,
    /** 随机模式下允许出现的题型（label 列表，空 = 全部题型），疯狂刷题自选题型的入口 */
    allowedModes: List<String> = emptyList(),
    sourceWords: List<WordDetail> = emptyList(),
    /** 疯狂刷题题源标识，用于断点续做 */
    sourceKey: String? = null,
    onBack: () -> Unit,
    /** 从结果页打开某个单词的卡片：参数为词库名与 wordId */
    onOpenWord: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val routeSourceKey = sourceKey
    val fixedMode = remember(mode) { modeFromString(mode) }
    // 题型白名单：把 label 还原成模式集合，供 QuizState 在随机时限定题型
    val allowedModeSet = remember(allowedModes) {
        if (allowedModes.isEmpty()) emptySet() else allowedModes.mapNotNull { QuizMode.fromLabel(it) }.toSet()
    }
    // key 必须带上出题参数：旧实现无 key，同一路由复用换词库/换题量时
    // 会继续沿用上一轮的 QuizState，出的还是旧词库的题
    // 不要用整个 sourceWords 列表做 key：List.equals 会逐元素深度比较，
    // 疯狂刷题最多 100 个深嵌套 WordDetail，每次重组都要跑一次 O(n·depth) 比较。
    // 用「数量 + 首尾 wordId」作为轻量且足够唯一的 key。
    val stateKey = remember(
        dbName,
        questionCount,
        sourceWords.size,
        sourceWords.firstOrNull()?.wordId,
        sourceWords.lastOrNull()?.wordId,
        fixedMode,
        allowedModeSet,
        routeSourceKey,
    ) {
        listOf(
            routeSourceKey.orEmpty(),
            dbName,
            questionCount.toString(),
            sourceWords.size.toString(),
            sourceWords.firstOrNull()?.wordId.orEmpty(),
            sourceWords.lastOrNull()?.wordId.orEmpty(),
            fixedMode?.label ?: "random",
            allowedModeSet.map { it.label }.sorted().joinToString(",").ifEmpty { "all-modes" },
        ).joinToString("|")
    }
    val state = remember(stateKey) {
        QuizStateCache.get(stateKey)?.also { cached ->
            // 缓存复用（离开测验页后再次进入、或从单词详情返回）：若上一轮停在
            // 已作答的题上，先前进到下一道未答题并清掉反馈态。
            // 必须在这里（composition 阶段）收敛：一旦进入 Effect 阶段，
            // answerResult / reportAnswered 都还不是初始值，会把同一题再上报一次 FSRS。
            cached.settleReusedAnswer()
        } ?: QuizState(
            context = context.applicationContext,
            dbName = dbName,
            sourceWords = sourceWords,
            questionCount = questionCount,
            fixedMode = fixedMode,
            allowedModes = allowedModeSet,
            // 自动发音是用户偏好，跨轮次保留
            autoPlayAudio = UserLibrary.autoPlayAudioEnabled(),
            sourceKey = routeSourceKey,
        ).also { QuizStateCache.put(stateKey, it) }
    }

    /**
     * 打开单词详情。疯狂刷题传入的 dbName 是占位符，必须使用词条自带的真实词库名，
     * 否则详情页会去打开不存在的词库而闪退。
     */
    fun openWordDetail(word: WordDetail) {
        val target = word.dbName?.takeIf { it.isNotBlank() && it != "crazy_quiz" }
        if (target == null) {
            android.widget.Toast.makeText(
                context,
                "该单词缺少词库信息，暂时无法打开",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return
        }
        onOpenWord(target, word.wordId)
    }

    val uiState = state.uiState
    LaunchedEffect(state) {
        try {
            state.load()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            state.resetLoadingOnFailure()
            Toast.makeText(context, "测验加载失败，请返回重试", Toast.LENGTH_SHORT).show()
        }
    }

    // 离开页面时释放播放器，否则 MediaPlayer 会随 Activity 一起泄漏
    DisposableEffect(state) {
        onDispose { state.release() }
    }

    var favoriteToggle by remember { mutableStateOf(0) }
    var isCurrentFavorite by remember { mutableStateOf(false) }
    LaunchedEffect(state, uiState.currentQuestion, favoriteToggle) {
        val word = uiState.currentQuestion?.word ?: return@LaunchedEffect
        val ownerDb = word.dbName?.takeIf { it.isNotBlank() && it != "crazy_quiz" } ?: dbName
        val favorite = withContext(Dispatchers.IO) {
            UserLibrary.isFavorite(ownerDb, word.wordId)
        }
        isCurrentFavorite = favorite
    }
    // 答过题后退出需要确认，避免误触丢失本轮进度
    var showExitConfirm by remember { mutableStateOf(false) }

    /** 退出测验：先落盘断点，再丢掉内存缓存，下次进入只能从持久化进度恢复 */
    fun exitQuiz() {
        state.persistProgress()
        QuizStateCache.remove(stateKey)
        onBack()
    }
    // 全应用共享的背景采样层
    val liquidBackdrop = LocalAppBackdrop.current
    // 就地提问上下文：点击「就这题问 AI」后把当前题带入，不跳独立对话页
    var askContext by remember { mutableStateOf<EmbeddedAskContext?>(null) }
    // 例句听力题是否显示例句文本：用户偏好，切换后立即作用于当前题目
    var sentenceVisible by remember { mutableStateOf(UserLibrary.sentenceVisibleEnabled()) }
    // 本会话的做题速度与正确率统计，用于匹配功能推荐；随测验状态键重置
    var sessionGraded by remember(stateKey) { mutableStateOf(0) }
    var sessionCorrect by remember(stateKey) { mutableStateOf(0) }
    var sessionDurationTotalMs by remember(stateKey) { mutableStateOf(0L) }

    // 每道题只看前台停留时间：题目出现开始计时，页面进入后台暂停，回到前台继续累计
    val answerTimer = remember(stateKey) { AnswerTimer() }
    // 换题：清零重新开始；例句听力题此时例句还没读完，先暂停，等朗读结束再累计
    LaunchedEffect(uiState.currentIndex, uiState.currentQuestion?.id) {
        answerTimer.restart()
        if (!uiState.speechReady) answerTimer.pause()
    }
    // 朗读结束：只在未计时时接上，重播不会再把已经累计的时间清零
    LaunchedEffect(uiState.currentQuestion?.id, uiState.speechReady) {
        if (uiState.speechReady) answerTimer.resume()
    }
    // 例句听力题：词库没有可用例句时向本地模型要一条，重试会重新触发
    LaunchedEffect(
        uiState.currentQuestion?.id,
        uiState.currentQuestion?.sentenceLoading,
        uiState.currentQuestion?.sentenceFailed,
    ) {
        state.ensureSentence()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // ON_PAUSE 覆盖解析弹窗、切其它 App；ON_STOP 覆盖熄屏/被完全遮挡。
                // 两个事件都要暂停，熄屏后无人值守的长停留才不会算进答题耗时。
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> answerTimer.pause()
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> answerTimer.resume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            answerTimer.pause()
        }
    }

    // 疯狂刷题从断点键推出题源：crazy|wrong、crazy|favorite、crazy|library|词库名
    val crazySource = routeSourceKey
        ?.takeIf { it.startsWith("crazy|") }
        ?.split("|")
        ?.getOrNull(1)
        ?.uppercase()

    // 每题作答立即写入复习调度：正确性、耗时、题型一起进入同一份状态，
    // 中途退出也不会丢掉已答题目的数据。
    // 是否已上报由 QuizState 内部的一次性闸门判定：页面重建、状态缓存复用都会让
    // 本 Effect 重新触发，只靠 key 变化（answerResult/currentIndex/reportAnswered
    // 在复用后全都不是初始值）会在用户尚未作答时二次写入 FSRS。
    LaunchedEffect(uiState.answerResult, uiState.currentIndex, uiState.reportAnswered) {
        val result = uiState.answerResult
        if (result is AnswerResult.Idle) return@LaunchedEffect
        val question = uiState.currentQuestion ?: return@LaunchedEffect
        val word = question.word
        // 疯狂刷题传入的词库名是占位符，必须用词条自带的真实词库名；
        // 词条缺失词库名时再从断点键 crazy|library|词库名 里取
        val ownerDb = word.dbName?.takeIf { it.isNotBlank() && it != "crazy_quiz" }
            ?: dbName.takeIf { it != "crazy_quiz" }
            ?: routeSourceKey?.split("|")?.getOrNull(2)?.takeIf { it.isNotBlank() }
            ?: return@LaunchedEffect
        // 取许可必须晚于前面全部校验：旧实现先 consumeAnswerReport() 再校验题源，
        // 词库名拿不到时许可已经被用掉、FSRS 却零写入，这道题的上报永久丢失。
        val epoch = state.peekAnswerReportEpoch() ?: return@LaunchedEffect
        val isCrazy = dbName == "crazy_quiz"
        // 跳过题的停留时间不是作答样本，不能写进任何 EWMA 复习基线
        val recordDurationSample = result !is AnswerResult.Skipped
        val durationMs = answerTimer.elapsedMs()
        // 更新本会话的做题速度与正确率，供功能推荐匹配；跳过题不算真实作答
        if (result !is AnswerResult.Skipped) {
            sessionGraded++
            sessionDurationTotalMs += durationMs
            if (result is AnswerResult.Correct || result is AnswerResult.AlmostCorrect) {
                sessionCorrect++
            }
        }
        // 同步写盘（放到 IO 线程）而不是丢给后台队列：写盘成功后才提交许可，
        // 写盘被取消/抛错时许可仍在，下一次作答或重建还能补上这次上报。
        // 用 NonCancellable 包住写盘 + 提交：页面销毁会取消本 Effect，
        // 若写盘刚写一半就被打断，既可能丢数据、重建后又可能重复写 FSRS。
        withContext(NonCancellable + Dispatchers.IO) {
            ReviewScheduler.recordAnswer(
                dbName = ownerDb,
                wordId = word.wordId,
                correct = result is AnswerResult.Correct || result is AnswerResult.AlmostCorrect,
                durationMs = durationMs,
                source = if (isCrazy) AnswerSource.CRAZY_QUIZ else AnswerSource.QUIZ,
                quizMode = question.mode.label,
                crazySource = if (isCrazy) crazySource else null,
                sourceKey = routeSourceKey,
                wordLength = word.headWord.length,
                meaningChars = word.trans.sumOf { it.tranCn.orEmpty().length },
                recordDurationSample = recordDurationSample,
            )
            // 许可与写盘放在同一段不可取消区：写盘成功立刻提交，页面此时被销毁
            // 也不会出现「已写盘未提交」的重复上报，写盘失败则许可保留可重试
            state.commitAnswerReport(epoch)
        }
    }

    // 每次答错就地写入错题本：整轮结束才批量写入的旧做法，遇到中途退出、
    // 结果页之前杀进程，这一轮的错题就全丢了
    LaunchedEffect(uiState.answerResult, uiState.currentIndex, uiState.reportAnswered) {
        val shouldMark = when (val result = uiState.answerResult) {
            is AnswerResult.Wrong -> true
            is AnswerResult.Skipped -> result.markedWrong
            else -> false
        }
        val word = uiState.currentQuestion?.word ?: return@LaunchedEffect
        val ownerDb = word.dbName?.takeIf { it.isNotBlank() && it != "crazy_quiz" } ?: dbName
        if (ownerDb == "crazy_quiz") return@LaunchedEffect
        // 先校验再取许可，写盘成功后才提交：旧实现先 consumeWrongBookSync()，
        // 校验失败或写盘被取消时这次错题同步就永远丢了
        val epoch = state.peekWrongBookEpoch() ?: return@LaunchedEffect
        val canonicalDb = com.ssjq.english.data.WordSource.canonicalDb(ownerDb)
        withContext(NonCancellable + Dispatchers.IO) {
            if (shouldMark) {
                UserLibrary.addWrong(
                    WordEntry(
                        wordId = word.wordId,
                        headWord = word.headWord,
                        dbName = canonicalDb,
                        tranCn = word.trans.firstOrNull()?.tranCn?.takeIf { it.isNotBlank() },
                    ),
                )
            } else if (
                uiState.answerResult is AnswerResult.Correct ||
                uiState.answerResult is AnswerResult.AlmostCorrect
            ) {
                // 答对不再立即移出错题本：累计答对达到 WrongBookPolicy.CLEAR_THRESHOLD
                // 次才由 UserLibrary 内部移除，避免一次侥幸答对就把错题冲掉
                UserLibrary.recordWrongCorrect(canonicalDb, word.wordId)
            }
            // 与写盘同段提交，避免写盘成功后被取消导致重复同步
            state.commitWrongBookSync(epoch)
        }
    }

    // 测验完成时自动打卡：刷题轮数 + 答题数 + 答对数 + 涉及的去重单词数。
    // consumeFinishReport() 是一次性哨兵，保证同一轮结果只上报一次
    LaunchedEffect(uiState.isFinished, uiState.totalQuestions) {
        if (!uiState.isFinished) return@LaunchedEffect
        // 两段式：先取快照，打卡与刷题记录都写盘成功后才置上报标记。
        // 旧实现 consumeFinishReport() 会立刻把 reported 置 true，
        // 一旦下面的 IO 写盘被取消，这一轮的打卡与刷题记录就永久丢失且无法重试。
        val report = state.peekFinishReport() ?: return@LaunchedEffect
        // 完成后保留缓存，结果页跳单词详情再返回时仍能看到结果；退出测验时统一清理
        // 整段放到 IO：accumulate() 会把全部打卡记录 JSON 反序列化再写回，
        // saveQuizRecord() 也会解析/序列化刷题记录，记录较多时在主线程会造成卡顿
        withContext(NonCancellable + Dispatchers.IO) {
            CheckInManager.accumulate(
                addQuizCorrect = report.correctCount,
                addQuizTotal = report.totalQuestions,
                // 刷题数量独立成项：轮数 +1，答题数按总题数累加，
                // 与下方「学习单词」分开统计，两者在学习记录中并列展示
                addQuizSessions = 1,
                // 学习单词只按本轮涉及的去重单词计，避免同词多题被重复累加
                addWordsLearned = report.distinctWordCount,
            )
            // 保存刷题记录
            val accuracy = if (report.totalQuestions > 0) {
                (report.correctCount.toDouble() / report.totalQuestions * 100).toInt()
            } else {
                0
            }
            val record = org.json.JSONObject().apply {
                put("timestamp", System.currentTimeMillis())
                put("dbName", dbName)
                put("totalQuestions", report.totalQuestions)
                put("correctCount", report.correctCount)
                put("accuracy", accuracy)
            }.toString()
            com.ssjq.english.data.UserManager.saveQuizRecord(record)
            // 写盘成功后提交许可：此后重建/重进结果页都不会重复累加打卡；
            // 放在同一段不可取消区，页面销毁打断写盘时许可保留可重试
            state.commitFinishReport()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                modifier = Modifier.glassTopBar(liquidBackdrop),
                colors = glassTopBarColors(),
                title = { Text("快速测验", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            val hasProgress = uiState.currentIndex > 0 ||
                                uiState.answerResult !is AnswerResult.Idle
                            if (!uiState.isFinished && hasProgress) {
                                showExitConfirm = true
                            } else {
                                exitQuiz()
                            }
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    // 题目数量：切换后下一轮生效，当前轮断点保持不变
                    var showCountMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { showCountMenu = true }) {
                            // 顶栏题量＝本轮实际题数：题量大于可用词数时显示截断后的题数，
                            // 与「第 X / Y 题」的分母保持同一口径；加载中尚无题数时回退到所选题量
                            val displayedCount = if (uiState.totalQuestions > 0) {
                                uiState.totalQuestions
                            } else {
                                state.questionCountLimit
                            }
                            Text(
                                "$displayedCount 题",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        DropdownMenu(
                            expanded = showCountMenu,
                            onDismissRequest = { showCountMenu = false },
                        ) {
                            listOf(10, 20, 30, 50, 100).forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (option == state.questionCountLimit) "✓ $option 题" else "$option 题",
                                        )
                                    },
                                    onClick = {
                                        showCountMenu = false
                                        state.setQuestionCount(option)
                                    },
                                )
                            }
                        }
                    }
                    // 自动播放发音开关
                    IconButton(
                        onClick = {
                            val enabled = !state.autoPlayAudio
                            state.setAutoPlayAudioEnabled(enabled)
                            scope.launch(Dispatchers.IO) {
                                UserLibrary.setAutoPlayAudio(enabled)
                            }
                        },
                    ) {
                        Icon(
                            Icons.Filled.Headphones,
                            if (state.autoPlayAudio) "已开启自动发音" else "开启自动发音",
                            tint = if (state.autoPlayAudio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // 例句听力题的「显示例句」开关：切换后立即作用于当前题目并持久化
                    if (uiState.currentQuestion?.mode?.isSentenceMode == true) {
                        IconButton(
                            onClick = {
                                val enabled = !sentenceVisible
                                sentenceVisible = enabled
                                scope.launch(Dispatchers.IO) {
                                    UserLibrary.setSentenceVisible(enabled)
                                }
                            },
                        ) {
                            Icon(
                                if (sentenceVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                if (sentenceVisible) "隐藏例句文本" else "显示例句文本",
                                tint = if (sentenceVisible) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    // 收藏当前单词
                    IconButton(
                        onClick = {
                            val word = uiState.currentQuestion?.word ?: return@IconButton
                            // 疯狂刷题会混合多个词库出题，路由里的 dbName 只是占位符；
                            // 错题/收藏必须写回单词真实所属词库
                            val ownerDb = word.dbName?.takeIf { it.isNotBlank() && it != "crazy_quiz" }
                                ?: dbName.takeIf { it != "crazy_quiz" }
                                ?: return@IconButton
                            val entry = WordEntry(
                                wordId = word.wordId,
                                headWord = word.headWord,
                                dbName = ownerDb,
                                tranCn = word.trans.firstOrNull()?.tranCn?.takeIf { it.isNotBlank() },
                            )
                            scope.launch(Dispatchers.IO) {
                                if (UserLibrary.isFavorite(ownerDb, word.wordId)) {
                                    UserLibrary.removeFavorite(ownerDb, word.wordId)
                                } else {
                                    UserLibrary.addFavorite(entry)
                                }
                                withContext(Dispatchers.Main) { favoriteToggle++ }
                            }
                        },
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Icon(
                            if (isCurrentFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            if (isCurrentFavorite) "已收藏" else "收藏",
                            tint = if (isCurrentFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // 顶部统计移到题号行，给窄屏的顶栏腾出空间
                },
            )
        },
    ) { padding ->
        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (uiState.isFinished) {
            // 结果页的错题数量与列表都来自错题本，删除记录后两者同步变化
            val resultWrongWords = state.wrongWordsFromBook()
            ResultScreen(
                correctCount = uiState.correctCount,
                totalCount = uiState.totalQuestions,
                wrongWords = resultWrongWords.size,
                wrongWordList = resultWrongWords,
                onOpenWord = { word -> openWordDetail(word) },
                modeStats = uiState.modeStats,
                onRestart = { state.dispatch(QuizIntent.Restart) },
                onReviewWrong = { state.dispatch(QuizIntent.ReviewWrong) },
                modifier = Modifier.fillMaxSize().padding(padding),
                previousRecord = state.previousRecord,
                dbName = dbName,
                // 词组模式可能因为词库里没有可用词组而一道题都出不来，原因直接透传到空结果页
                emptyHint = state.emptyReason,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState()),
            ) {
                // 顶部进度条
                val progress = if (uiState.totalQuestions > 0)
                    (uiState.currentIndex + 1).toFloat() / uiState.totalQuestions else 0f
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent,
                )
                // 题量 + 本轮正确/错误统计：放在题号行，避免挤压顶栏操作区
                Text(
                    "第 ${uiState.currentIndex + 1} / ${uiState.totalQuestions} 题" +
                        "  ·  正确 ${uiState.correctCount}  错误 ${uiState.wrongCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )

                // 题量截断提示：题量大于可用词数时如实告知实际题数，避免用户以为丢题
                state.countNotice?.let { notice ->
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }

                // 题目区：左右滑动切题动画
                Box(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    uiState.currentQuestion?.let { question ->
                        AnimatedContent(
                            targetState = question,
                            transitionSpec = {
                                slideInHorizontally(
                                    initialOffsetX = { it / 3 },
                                    animationSpec = tween(250),
                                ) + fadeIn(MochiMotionTokens.Fade) togetherWith
                                    slideOutHorizontally(
                                        targetOffsetX = { -it / 3 },
                                        animationSpec = tween(250),
                                    ) + fadeOut(MochiMotionTokens.FadeOut)
                            },
                            label = "questionSlide",
                            modifier = Modifier.fillMaxWidth(),
                        ) { targetQuestion ->
                            // 使用 targetState 快照：过渡期间旧槽位必须显示旧题，
                            // 否则退出动画里内容会被新题覆盖
                            QuizModeContent(
                                question = targetQuestion,
                                answerResult = uiState.answerResult,
                                spellingInput = uiState.spellingInput,
                                onSelectOption = { state.dispatch(QuizIntent.SelectOption(it)) },
                                onSpellingChange = { state.dispatch(QuizIntent.UpdateSpelling(it)) },
                                onSpellingSubmit = { state.dispatch(QuizIntent.SubmitSpelling) },
                                onReplayAudio = { state.dispatch(QuizIntent.ReplayAudio) },
                                sentenceVisible = sentenceVisible,
                                speechFailed = uiState.speechFailed,
                                onRetrySentence = { state.dispatch(QuizIntent.RetrySentence) },
                                onSkipQuestion = { state.dispatch(QuizIntent.SkipQuestion(true)) },
                                onFallbackToAudio = { state.dispatch(QuizIntent.FallbackToAudio) },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            )
                        }
                    }
                }

                // 学习节奏推荐：按本会话的做题速度与正确率匹配最该用的功能
                val matchedQuestion = uiState.currentQuestion
                if (sessionGraded >= StudyPaceMatcher.MIN_GRADED && matchedQuestion != null) {
                    val featureMatch = remember(sessionGraded, sessionCorrect, sessionDurationTotalMs) {
                        StudyPaceMatcher.match(
                            averageDurationMs = sessionDurationTotalMs / sessionGraded,
                            accuracy = sessionCorrect.toDouble() / sessionGraded,
                        )
                    }
                    // 预加载：推荐出现时先把助记与辨析生成好，点开即读缓存
                    PreloadFeatureContent(
                        match = featureMatch,
                        dbName = dbName,
                        word = matchedQuestion.word,
                        promptText = matchedQuestion.promptText,
                        correctAnswer = matchedQuestion.correctAnswer,
                        userAnswer = uiState.selectedOption,
                    )
                    StudyFeatureMatchBar(
                        match = featureMatch,
                        onAction = {
                            val askTarget = EmbeddedPrompts.quizAskContext(
                                promptText = matchedQuestion.promptText,
                                correctAnswer = matchedQuestion.correctAnswer,
                                userAnswer = uiState.selectedOption,
                            )
                            when (featureMatch.kind) {
                                // 例句语境：有现成例句就直接展开，没有时向模型索取一条
                                StudyPaceMatcher.FeatureKind.EXAMPLE_CONTEXT -> {
                                    if (matchedQuestion.sentence.isNullOrBlank()) {
                                        askContext = askTarget
                                    } else {
                                        sentenceVisible = true
                                    }
                                }
                                else -> askContext = askTarget
                            }
                        },
                    )
                }

                // 反馈卡片跟在题目下方，由外层整页滚动承载；
                // 200% 字体下例句和「下一题」不会再被固定高度切掉
                Box(modifier = Modifier.fillMaxWidth()) {
                AnswerFeedbackCard(
                    result = uiState.answerResult,
                    correctAnswer = uiState.currentQuestion?.correctAnswer ?: "",
                    // 例句题已经在卡片里单独展示本题例句，不再重复贴词条自带的第一条例句
                    exampleSentence = uiState.currentQuestion
                        ?.takeIf { it.sentence.isNullOrBlank() }
                        ?.word?.sentences?.firstOrNull()?.content,
                    onNext = { state.dispatch(QuizIntent.NextQuestion) },
                    onSkip = { state.dispatch(QuizIntent.SkipQuestion(it)) },
                    streak = uiState.streak,
                    word = uiState.currentQuestion?.word,
                    // 答错时就地进入该单词的卡片，不必等到结果页
                    onOpenWord = {
                        uiState.currentQuestion?.word?.let { openWordDetail(it) }
                    },
                    // 嵌入式 AI：把当前题作为上下文，答错辨析与就地提问都用它
                    aiDbName = dbName,
                    aiPromptText = uiState.currentQuestion?.promptText,
                    onAskAi = { askContext = it },
                    // 例句听力题答完必须看到刚听到的那句话；词组题答完列出全部选项含义
                    sentence = uiState.currentQuestion?.sentence,
                    sentenceCn = uiState.currentQuestion?.sentenceCn,
                    optionMeanings = uiState.currentQuestion?.optionMeanings.orEmpty(),
                    backdrop = liquidBackdrop,
                )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    // 就地提问弹窗：题目上下文直接带入，回答就地展示
    val askTarget = askContext
    if (askTarget != null) {
        EmbeddedAskDialog(
            context = askTarget,
            availability = rememberCoreAiAvailability(),
            onDismiss = { askContext = null },
        )
    }
        if (showExitConfirm) {
            LiquidGlassDialog(
                backdrop = liquidBackdrop,
                onDismissRequest = { showExitConfirm = false },
            ) {
                Text(
                    "退出测验",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "当前进度已保存，下次选择同一题源和题量可以继续，确定退出？",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { showExitConfirm = false }) {
                        Text("继续答题")
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            showExitConfirm = false
                            exitQuiz()
                        }
                    ) {
                        Text("退出并保存")
                    }
                }
            }
        }
    } // end of Box (liquid glass background)
}
