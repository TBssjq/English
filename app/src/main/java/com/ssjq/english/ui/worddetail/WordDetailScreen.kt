@file:OptIn(ExperimentalMaterial3Api::class)

package com.ssjq.english.ui.worddetail

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.widget.Toast
import com.ssjq.english.ui.common.glassInnerShadow
import com.ssjq.english.ui.common.glassShadow

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.ssjq.english.R
import com.ssjq.english.ai.embed.EmbeddedAskContext
import com.ssjq.english.ai.embed.EmbeddedPrompts
import com.ssjq.english.ui.embed.EmbeddedAskDialog
import com.ssjq.english.ui.embed.EmbeddedPhraseTipSection
import com.ssjq.english.ui.embed.EmbeddedWordTipSection
import com.ssjq.english.ui.embed.PreloadFeatureContent
import com.ssjq.english.ui.embed.StudyFeatureMatchBar
import com.ssjq.english.ui.embed.rememberCoreAiAvailability
import com.ssjq.english.ui.embed.rememberEmbeddedTipsEnabled
import com.ssjq.english.data.AnswerSource
import com.ssjq.english.data.AnswerTimer
import com.ssjq.english.data.CheckInManager
import com.ssjq.english.data.StudyDuration
import com.ssjq.english.data.StudyPaceMatcher
import com.ssjq.english.data.StudySecondsReporter
import com.ssjq.english.data.DatabaseManager
import com.ssjq.english.data.UserLibrary
import com.ssjq.english.data.WordDetail
import com.ssjq.english.data.WordEntry
import com.ssjq.english.data.WrongBookPolicy
import com.ssjq.english.ui.common.LiquidGlassBottomBar
import com.ssjq.english.ui.common.LiquidGlassCard
import com.ssjq.english.ui.common.LiquidGlassDialog
import com.ssjq.english.data.LibraryCatalog
import com.ssjq.english.data.ReviewScheduler
import com.ssjq.english.ui.common.LiquidGlassListItem
import com.ssjq.english.ui.glass.glassTopBar
import com.ssjq.english.ui.glass.glassTopBarColors
import com.ssjq.english.ui.common.ShimmerBox
import com.ssjq.english.ui.common.rememberShimmerAlpha
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.ssjq.english.ui.glass.GlassShapes
import com.ssjq.english.ui.glass.LiquidButton
import com.ssjq.english.ui.glass.LiquidCard
import com.ssjq.english.ui.glass.LocalAppBackdrop
import com.ssjq.english.ui.glass.MochiGlassTier
import com.ssjq.english.ui.motion.MochiMotionTokens
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.ssjq.english.service.PronunciationPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WordSearchResult(val dbName: String, val word: WordDetail)

/** 查词结果上限：覆盖多本词库，同时避免一次点击把全部词库都扫一遍 */
private const val MAX_SEARCH_RESULTS = 20

/** 单次查词最多扫描的词库数：每本词库首次打开都要整库复制，扫全部 81 本会长时间无反馈 */
private const val MAX_SCAN_DBS = 8

/** 其中允许触发整库复制的词库数。未使用过的词库单本可达数十 MB，必须严格限量 */
private const val MAX_UNCACHED_SCAN = 2

/** 查词跳转的返回层级上限，避免长会话里无限累积 */
private const val MAX_WORD_HISTORY = 20

/**
 * 学习时长增量落盘周期（毫秒）。
 *
 * 旧值是 20 秒：进程被强杀/崩溃时，最多 20 秒的前台学习时长会整段丢失，
 * 实测「进去看两眼就退出」的短会话几乎全部丢失。收紧到 5 秒后，最坏丢失窗口
 * 降到 5 秒；再叠加 ON_PAUSE / ON_STOP 的立即结算，正常切后台退出基本不丢。
 * 没有继续压到 1 秒是因为每次落盘都要全量反序列化 + 整串写回打卡 JSON，
 * 1 秒一次的写放大收益有限、反而增加电量与 IO 开销。
 */
private const val STUDY_FLUSH_INTERVAL_MS = 5_000L

/**
 * 词卡「收藏 / 错题 / 认识」写入用的进程级作用域，
 *
 * 这些写入挂在 `rememberCoroutineScope` 上时，用户点完立刻返回会让页面作用域被取消，
 * 写入直接丢失（收藏点了没生效、错题没进错题本）。改用进程级 SupervisorJob，
 * 页面销毁后已发起的写入仍会完成。
 */
private val wordCardWriteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** 查词结果行：单词、释义与所属词库；当前词库用主色标签区分 */
@Composable
private fun SearchResultRow(
    backdrop: Backdrop,
    result: WordSearchResult,
    currentDb: String,
    onClick: () -> Unit,
) {
    val word = result.word
    val isCurrent = result.dbName == currentDb
    LiquidGlassListItem(
        backdrop = backdrop,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    word.headWord,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                word.trans.firstOrNull()?.let {
                    Text(
                        listOfNotNull(it.pos, it.tranCn).joinToString("  "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = GlassShapes.Tag,
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
            ) {
                Text(
                    LibraryCatalog.displayName(result.dbName),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun WordDetailScreen(
    dbName: String,
    wordId: String,
    onBack: () -> Unit,
    wordQueue: List<String>? = null,
    startIndex: Int = 0,
    onNavigateToWord: (dbName: String, wordId: String) -> Unit = { _, _ -> },
    /** 打开完整查词/搜索结果界面（带初始关键词）。背面大号单词走这里 */
    onOpenSearch: (dbName: String, query: String) -> Unit = { _, _ -> },
    /** 是否记录背诵进度。复习队列与随手看词不应覆盖正式进度 */
    trackProgress: Boolean = false,
) {
    val context = LocalContext.current
    var detail by remember { mutableStateOf<WordDetail?>(null) }
    var loading by remember { mutableStateOf(true) }

    // 背诵会话模式：wordQueue 非空时，按队列顺序遍历单词
    val isStudyMode = wordQueue != null
    // 非背诵模式（从列表进入详情）时，加载整本词库作为滑动队列，同样支持左右滑动浏览
    var browseQueue by remember(dbName) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(dbName) {
        if (wordQueue == null) {
            browseQueue = withContext(Dispatchers.IO) {
                val db = DatabaseManager.openDatabase(context, dbName)
                try {
                    DatabaseManager.getWordList(db).map { it.wordId }
                } finally {
                    DatabaseManager.release(db)
                }
            }
        }
    }
    // 实际用于滑动的队列：背诵模式用传入的队列，否则用整本词库
    val queue = wordQueue ?: browseQueue
    val canSwipe = queue != null && queue.size > 1
    val lastIndex = (queue?.size?.minus(1))?.coerceAtLeast(0) ?: 0
    // 用rememberSaveable：按 HOME 切后台被系统回收后重建，仍停在原来那张卡片，
    // 而不是退回首词重新开始
    var currentIndex by rememberSaveable(queue) {
        mutableIntStateOf(
            if (isStudyMode) startIndex.coerceIn(0, lastIndex)
            else (queue?.indexOf(wordId)?.takeIf { it >= 0 } ?: 0).coerceIn(0, lastIndex)
        )
    }
    // 查词跳转过的单词位置。返回键先在这里逐级回退，退完才退出背诵页
    val wordHistory = remember(queue) { mutableStateListOf<Int>() }
    BackHandler(enabled = wordHistory.isNotEmpty()) {
        currentIndex = wordHistory.removeAt(wordHistory.lastIndex)
    }
    val currentWordId = queue?.getOrNull(currentIndex) ?: wordId
    // 翻面状态随单词重置：评分直接前进后，下一张卡片必须回到未翻面状态
    var revealed by remember(currentWordId) { mutableStateOf(false) }
    // 普通背词模式的自动发音，与测验共用同一用户偏好
    var autoSpeak by remember { mutableStateOf(UserLibrary.autoPlayAudioEnabled()) }
    // 同一单词只计入一次学习量，反复翻面不重复累加
    var learnedMarked by remember(currentWordId) { mutableStateOf(false) }
    // 点「模糊」后先翻面，等用户在认识/不认识之间做最终判断
    var fuzzyPending by remember(currentIndex) { mutableStateOf(false) }
    // 本次评分是否点过「模糊」，用于抬高调度里的犹豫度；随单词重置
    var fuzzyHintUsed by remember(currentWordId) { mutableStateOf(false) }
    // 本会话的做题速度与正确率统计，用于匹配功能推荐；随背诵队列重置
    var sessionGraded by remember(queue) { mutableIntStateOf(0) }
    var sessionCorrect by remember(queue) { mutableIntStateOf(0) }
    var sessionDurationTotalMs by remember(queue) { mutableStateOf(0L) }
    // 当前题的前台停留时间：单词出现开始计时，切到后台暂停，回到前台继续累计
    val answerTimer = remember(currentWordId) { AnswerTimer() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, currentWordId) {
        answerTimer.restart()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // 熄屏/被完全遮挡时也要暂停，后台无人值守的时间不能算成思考时间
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
    val total = queue?.size ?: 1
    // 学习进度水位：只随「往后走」抬升。
    // 「上一个单词」会让 currentIndex 回退，若直接拿 currentIndex 落盘，
    // 退出后进度指针会被一起拖回上一词，下次进来重背已背过的内容 —— 回退只能算浏览，
    // 不允许改复习进度；真正前进（滑动/评分/查词跳转）时水位照常跟上
    var progressIndex by rememberSaveable(queue) { mutableIntStateOf(currentIndex) }
    LaunchedEffect(currentIndex) {
        if (currentIndex > progressIndex) progressIndex = currentIndex
    }
    // 只有正式背诵会话才写进度：复习队列与"只看一眼"的详情页下标语义不同，
    // 无条件写入会把正常背诵进度挪到无关位置
    LaunchedEffect(progressIndex, isStudyMode, trackProgress) {
        if (isStudyMode && trackProgress) {
            withContext(Dispatchers.IO) { UserLibrary.saveStudyIndex(dbName, progressIndex) }
        }
    }

    // 学习时长追踪：只统计前台时间，按秒级增量上报。
    // 旧实现只在离开页面时用墙钟差一次性上报，页面常驻学习时今日时长长期不涨，
    // 进程被系统杀死还会整段丢失；
    // 修复后：①增量周期从 20 秒收紧到 [STUDY_FLUSH_INTERVAL_MS]，强杀最多丢一个周期；
    //         ②ON_PAUSE / ON_STOP 与 onDispose 都立即结算并落盘，不再只依赖 onDispose
    //           （强杀、崩溃时 onDispose 根本不会执行）；
    //         ③秒级余数落盘（CheckInManager.studyRemainderSeconds 满 60 秒才进位），
    //           旧实现把 30~59 秒向上取整成 1 分钟，反复进出词卡会凭空刷出大量时长。
    val studyTimer = remember { AnswerTimer() }
    // 已上报秒数水位：周期任务与生命周期回调共用同一个结算器，
    // 保证同一段时间只报一次（旧实现用 Composable state 记录，回调间会读到旧值）
    val studyReporter = remember { StudySecondsReporter() }
    // 结算「计时器累计秒数 - 已上报水位」并把差额补报落盘，返回本次补报的秒数
    val flushStudySeconds: () -> Int = {
        val pendingSeconds = studyReporter.consume(StudyDuration.toSeconds(studyTimer.elapsedMs()))
        if (pendingSeconds > 0) {
            // 不能挂 rememberCoroutineScope：页面销毁时该作用域被取消，补报会丢；
            // 走 CheckInManager 的进程级作用域，页面退出后仍能落盘
            CheckInManager.accumulateAsync(addSeconds = pendingSeconds)
        }
        pendingSeconds
    }
    DisposableEffect(lifecycleOwner) {
        studyTimer.restart()
        studyReporter.reset()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // 切后台、熄屏、被完全遮挡时先结算：进程随后可能被系统回收，
                // 这一段前台时长必须立刻落盘，不能等 onDispose
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    studyTimer.pause()
                    flushStudySeconds()
                }
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> studyTimer.resume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            studyTimer.pause()
            flushStudySeconds()
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(STUDY_FLUSH_INTERVAL_MS)
            // 交给进程级写盘作用域，协程被取消也不影响已提交的补报
            flushStudySeconds()
        }
    }

    // 复习调度写入走「常驻非 daemon」单线程队列：切后台/退出页面时在后台把队列刷空，
    // 否则队列里最后一次评分（可能只有一个词）会随进程回收一起消失，表现为
    // 「刚点过认识的词，下次进来还是新词」。主线程不能阻塞，所以交给后台等待线程。
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> ReviewScheduler.awaitIdleAsync()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            ReviewScheduler.awaitIdleAsync()
        }
    }

    // 收藏/错题状态：随单词切换重新读取。
    // 放到 IO 线程读取，避免组合期同步解析完整 JSON（每翻一个词一次）阻塞主线程
    var isFavorite by remember(currentWordId) { mutableStateOf(false) }
    var isWrong by remember(currentWordId) { mutableStateOf(false) }
    LaunchedEffect(currentWordId) {
        val (fav, wr) = withContext(Dispatchers.IO) {
            UserLibrary.isFavorite(dbName, currentWordId) to
                UserLibrary.isWrong(dbName, currentWordId)
        }
        isFavorite = fav
        isWrong = wr
    }
    // 全应用共享的背景采样层
    val liquidBackdrop = LocalAppBackdrop.current
    // 嵌入式 AI 的可用状态与就地提问上下文：核心可用性不随「AI 提示」总开关变化
    val embeddedTipsEnabled = rememberEmbeddedTipsEnabled()
    val askAvailability = rememberCoreAiAvailability()
    var askContext by remember { mutableStateOf<EmbeddedAskContext?>(null) }

    // 搜索弹窗
    var showWordSearch by remember { mutableStateOf(false) }
    var searchKeyword by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<WordSearchResult>>(emptyList()) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchDone by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    // 手势交互状态
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var showExamplePanel by remember { mutableStateOf(false) }
    var showSpellPanel by remember { mutableStateOf(false) }
    var spellInput by remember { mutableStateOf("") }
    var spellResult by remember { mutableStateOf<Boolean?>(null) }

    // 获取所有词库列表
    var allDbs by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        allDbs = withContext(Dispatchers.IO) { DatabaseManager.listAssetDatabases(context) }
    }

    /** 在指定词库中查找单词：先轻量探测命中词，只为命中词取完整词条 */
    suspend fun findWordInDb(name: String, query: String): WordDetail? =
        withContext(Dispatchers.IO) {
            val db = DatabaseManager.openDatabase(context, name)
            try {
                val hit = DatabaseManager.findHeadWordId(db, query) ?: return@withContext null
                // 探测到词头却取不到词条说明该库数据不完整，跳过这本词库继续找，
                // 不在此处抛异常：协程里的异常会让弹窗永远停在加载态
                DatabaseManager.getWordDetail(db, hit.first, name)
            } finally {
                DatabaseManager.release(db)
            }
        }

    /** 学习量与掌握量都要改写整段打卡 JSON，统一放到 IO 线程 */
    fun markLearnedOnce() {
        // 用户点完立刻返回时，rememberCoroutineScope 会被取消，写入会丢；
        // 这里改走 CheckInManager 的进程级作用域
        CheckInManager.accumulateAsync(addWordsLearned = 1)
    }

    fun markMasteredOnce() {
        CheckInManager.accumulateAsync(addWordsMastered = 1)
    }

    fun closeWordSearch() {
        showWordSearch = false
        searchResults = emptyList()
        searchDone = false
        searchError = null
        searchLoading = false
    }

    fun openWordSearch(word: String) {
        showExamplePanel = false
        showSpellPanel = false
        searchKeyword = word
        // 清掉上一轮结果，避免新一次查找先闪一下旧内容
        searchResults = emptyList()
        searchDone = false
        searchError = null
        searchLoading = true
        showWordSearch = true
    }

    LaunchedEffect(showWordSearch, searchKeyword) {
        if (!showWordSearch || searchKeyword.isEmpty()) return@LaunchedEffect
        val query = searchKeyword.trim()
        if (query.isEmpty()) {
            searchLoading = false
            searchDone = true
            return@LaunchedEffect
        }
        try {
            val currentName = dbName.removeSuffix(".db")
            // 第一层：先查当前词库。命中时也把结果放进列表展示，
            // 不再静默跳转或只弹一句 Toast，保证「点单词一定看到查词结果」。
            val currentHit = findWordInDb(currentName, query)
            if (currentHit != null) {
                searchResults = listOf(WordSearchResult(currentName, currentHit))
                searchDone = true
                searchLoading = false
                return@LaunchedEffect
            }
            // allDbs 由另一个 LaunchedEffect 异步加载，启动后立刻查词时可能仍是空
            val available = if (allDbs.isEmpty()) {
                withContext(Dispatchers.IO) { DatabaseManager.listAssetDatabases(context) }
            } else {
                allDbs
            }
            // 后续层：同子分类 → 同分类 → 其他词库，逐层扩大范围。
            // 已复制的词库排在前面，并限制总扫描数以控制首次复制开销。
            val baseOrder = LibraryCatalog.searchOrder(
                currentName,
                available.map { it.removeSuffix(".db") },
            )
            val order = withContext(Dispatchers.IO) {
                val (copied, uncached) = baseOrder.partition { DatabaseManager.isCopied(context, it) }
                (copied + uncached.take(MAX_UNCACHED_SCAN)).take(MAX_SCAN_DBS)
            }
            val found = mutableListOf<WordSearchResult>()
            for (name in order) {
                if (name == currentName) continue
                if (found.size >= MAX_SEARCH_RESULTS) break
                val hit = findWordInDb(name, query)
                if (hit != null) found.add(WordSearchResult(name, hit))
            }
            searchResults = found
            searchDone = true
            searchLoading = false
        } catch (e: Exception) {
            // 词库损坏或 assets 缺失时给出明确提示，弹窗不能一直停在转圈状态
            searchResults = emptyList()
            searchError = e.message ?: "查找失败"
            searchDone = true
            searchLoading = false
        }
    }

    fun toggleFavorite() {
        val word = detail ?: return
        val current = isFavorite
        val entry = WordEntry(
            wordId = word.wordId,
            headWord = word.headWord,
            dbName = dbName,
            tranCn = word.trans.firstOrNull()?.tranCn,
        )
        wordCardWriteScope.launch {
            val next = withContext(Dispatchers.IO) {
                if (current) {
                    UserLibrary.removeFavorite(dbName, word.wordId)
                    false
                } else {
                    UserLibrary.addFavorite(entry)
                    true
                }
            }
            isFavorite = next
        }
    }

    fun markWrong() {
        val word = detail ?: return
        if (!isWrong) {
            val currentFavorite = isFavorite
            val entry = WordEntry(
                wordId = word.wordId,
                headWord = word.headWord,
                dbName = dbName,
                tranCn = word.trans.firstOrNull()?.tranCn,
            )
            wordCardWriteScope.launch {
                val (wrong, favorite) = withContext(Dispatchers.IO) {
                    UserLibrary.addWrong(entry)
                    val autoFavorite = UserLibrary.autoFavoriteEnabled(dbName)
                    if (autoFavorite && !currentFavorite) UserLibrary.addFavorite(entry)
                    true to (currentFavorite || autoFavorite)
                }
                isWrong = wrong
                isFavorite = favorite
            }
        }
    }

    fun markKnown() {
        // 「认识」不再直接移出错题本：累计答对满阈值才移出，否则提示还差几次。
        // 与测验答对、错题本手动删除共用 UserLibrary 里的同一道闸，口径一致
        if (isWrong) {
            wordCardWriteScope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    UserLibrary.recordWrongCorrect(dbName, currentWordId)
                }
                withContext(Dispatchers.Main) {
                    if (outcome.removed) {
                        isWrong = false
                    } else {
                        Toast.makeText(
                            context,
                            "已答对 ${outcome.correctCount}/${WrongBookPolicy.CLEAR_THRESHOLD} 次，" +
                                "还需 ${outcome.remaining} 次才能移出错题本",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
    }

    /**
     * 显式「上一个单词」：把卡片退回队列里的前一张，与左右滑动并存、口径一致。
     *
     * 只移动卡片下标，不打学习量、不写 FSRS、不动收藏/错题 ——
     * 回退是「往回看一眼」，不是一次复习作答；若顺手记一次评分，
     * 用户每次回退都会凭空多出一条复习记录，复习进度就被污染了。
     * 已到队列第一个单词时原地不动，只提示边界，不退出页面、不循环到最后一张。
     */
    fun goToPreviousWord() {
        if (!canSwipe) return
        if (currentIndex <= 0) {
            Toast.makeText(context, "已经是第一个单词", Toast.LENGTH_SHORT).show()
            return
        }
        // 查词跳转留下的历史优先回退：回到用户真正看过的那张卡，而不是机械减一
        while (wordHistory.isNotEmpty()) {
            val prev = wordHistory.removeAt(wordHistory.lastIndex)
            if (prev in 0 until currentIndex) {
                currentIndex = prev
                revealed = false
                return
            }
        }
        currentIndex -= 1
        revealed = false
    }

    // 有道词典发音 API：https://dict.youdao.com/dictvoice?audio={word}&type={type}
    // type=1 英音，type=2 美音。
    //
    val pronunciationPlayer = remember { PronunciationPlayer() }
    DisposableEffect(Unit) {
        onDispose { pronunciationPlayer.release() }
    }
    // 最近一次发音失败的单词与口音类型：断网或取流失败时在卡片正面给出提示和重试入口
    var pronunciationFailure by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // 正在取流的发音请求：先给出即时状态，避免断网或慢网络时用户以为按钮没有响应
    var pronunciationPending by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val speak: (String, Int) -> Unit = { word, type ->
        pronunciationFailure = null
        pronunciationPending = word to type
        // 离线时直接给出卡片内提示，避免 MediaPlayer 先等待一段网络重试
        if (!hasInternetConnection(context)) {
            pronunciationPending = null
            pronunciationFailure = word to type
        } else {
            pronunciationPlayer.speak(
                word = word,
                type = type,
                onReady = { ready ->
                    pronunciationPending = null
                    pronunciationFailure = if (ready) null else word to type
                },
                onDone = { success ->
                    pronunciationPending = null
                    pronunciationFailure = if (success) null else word to type
                },
            )
        }
    }
    // 发音预热：切词时提前把该词的美音流装进播放器（prepareAsync 不阻塞），
    // 用户点发音时直接 start，省掉首次播放的取流等待。
    // 只预热当前词、播放器只保留一个 MediaPlayer：翻页即替换旧流，
    // 页面销毁时由上面的 DisposableEffect 释放，不会随着背诵累积内存。
    // 开启自动发音时该词会被 speak 立刻装载，这里不必重复预热
    LaunchedEffect(detail?.wordId, detail?.headWord, autoSpeak) {
        val head = detail?.headWord ?: return@LaunchedEffect
        if (autoSpeak || head.isBlank()) return@LaunchedEffect
        // setDataSource 走网络，放 IO 线程，避免占用组合线程
        withContext(Dispatchers.IO) { pronunciationPlayer.preload(head, 2) }
    }
    // 普通模式自动发音：切到新词时播放，开关状态与测验共用。
    // detail 参与 key：首次进入时它还在加载，不带上就永远不会触发第一次发音
    LaunchedEffect(currentWordId, detail?.wordId, autoSpeak) {
        if (autoSpeak) detail?.headWord?.let { speak(it, 2) }
    }

    LaunchedEffect(dbName, currentWordId) {
        loading = true
        revealed = false
        pronunciationFailure = null
        // 加载期间必须清空旧词：否则收藏标记会作用在上一个单词上
        detail = null
        detail = withContext(Dispatchers.IO) {
            val db = DatabaseManager.openDatabase(context, dbName)
            try {
                DatabaseManager.getWordDetail(db, currentWordId, dbName)
            } finally {
                DatabaseManager.release(db)
            }
        }
        loading = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                modifier = Modifier.glassTopBar(liquidBackdrop),
                colors = glassTopBarColors(),
                title = {
                    Column {
                        Text(detail?.headWord ?: "",
                            fontWeight = FontWeight.SemiBold)
                        if (isStudyMode) {
                            Text(
                                "进度 ${currentIndex + 1} / $total",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    // 显式「上一词」入口：与右滑回退同一条路径（goToPreviousWord），
                    // 首个单词时置灰，避免用户以为点了没反应
                    if (canSwipe) {
                        TextButton(
                            onClick = { goToPreviousWord() },
                            enabled = currentIndex > 0,
                        ) {
                            Text("上一词", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    IconButton(
                        onClick = {
                            autoSpeak = !autoSpeak
                            UserLibrary.setAutoPlayAudio(autoSpeak)
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Headphones,
                            contentDescription = if (autoSpeak) "关闭自动发音" else "开启自动发音",
                            tint = if (autoSpeak) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(onClick = { toggleFavorite() }) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = if (isFavorite) "取消收藏" else "收藏",
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                },
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            // 词条不存在时（复习队列残留、词库换版本后 word_id 变更）给出可返回的提示，
            // 否则整页只有顶栏与评分按钮，点什么都没反应
            if (!loading && detail == null) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "该单词在当前词库中不存在",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onBack, shape = RoundedCornerShape(14.dp)) {
                        Text("返回")
                    }
                }
            }
            if (loading) {
                // 骨架屏：模拟 Hero 区 + 释义区布局，比转圈更有"内容正在浮现"感
                DetailSkeleton()
            } else if (detail != null) {
                val word = detail!!
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp)
                        .pointerInput(canSwipe) {
                            if (!canSwipe) return@pointerInput
                            detectDragGestures(
                                onDragStart = {
                                    // 每次拖拽从零起算；否则会叠加在上一轮的残留偏移上
                                    dragOffset = Offset.Zero
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset = Offset(
                                        x = (dragOffset.x + amount.x).coerceIn(-360f, 360f),
                                        // 允许负向位移，卡片可轻微上移回弹
                                        y = (dragOffset.y + amount.y).coerceIn(-360f, 360f),
                                    )
                                },
                                onDragEnd = {
                                    val dx = dragOffset.x
                                    when {
                                        // 左右滑动：切换到上一个 / 下一个单词
                                        dx < -140 -> {
                                            if (currentIndex < total - 1) {
                                                currentIndex++
                                                revealed = false
                                            } else if (isStudyMode) {
                                                // 背诵模式滑到最后一个，结束本次背诵
                                                onBack()
                                            }
                                        }
                                        dx > 140 -> {
                                            if (currentIndex > 0) {
                                                currentIndex--
                                                revealed = false
                                            }
                                        }
                                    }
                                    dragOffset = Offset.Zero
                                },
                                onDragCancel = {
                                    // 手势被取消时不会走 onDragEnd：
                                    // ① 卡片背面的纵向滚动抢走手势；
                                    // ② canSwipe 翻转导致 pointerInput 重启。
                                    // 缺失此回调会让卡片永久停在偏移位置（最多 ±360px）。
                                    dragOffset = Offset.Zero
                                },
                            )
                        },
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 学习卡片：三层视觉层次 + 3D 翻转动画
                    val flipRotation by animateFloatAsState(
                        targetValue = if (revealed) 180f else 0f,
                        animationSpec = MochiMotionTokens.Control,
                        label = "flipRot",
                    )
                    LiquidCard(
                        backdrop = liquidBackdrop,
                        modifier = Modifier.fillMaxWidth().weight(1f)
                            .offset { IntOffset(dragOffset.x.toInt(), dragOffset.y.toInt()) }
                            .graphicsLayer {
                                rotationY = flipRotation
                                rotationZ = dragOffset.x * 0.03f
                                cameraDistance = 12 * density
                                alpha = 0.96f
                            }
                            .clip(GlassShapes.Panel)
                            .clickable {
                                // 卡片翻面与评分按钮翻面走同一套计数，避免学习量漏记
                                if (revealed) {
                                    revealed = false
                                } else {
                                    revealed = true
                                    if (!learnedMarked) {
                                        learnedMarked = true
                                        markLearnedOnce()
                                    }
                                }
                            },
                        shape = GlassShapes.Panel,
                        tier = MochiGlassTier.Thick,
                    ) {
                        AnimatedContent(
                            targetState = revealed,
                            transitionSpec = {
                                fadeIn(MochiMotionTokens.Fade) togetherWith
                                    fadeOut(MochiMotionTokens.FadeOut)
                            },
                            label = "flip",
                            modifier = Modifier.graphicsLayer {
                                // 卡片旋转过半后，内容反向旋转 180° 抵消镜像
                                rotationY = if (flipRotation > 90f) 180f else 0f
                            },
                        ) { show ->
                            if (!show) {
                                // 正面：克制排版，字号层级清楚
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        word.headWord,
                                        style = MaterialTheme.typography.displayLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    // 音标：小一号、克制
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        word.ukPhone?.takeIf { it.isNotBlank() }?.let {
                                            Text("英 /$it/", style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        word.usPhone?.takeIf { it.isNotBlank() }?.let {
                                            Text("美 /$it/", style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Spacer(Modifier.height(20.dp))
                                    // 考频星级 + 发音，合并为一行，更紧凑
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (word.star > 0) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                repeat(word.star.coerceAtMost(5)) {
                                                    Icon(Icons.Filled.Star, null,
                                                        tint = MaterialTheme.colorScheme.tertiary,
                                                        modifier = Modifier.size(14.dp))
                                                }
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            CompactPronounceButton(label = "英", onClick = { speak(word.headWord, 1) })
                                            CompactPronounceButton(label = "美", onClick = { speak(word.headWord, 2) })
                                            IconButton(
                                                onClick = {
                                                    autoSpeak = !autoSpeak
                                                    UserLibrary.setAutoPlayAudio(autoSpeak)
                                                },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    Icons.Filled.Headphones,
                                                    contentDescription = if (autoSpeak) "关闭自动发音" else "开启自动发音",
                                                    tint = if (autoSpeak) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                    pronunciationPending?.let {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "正在加载发音…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    pronunciationFailure?.let { (failedWord, failedType) ->
                                        Spacer(Modifier.height(8.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "发音加载失败，请检查网络后重试",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                            TextButton(onClick = { speak(failedWord, failedType) }) {
                                                Text("重试")
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(32.dp))
                                    // 呼吸式引导提示
                                    val breath = rememberInfiniteTransition(label = "breath")
                                    val breathAlpha by breath.animateFloat(
                                        initialValue = 0.35f,
                                        targetValue = 0.85f,
                                        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Reverse),
                                        label = "a",
                                    )
                                    Text(
                                        "轻触查看释义",
                                        modifier = Modifier.alpha(breathAlpha),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                // 背面：完整释义 / 短语 / 例句 / 记忆法 / 同反义词 / 派生词
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(20.dp)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    // AI 记忆提示：助记与易混词辨析，按单词缓存；
                                    // 总开关关闭时隐藏可选卡，就地提问属于核心功能，入口保留
                                    if (embeddedTipsEnabled) {
                                        EmbeddedWordTipSection(
                                            dbName = dbName,
                                            word = word,
                                            onAsk = { askContext = it },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else {
                                        PanelEntryChip(
                                            label = "就这个词问 AI",
                                            onClick = { askContext = EmbeddedPrompts.wordAskContext(word) },
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    // 标题行：单词 + 难度星级 + 显式功能入口
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // 背面单词本身即查词入口：点击带入搜索并展示结果
                                        Text(
                                            word.headWord,
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            textDecoration = TextDecoration.Underline,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    // 直接进入完整查词/搜索结果界面，
                                                    // 不再只弹「当前正在学习该单词」这类空 Toast
                                                    onOpenSearch(dbName, word.headWord)
                                                }
                                                .padding(horizontal = 2.dp, vertical = 1.dp),
                                        )
                                        if (word.star > 0) {
                                            Spacer(Modifier.width(8.dp))
                                            repeat(word.star) {
                                                Icon(Icons.Filled.Star, null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp))
                                            }
                                        }
                                        Spacer(Modifier.weight(1f))
                                        // 例句 / 拼写：只能由用户主动点击打开
                                        PanelEntryChip(
                                            label = "例句",
                                            enabled = word.sentences.isNotEmpty(),
                                            onClick = {
                                                closeWordSearch()
                                                showSpellPanel = false
                                                showExamplePanel = true
                                            },
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        PanelEntryChip(
                                            label = "拼写",
                                            onClick = {
                                                closeWordSearch()
                                                showExamplePanel = false
                                                spellInput = ""
                                                spellResult = null
                                                showSpellPanel = true
                                            },
                                        )
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    // 释义：第一条加粗（考义），其余正常
                                    word.trans.forEachIndexed { idx, t ->
                                        Text(
                                            listOfNotNull(t.pos, t.tranCn).joinToString("  "),
                                            style = if (idx == 0) MaterialTheme.typography.titleMedium
                                                else MaterialTheme.typography.bodyLarge,
                                            fontWeight = if (idx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            // 释义行以词性缩写（vt/n/adj…）开头，点击不应翻面
                                            modifier = Modifier.swallowTaps(),
                                        )
                                    }
                                    // 以下是辅助信息：默认展开，直接可见，点击标题可收起
                                    if (word.phrases.isNotEmpty()) {
                                        CollapsibleSection(title = "短语 · ${word.phrases.size}") {
                                            // 短语用法提示：讲其中一个搭配怎么用，按单词缓存
                                            EmbeddedPhraseTipSection(
                                                dbName = dbName,
                                                word = word,
                                                onAsk = { askContext = it },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            word.phrases.forEach {
                                                Spacer(Modifier.height(8.dp))
                                                GlassMiniCard(backdrop = liquidBackdrop) {
                                                    ClickableWordText(it.content ?: "", onWordClick = { openWordSearch(it) })
                                                    Text(it.cn ?: "",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                    // 例句：与例句弹窗同一份数据，收在折叠区里
                                    if (word.sentences.isNotEmpty()) {
                                        CollapsibleSection(title = "例句 · ${word.sentences.size}") {
                                            word.sentences.forEach { s ->
                                                Spacer(Modifier.height(8.dp))
                                                GlassMiniCard(backdrop = liquidBackdrop) {
                                                    val enText = s.content ?: ""
                                                    val cnText = s.cn ?: ""
                                                    ClickableWordText(enText, onWordClick = { openWordSearch(it) })
                                                    if (cnText.isNotBlank()) {
                                                        Spacer(Modifier.height(4.dp))
                                                        Text(cnText,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    // 记忆法
                                    word.remMethod?.takeIf { it.isNotBlank() }?.let {
                                        CollapsibleSection(title = "记忆法") {
                                            Text(it, style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface)
                                        }
                                    }
                                    // 同义词：英文同上可点击查词
                                    if (word.synos.isNotEmpty()) {
                                        CollapsibleSection(title = "同义词 · ${word.synos.size}") {
                                            word.synos.forEach { s ->
                                                Spacer(Modifier.height(6.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    // 词性缩写（vt/vi/n/adj…）单独渲染且不可点击，
                                                    // 否则会被当成单词去查，点出「未找到单词 “vt”」
                                                    val pos = s.pos?.trim().orEmpty()
                                                    if (pos.isNotEmpty()) {
                                                        Text(
                                                            pos,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.swallowTaps(),
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                    }
                                                    ClickableWordText(
                                                        text = s.tran?.trim().orEmpty(),
                                                        onWordClick = { openWordSearch(it) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    // 反义词
                                    if (word.antos.isNotEmpty()) {
                                        CollapsibleSection(title = "反义词 · ${word.antos.count { it.isNotBlank() }}") {
                                            ClickableWordText(
                                                text = word.antos.filter { it.isNotBlank() }.joinToString("、"),
                                                onWordClick = { openWordSearch(it) },
                                            )
                                        }
                                    }
                                    // 派生相关词
                                    if (word.relWords.isNotEmpty()) {
                                        CollapsibleSection(title = "派生词 · ${word.relWords.size}") {
                                            word.relWords.forEach { r ->
                                                Spacer(Modifier.height(6.dp))
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    ClickableWordText(
                                                        text = r.hwd?.trim().orEmpty(),
                                                        onWordClick = { openWordSearch(it) },
                                                    )
                                                    val pos = r.pos?.trim().orEmpty()
                                                    if (pos.isNotEmpty()) {
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            pos,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.swallowTaps(),
                                                        )
                                                    }
                                                    val tran = r.tran?.trim().orEmpty()
                                                    if (tran.isNotEmpty()) {
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            tran,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false).swallowTaps(),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 只有正式背诵会话才显示评分按钮；词库搜索跳转只是看词条
                    if (isStudyMode) {
                        val onGrade: (grade: Int) -> Unit = { grade ->
                            // grade: 0=不认识 2=认识。模糊不再作为最终评分，只用于进入翻面判定。
                            if (!learnedMarked) {
                                learnedMarked = true
                                markLearnedOnce()
                            }
                            if (grade == 0) markWrong()
                            if (grade == 2) {
                                markKnown()
                                markMasteredOnce()
                            }
                            // 记录复习结果并安排下一次到期日。
                            // 耗时取本题的前台停留时间，点过「模糊」时一并抬高犹豫度
                            val durationMs = answerTimer.elapsedMs()
                            val fuzzyHint = fuzzyHintUsed
                            fuzzyHintUsed = false
                            ReviewScheduler.recordAnswerAsync(
                                dbName = dbName,
                                wordId = currentWordId,
                                correct = grade != 0,
                                durationMs = durationMs,
                                source = AnswerSource.STUDY,
                                fuzzyHint = fuzzyHint,
                                wordLength = detail?.headWord?.length ?: currentWordId.length,
                                meaningChars = detail?.trans?.sumOf { it.tranCn.orEmpty().length } ?: 0,
                            )
                            // 更新本会话的做题速度与正确率，供功能推荐匹配
                            sessionGraded++
                            sessionDurationTotalMs += durationMs
                            if (grade == 2) sessionCorrect++
                            if (currentIndex < total - 1) {
                                currentIndex++
                            } else {
                                Toast.makeText(
                                    context,
                                    "本轮背诵完成",
                                    Toast.LENGTH_SHORT
                                ).show()
                                onBack()
                            }
                        }
                        // 学习节奏推荐：按本会话的做题速度与正确率匹配最该用的功能
                        val matchedWord = detail
                        if (sessionGraded >= StudyPaceMatcher.MIN_GRADED && matchedWord != null) {
                            val featureMatch = remember(sessionGraded, sessionCorrect, sessionDurationTotalMs) {
                                StudyPaceMatcher.match(
                                    averageDurationMs = sessionDurationTotalMs / sessionGraded,
                                    accuracy = sessionCorrect.toDouble() / sessionGraded,
                                )
                            }
                            // 预加载：推荐出现时先把助记等内容生成好，点开即读缓存
                            PreloadFeatureContent(
                                match = featureMatch,
                                dbName = dbName,
                                word = matchedWord,
                            )
                            StudyFeatureMatchBar(
                                match = featureMatch,
                                onAction = {
                                    when (featureMatch.kind) {
                                        StudyPaceMatcher.FeatureKind.EXAMPLE_CONTEXT -> {
                                            closeWordSearch()
                                            showSpellPanel = false
                                            showExamplePanel = true
                                        }
                                        else -> {
                                            askContext = EmbeddedPrompts.wordAskContext(matchedWord)
                                        }
                                    }
                                },
                            )
                        }
                        // 底部悬浮操作栏：液态玻璃底板 + 按钮色彩层级化
                        LiquidGlassBottomBar(
                            backdrop = liquidBackdrop,
                            shape = GlassShapes.Panel,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                LiquidButton(
                                    onClick = { onGrade(0) },
                                    backdrop = liquidBackdrop,
                                    height = 52.dp,
                                    surfaceColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.38f),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        if (isWrong) "不认识 ✓" else if (fuzzyPending) "还不认识" else "不认识",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                                // 模糊只负责翻面，随后让用户明确判断认识还是不认识
                                if (!fuzzyPending) {
                                    LiquidButton(
                                        onClick = {
                                            revealed = true
                                            fuzzyPending = true
                                            fuzzyHintUsed = true
                                            if (!learnedMarked) {
                                                learnedMarked = true
                                                markLearnedOnce()
                                            }
                                        },
                                        backdrop = liquidBackdrop,
                                        height = 52.dp,
                                        surfaceColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            "模糊",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                                LiquidButton(
                                    onClick = { onGrade(2) },
                                    backdrop = liquidBackdrop,
                                    height = 52.dp,
                                    surfaceColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        if (fuzzyPending) "认识了" else "认识",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 就地提问弹窗：把当前单词作为背景，回答在这里直接展示，不必跳到独立对话页
    val askTarget = askContext
    if (askTarget != null) {
        EmbeddedAskDialog(
            context = askTarget,
            availability = askAvailability,
            onDismiss = { askContext = null },
        )
    }

    if (showWordSearch) {
        LiquidGlassDialog(
            backdrop = liquidBackdrop,
            onDismissRequest = { closeWordSearch() },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (searchDone && searchResults.isNotEmpty()) {
                        "查找 \"$searchKeyword\"（${searchResults.size}）"
                    } else {
                        "查找 \"$searchKeyword\""
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = { closeWordSearch() }) {
                    Icon(Icons.Filled.Close, "关闭")
                }
            }
            Spacer(Modifier.height(12.dp))

            if (searchLoading) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                ) {
                    androidx.compose.material3.CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "正在查找可用的词库…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (searchResults.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = searchResults,
                        key = { "${it.dbName}-${it.word.wordId}" },
                    ) { result ->
                        SearchResultRow(
                            backdrop = liquidBackdrop,
                            result = result,
                            currentDb = dbName,
                            onClick = {
                                closeWordSearch()
                                if (result.dbName == dbName && wordQueue != null) {
                                    val idx = wordQueue.indexOf(result.word.wordId)
                                    if (idx >= 0) {
                                        wordHistory.add(currentIndex)
                                        if (wordHistory.size > MAX_WORD_HISTORY) {
                                            wordHistory.removeAt(0)
                                        }
                                        currentIndex = idx
                                    } else {
                                        onNavigateToWord(dbName, result.word.wordId)
                                    }
                                } else {
                                    onNavigateToWord(result.dbName, result.word.wordId)
                                }
                            },
                        )
                    }
                }
            } else if (searchDone) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        Icons.Filled.SearchOff,
                        null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        searchError?.let { "查找失败：$it" }
                            ?: "未找到单词 \"$searchKeyword\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    // 例句面板：上滑触发
    if (showExamplePanel && detail != null) {
        val word = detail!!
        LiquidGlassDialog(
            backdrop = liquidBackdrop,
            onDismissRequest = { showExamplePanel = false },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "${word.headWord} 的例句",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { showExamplePanel = false }) {
                    Icon(Icons.Filled.Close, "关闭")
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                word.sentences.forEach { s ->
                    Spacer(Modifier.height(8.dp))
                    GlassMiniCard(backdrop = liquidBackdrop) {
                        ClickableWordText(s.content ?: "", onWordClick = { openWordSearch(it) })
                        if (!s.cn.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(s.cn, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    // 拼写面板：下滑触发
    if (showSpellPanel && detail != null) {
        val word = detail!!
        LiquidGlassDialog(
            backdrop = liquidBackdrop,
            onDismissRequest = { showSpellPanel = false },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "拼写 ${word.headWord}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { showSpellPanel = false }) {
                    Icon(Icons.Filled.Close, "关闭")
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                word.trans.firstOrNull()?.tranCn ?: "请根据释义拼写单词",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = spellInput,
                onValueChange = { spellInput = it; spellResult = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("输入单词") },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    spellResult = spellInput.trim().equals(word.headWord, ignoreCase = true)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("提交")
            }
            if (spellResult != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    if (spellResult == true) "✓ 正确" else "✗ 正确答案是 ${word.headWord}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (spellResult == true) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    }
}

/**
 * 可折叠分节：默认展开，用户点击标题可收起/再展开。 * 用于短语 / 例句 / 记忆法 / 同义词 / 反义词 / 派生词等辅助信息， * 翻面后直接展示全部内容，需要时再点标题收起。 */
@Composable
private fun CollapsibleSection(
    title: String,
    defaultExpanded: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    // 翻面后背面内容会离开组合，状态随之重建为默认展开态
    var expanded by remember(title, defaultExpanded) { mutableStateOf(defaultExpanded) }
    Spacer(Modifier.height(14.dp))
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { expanded = !expanded }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.weight(1f))
        Text(
            if (expanded) "收起" else "展开",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = if (expanded) "收起$title" else "展开$title",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
    if (expanded) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

/**
 * 背面功能入口小胶囊：例句 / 拼写面板只能由用户主动点击打开， * 不再由滑动或滚动隐式触发。
 */
@Composable
private fun PanelEntryChip(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(120),
        label = "panelChipScale",
    )
    Box(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(50))
            .background(
                MaterialTheme.colorScheme.primaryContainer.copy(
                    alpha = if (enabled) 0.9f else 0.35f,
                )
            )
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(
                alpha = if (enabled) 1f else 0.5f,
            ),
        )
    }
}

/**
 * 详情页骨架屏：模拟 Hero 区 + 释义区布局
 */
@Composable
private fun DetailSkeleton() {
    // 所有占位块共享同一个呼吸动画，避免一次加载起 6 个 InfiniteTransition
    val shimmerAlpha = rememberShimmerAlpha()
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().weight(1f),
            shape = GlassShapes.Card,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                ShimmerBox(
                    alpha = shimmerAlpha,
                    modifier = Modifier
                        .width(200.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.height(16.dp))
                ShimmerBox(
                    alpha = shimmerAlpha,
                    modifier = Modifier
                        .width(160.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ShimmerBox(alpha = shimmerAlpha, modifier = Modifier.size(56.dp).clip(CircleShape))
                    ShimmerBox(alpha = shimmerAlpha, modifier = Modifier.size(56.dp).clip(CircleShape))
                }
            }
        }
        // 底部按钮骨架
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShimmerBox(alpha = shimmerAlpha, modifier = Modifier.weight(1f).height(52.dp).clip(GlassShapes.Item))
            ShimmerBox(alpha = shimmerAlpha, modifier = Modifier.weight(1f).height(52.dp).clip(GlassShapes.Item))
            ShimmerBox(alpha = shimmerAlpha, modifier = Modifier.weight(1f).height(52.dp).clip(GlassShapes.Item))
        }
    }
}

/**
 * 背诵会话包装器：从数据库加载全部 wordId，再以队列模式 * 委托给 [WordDetailScreen] 顺序背诵。点击「开始背诵」即进入。 */
@Composable
fun WordStudyScreen(
    dbName: String,
    startWordId: String? = null,
    reviewQueue: List<String> = emptyList(),
    onBack: () -> Unit,
    onNavigateToWord: (dbName: String, wordId: String) -> Unit,
    onOpenSearch: (dbName: String, query: String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    var wordIds by remember { mutableStateOf<List<String>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }

    // 队列内容参与 key：两次复习数量相同但到期单词不同时也要重新加载
    LaunchedEffect(dbName, reviewQueue) {
        wordIds = null
        loadFailed = false
        val ids = if (reviewQueue.isNotEmpty()) {
            reviewQueue
        } else {
            try {
                withContext(Dispatchers.IO) {
                    val db = DatabaseManager.openDatabase(context, dbName)
                    try {
                        DatabaseManager.getWordList(db).map { it.wordId }
                    } finally {
                        DatabaseManager.release(db)
                    }
                }
            } catch (e: Exception) {
                // 词库文件缺失或损坏：走失败分支给出可返回的提示，不让异常打断协程
                loadFailed = true
                return@LaunchedEffect
            }
        }
        if (ids.isEmpty()) loadFailed = true else wordIds = ids
    }

    /** 上次背到末尾时回到开头，避免每次进入都停在最后一个单词 */
    fun savedStartIndex(ids: List<String>): Int {
        if (ids.isEmpty()) return 0
        val saved = UserLibrary.studyIndex(dbName)
        return if (saved >= ids.lastIndex) 0 else saved.coerceIn(0, ids.lastIndex)
    }

    when {
        wordIds != null -> {
            val ids = checkNotNull(wordIds) { "词库列表尚未加载完成" }
            // 若指定了起始单词，则从该单词开始；否则读取上次进度。
            // 起始下标必须夹到合法范围：
            // ①跨词库跳转时 indexOf 返回 -1；
            // ②回退到的 studyIndex 可能已超出当前词库长度（词库变小 / 切换过词库）。
            // 任何一种都会让下面的 ids[startIdx] 直接越界崩溃。
            val startIdx = if (reviewQueue.isNotEmpty()) {
                0
            } else if (startWordId != null) {
                val found = ids.indexOf(startWordId)
                if (found >= 0) found else savedStartIndex(ids)
            } else {
                savedStartIndex(ids)
            }
            WordDetailScreen(
                dbName = dbName,
                wordId = ids[startIdx],
                onBack = onBack,
                wordQueue = ids,
                startIndex = startIdx,
                onNavigateToWord = onNavigateToWord,
                onOpenSearch = onOpenSearch,
                // 复习队列的下标与整本背诵进度无关，不能写回去
                trackProgress = reviewQueue.isEmpty(),
            )
        }
        loadFailed -> Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "词库为空或加载失败",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onBack, shape = RoundedCornerShape(14.dp)) {
                    Text("返回")
                }
            }
        }
        else -> DetailSkeleton()
    }
}

/**
 * 液态玻璃小卡片：用于短语、例句等辅助信息。 */
@Composable
private fun GlassMiniCard(
    backdrop: Backdrop,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    // 短语与例句数量随词条增长，使用静态磨砂避免每项创建多套离屏缓冲
    LiquidGlassListItem(
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            content = content,
        )
    }
}

/**
 * 紧凑发音按钮：正面使用，不抢单词风头。 */
@Composable
private fun CompactPronounceButton(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = tween(120),
        label = "compactPronounceScale",
    )
    Box(
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f))
            .clickable(interactionSource = interaction, indication = null) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 有道发音需要网络；离线时直接显示卡片内提示，不启动 MediaPlayer 重试 */
private fun hasInternetConnection(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/**
 * 吞掉点击事件：用于词性缩写、中文释义等不可交互文本。 *
 * 背面整张卡片有onClick（轻触翻面），而 Text 本身不消费触摸，
 * 点在词性缩写上会一路冒泡到卡片，导致「点 vt 却翻回正面」。 * 这里用 pointerInput 消费 tap，同时不消费拖动，不影响内部滚动。 */
private fun Modifier.swallowTaps(): Modifier = this.pointerInput(Unit) {
    detectTapGestures { }
}

/**
 * 永远不会是英文单词的词性缩写：出现在任何位置都不做查词链接。 */
private val ALWAYS_POS_TOKENS = setOf(
    "vt", "vi", "adj", "adv", "prep", "pron", "conj", "aux", "abbr", "phr",
)

/**
 * 仅当位于文本开头（词性前缀位置）时才视为词性缩写的 token。 * 这些字母组合本身可能是正常单词（如 art、ad），只在行首排除，避免误伤正文。 */
private val LEADING_POS_TOKENS = ALWAYS_POS_TOKENS + setOf(
    "v", "n", "a", "ad", "art", "num", "int", "pl", "ph", "auxiliary",
)

/**
 * 将文本中的英文单词转换为可点击的链接
 */
@Composable
private fun ClickableWordText(
    text: String,
    onWordClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val wordPattern = remember { Regex("[a-zA-Z]+") }
    // 点击回调随词条变化，用 rememberUpdatedState 保证链接里始终调用最新回调
    val currentOnWordClick = rememberUpdatedState(onWordClick)
    val linkColor = MaterialTheme.colorScheme.primary

    // 用 Compose 官方 LinkAnnotation 承载点击：
    // 之前的 pointerInput + 命中坐标换算会被父级点击/滚动抢手势、
    // 且 pointerInput key 随文本变化反复重启，导致点了没反应。
    val annotatedString = remember(text, linkColor) {
        buildAnnotatedString {
            var lastIndex = 0
            for (match in wordPattern.findAll(text)) {
                val start = match.range.first
                if (start > lastIndex) append(text.substring(lastIndex, start))
                val word = match.value
                // 词性缩写不是单词：直接按普通文本渲染，不注册链接，
                // 避免出现「未找到单词 “vt”」这类无意义查词
                val lower = word.lowercase()
                val isPosAbbr = lower in ALWAYS_POS_TOKENS || (start == 0 && lower in LEADING_POS_TOKENS)
                if (isPosAbbr) {
                    append(word)
                    lastIndex = match.range.last + 1
                    continue
                }
                val linkStart = length
                append(word)
                addLink(
                    LinkAnnotation.Clickable(
                        tag = "word",
                        styles = TextLinkStyles(
                            style = SpanStyle(color = linkColor, textDecoration = TextDecoration.None),
                        ),
                        linkInteractionListener = { currentOnWordClick.value(word) },
                    ),
                    linkStart,
                    length,
                )
                lastIndex = match.range.last + 1
            }
            if (lastIndex < text.length) append(text.substring(lastIndex))
        }
    }

    Text(
        text = annotatedString,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}
