package com.ssjq.english.ui.embed

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ssjq.english.ai.ChatMessage
import com.ssjq.english.ai.embed.EmbeddedAiAvailability
import com.ssjq.english.ai.embed.EmbeddedAiHost
import com.ssjq.english.ai.embed.EmbeddedAskContext
import com.ssjq.english.ai.embed.EmbeddedPrompts
import com.ssjq.english.ai.embed.EmbeddedTipCache
import com.ssjq.english.ai.embed.EmbeddedTipEntry
import com.ssjq.english.ai.embed.EmbeddedTipKind
import com.ssjq.english.ai.embed.EmbeddedTipPolicy
import com.ssjq.english.data.StudyPaceMatcher
import com.ssjq.english.data.WordDetail
import com.ssjq.english.quiz.QuizMode
import com.ssjq.english.ui.common.LiquidGlassCard
import com.ssjq.english.ui.common.glassShadow
import com.ssjq.english.ui.glass.GlassQuality
import com.ssjq.english.ui.glass.GlassShapes
import com.ssjq.english.ui.glass.LocalAppBackdrop
import com.kyant.backdrop.highlight.Highlight

/**
 * 嵌入式提示的通用状态：正文 + 是否正在生成。
 *
 * 三类新增提示（短语用法、出题建议、结果复盘）的加载/缓存/超时逻辑完全一致，
 * 抽成一个函数，避免每处各写一遍缓存键与降级分支。
 */
internal data class EmbeddedTipState(
    val text: String?,
    val generating: Boolean,
)

/**
 * 读缓存 → 命中直接返回；未命中且模型可用时异步生成一次并落盘。
 *
 * 生成超时、失败、输出不可用时静默放弃，界面按「没有提示」处理，
 * 绝不阻塞主线程，也不影响原有的单词、判题与结果页内容。
 */
@Composable
internal fun rememberEmbeddedTipState(
    kind: EmbeddedTipKind,
    cacheKey: String,
    availability: EmbeddedAiAvailability,
    messages: () -> List<ChatMessage>,
): EmbeddedTipState {
    val context = LocalContext.current
    var text by remember(cacheKey) {
        mutableStateOf(EmbeddedTipCache.read(context, cacheKey)?.text)
    }
    var generating by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey, availability) {
        if (availability != EmbeddedAiAvailability.AVAILABLE) return@LaunchedEffect
        if (!text.isNullOrBlank()) return@LaunchedEffect
        generating = true
        val raw = EmbeddedAiHost.generate(
            context = context,
            messages = messages(),
            timeoutMillis = EmbeddedTipPolicy.timeoutMillis(kind),
        )
        val cleaned = raw?.let { EmbeddedTipPolicy.sanitizeFor(kind, it) }.orEmpty()
        if (EmbeddedTipPolicy.isUsable(cleaned)) {
            EmbeddedTipCache.write(
                context,
                EmbeddedTipEntry(
                    key = cacheKey,
                    kind = kind.name,
                    text = cleaned,
                    day = EmbeddedTipPolicy.dayStamp(System.currentTimeMillis()),
                    createdAt = System.currentTimeMillis(),
                ),
            )
            text = cleaned
        }
        generating = false
    }

    return EmbeddedTipState(text = text, generating = generating)
}

/**
 * 单词详情「短语」折叠区里的用法提示。
 *
 * 只讲这批短语里最常用的一个搭配该怎么用；模型未就绪时不再整块消失，
 * 而是留一行轻量引导，并保留「就这些短语问 AI」入口。
 */
@Composable
fun EmbeddedPhraseTipSection(
    dbName: String,
    word: WordDetail,
    onAsk: (EmbeddedAskContext) -> Unit,
    modifier: Modifier = Modifier,
) {
    val availability = rememberEmbeddedAiAvailability()
    if (availability == EmbeddedAiAvailability.DISABLED) return

    val lines = remember(word.wordId) { EmbeddedPrompts.phraseLines(word) }
    // 没有短语时这个区块没有可讲的内容，直接不介入
    if (lines.isBlank()) return

    val cacheKey = remember(dbName, word.wordId) {
        EmbeddedTipPolicy.phraseKey(dbName, word.wordId)
    }
    val state = rememberEmbeddedTipState(
        kind = EmbeddedTipKind.PHRASE_DETAIL,
        cacheKey = cacheKey,
        availability = availability,
        messages = {
            EmbeddedPrompts.phraseDetail(
                headWord = word.headWord,
                phrases = lines,
            )
        },
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "短语用法",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            if (state.generating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.5.dp,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        when {
            !state.text.isNullOrBlank() -> Text(
                text = state.text.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
            )
            state.generating -> Text(
                text = "正在整理这些短语的用法…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> EmbeddedUnavailableHint(
                text = "本地 AI 未就绪，下载模型后这里会讲这些短语怎么用。",
            )
        }
        TextButton(
            onClick = { onAsk(EmbeddedPrompts.phraseAskContext(word)) },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = 6.dp,
                vertical = 0.dp,
            ),
        ) {
            Text(text = "就这些短语问 AI", style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * 疯狂刷题的出题建议：依据题源、可用词数和错题量推荐一种题型。
 *
 * 建议里出现的题型名称会被解析出来，用户点一下就套用到题型勾选上；
 * 关闭 AI 提示时整块隐藏，模型未就绪时只留一行引导。
 */
@Composable
fun EmbeddedQuizPlanTip(
    bookName: String,
    sourceLabel: String,
    availableCount: Int,
    wrongCount: Int,
    currentModes: Set<QuizMode>,
    onApplyModes: (Set<QuizMode>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val availability = rememberEmbeddedAiAvailability()
    if (availability == EmbeddedAiAvailability.DISABLED) return

    val day = remember { EmbeddedTipPolicy.dayStamp(System.currentTimeMillis()) }
    val cacheKey = remember(bookName, day) {
        EmbeddedTipPolicy.quizPlanKey(bookName, day)
    }
    val state = rememberEmbeddedTipState(
        kind = EmbeddedTipKind.QUIZ_PLAN,
        cacheKey = cacheKey,
        availability = availability,
        messages = {
            EmbeddedPrompts.quizPlan(
                bookName = bookName,
                sourceLabel = sourceLabel,
                availableCount = availableCount,
                wrongCount = wrongCount,
                modes = QuizMode.all.map { it.label },
            )
        },
    )

    // 模型只会原样点名一个题型，按名称反查即可，不需要额外解析格式
    val suggested = remember(state.text) {
        val content = state.text.orEmpty()
        QuizMode.all.filter { content.contains(it.label) }
    }

    LiquidGlassCard(
        backdrop = LocalAppBackdrop.current,
        modifier = modifier.fillMaxWidth(),
        shape = GlassShapes.Item,
        blurRadius = GlassQuality.adaptiveBlur(5.dp, 0.9f),
        lensHeight = 10.dp,
        lensAmount = 16.dp,
        surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shadow = glassShadow(10.dp, 0.10f),
        highlight = Highlight.Default.copy(alpha = 0.5f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "出题建议",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                if (state.generating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(10.dp),
                        strokeWidth = 1.5.dp,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            when {
                !state.text.isNullOrBlank() -> Text(
                    text = state.text.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                )
                state.generating -> Text(
                    text = "正在看你的错题，给一个题型建议…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> EmbeddedUnavailableHint(
                    text = "本地 AI 未就绪，下载模型后这里会建议今天先练哪种题型。",
                )
            }
            val target = suggested.toSet()
            if (target.isNotEmpty() && target != currentModes) {
                TextButton(
                    onClick = { onApplyModes(target) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 6.dp,
                        vertical = 0.dp,
                    ),
                ) {
                    Text(
                        text = "套用建议 · ${suggested.joinToString("、") { it.label }}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

/**
 * 结果页的一句话复盘。
 *
 * 不重复正确率（页面上已经用大字显示），只给一个下一步动作；
 * 按词库 + 当天 + 题量缓存，同一轮结果重复进入不重复推理。
 */
@Composable
fun EmbeddedSessionSummaryTip(
    dbName: String,
    correctCount: Int,
    totalCount: Int,
    wrongWords: Int,
    modifier: Modifier = Modifier,
) {
    if (totalCount <= 0) return
    val availability = rememberEmbeddedAiAvailability()
    if (availability == EmbeddedAiAvailability.DISABLED) return

    val day = remember { EmbeddedTipPolicy.dayStamp(System.currentTimeMillis()) }
    val cacheKey = remember(dbName, day, totalCount) {
        EmbeddedTipPolicy.sessionKey(dbName, day, totalCount)
    }
    val state = rememberEmbeddedTipState(
        kind = EmbeddedTipKind.SESSION_SUMMARY,
        cacheKey = cacheKey,
        availability = availability,
        messages = {
            EmbeddedPrompts.sessionSummary(
                bookName = dbName,
                correct = correctCount,
                total = totalCount,
                wrongWords = wrongWords,
            )
        },
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "下一步建议",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            if (state.generating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.5.dp,
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        when {
            !state.text.isNullOrBlank() -> Text(
                text = state.text.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
            )
            state.generating -> Text(
                text = "正在总结这一轮…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> EmbeddedUnavailableHint(
                text = "本地 AI 未就绪，下载模型后这里会给一句下一步建议。",
            )
        }
    }
}

/** 轻量提示行：只在模型未就绪时出现，不占卡片、不挡住原有内容 */
@Composable
internal fun EmbeddedUnavailableHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
        fontWeight = FontWeight.Normal,
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * 学习节奏推荐条：把「做题速度 + 正确率」匹配出的功能做成一个可点的入口。
 *
 * 词卡学习与答题测验共用，动作由调用方按场景分派到例句、助记或就地提问。
 */
@Composable
fun StudyFeatureMatchBar(
    match: StudyPaceMatcher.FeatureMatch,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = match.title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = match.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        TextButton(onClick = onAction) {
            Text(match.actionLabel, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * 预加载匹配功能的内容：推荐条一出现就提前把提示生成好写进缓存，
 * 用户点开对应功能时直接命中，不必再等推理。
 *
 * 只在缓存未命中时生成，重复触发不会重复推理；
 * 模型未就绪时静默放弃，界面照常显示推荐条。
 */
@Composable
fun PreloadFeatureContent(
    match: StudyPaceMatcher.FeatureMatch,
    dbName: String,
    word: WordDetail?,
    promptText: String? = null,
    correctAnswer: String? = null,
    userAnswer: String? = null,
) {
    val context = LocalContext.current
    val availability = rememberCoreAiAvailability()
    LaunchedEffect(match.kind, dbName, word?.wordId, promptText, correctAnswer) {
        if (availability != EmbeddedAiAvailability.AVAILABLE) return@LaunchedEffect
        when (match.kind) {
            // 助记提速与重点突破都吃助记内容，提前生成同一条提示
            StudyPaceMatcher.FeatureKind.MNEMONIC_BOOST,
            StudyPaceMatcher.FeatureKind.FOCUS_BREAKTHROUGH,
            -> preloadWordTip(context, dbName, word)

            // 例句语境要看搭配怎么用，提前备好短语用法
            StudyPaceMatcher.FeatureKind.EXAMPLE_CONTEXT -> preloadPhraseTip(context, dbName, word)

            // 拓展刷题走就地提问，把预设问题的背景拼好没有额外成本，不做推理
            StudyPaceMatcher.FeatureKind.CHALLENGE_QUIZ -> Unit
        }
        // 答题场景的重点突破还会用到答错辨析，有上下文就一起备好
        if (match.kind == StudyPaceMatcher.FeatureKind.FOCUS_BREAKTHROUGH &&
            promptText != null && correctAnswer != null && userAnswer != null
        ) {
            preloadWrongAnswerTip(context, dbName, word, promptText, correctAnswer, userAnswer)
        }
    }
}

/** 预生成单词助记与易混词辨析，按单词长期缓存 */
private suspend fun preloadWordTip(
    context: android.content.Context,
    dbName: String,
    word: WordDetail?,
) {
    val target = word ?: return
    val cacheKey = EmbeddedTipPolicy.wordKey(dbName, target.wordId)
    if (EmbeddedTipCache.read(context, cacheKey) != null) return
    val raw = EmbeddedAiHost.generate(
        context = context,
        messages = EmbeddedPrompts.wordDetail(
            headWord = target.headWord,
            translation = EmbeddedPrompts.summarizeTranslation(target),
            remMethod = target.remMethod.orEmpty(),
            phrase = EmbeddedPrompts.summarizePhrases(target),
        ),
        timeoutMillis = EmbeddedTipPolicy.WORD_TIMEOUT_MILLIS,
    ) ?: return
    val cleaned = EmbeddedTipPolicy.sanitizeFor(EmbeddedTipKind.WORD_DETAIL, raw)
    if (!EmbeddedTipPolicy.isUsable(cleaned)) return
    EmbeddedTipCache.write(
        context,
        EmbeddedTipEntry(
            key = cacheKey,
            kind = EmbeddedTipKind.WORD_DETAIL.name,
            text = cleaned,
            day = EmbeddedTipPolicy.dayStamp(System.currentTimeMillis()),
            createdAt = System.currentTimeMillis(),
        ),
    )
}

/** 预生成短语用法提示，按单词长期缓存 */
private suspend fun preloadPhraseTip(
    context: android.content.Context,
    dbName: String,
    word: WordDetail?,
) {
    val target = word ?: return
    val lines = EmbeddedPrompts.phraseLines(target)
    if (lines.isBlank()) return
    val cacheKey = EmbeddedTipPolicy.phraseKey(dbName, target.wordId)
    if (EmbeddedTipCache.read(context, cacheKey) != null) return
    val raw = EmbeddedAiHost.generate(
        context = context,
        messages = EmbeddedPrompts.phraseDetail(headWord = target.headWord, phrases = lines),
        timeoutMillis = EmbeddedTipPolicy.PHRASE_TIMEOUT_MILLIS,
    ) ?: return
    val cleaned = EmbeddedTipPolicy.sanitizeFor(EmbeddedTipKind.PHRASE_DETAIL, raw)
    if (!EmbeddedTipPolicy.isUsable(cleaned)) return
    EmbeddedTipCache.write(
        context,
        EmbeddedTipEntry(
            key = cacheKey,
            kind = EmbeddedTipKind.PHRASE_DETAIL.name,
            text = cleaned,
            day = EmbeddedTipPolicy.dayStamp(System.currentTimeMillis()),
            createdAt = System.currentTimeMillis(),
        ),
    )
}

/** 预生成答错辨析，按题目缓存 */
private suspend fun preloadWrongAnswerTip(
    context: android.content.Context,
    dbName: String,
    word: WordDetail?,
    promptText: String,
    correctAnswer: String,
    userAnswer: String,
) {
    val target = word ?: return
    val cacheKey = EmbeddedTipPolicy.wrongKey(dbName, target.wordId, correctAnswer)
    if (EmbeddedTipCache.read(context, cacheKey) != null) return
    val raw = EmbeddedAiHost.generate(
        context = context,
        messages = EmbeddedPrompts.wrongAnswer(
            promptText = promptText,
            correctAnswer = correctAnswer,
            userAnswer = userAnswer,
        ),
        timeoutMillis = EmbeddedTipPolicy.WRONG_TIMEOUT_MILLIS,
    ) ?: return
    val cleaned = EmbeddedTipPolicy.sanitizeFor(EmbeddedTipKind.WRONG_ANSWER, raw)
    if (!EmbeddedTipPolicy.isUsable(cleaned)) return
    EmbeddedTipCache.write(
        context,
        EmbeddedTipEntry(
            key = cacheKey,
            kind = EmbeddedTipKind.WRONG_ANSWER.name,
            text = cleaned,
            day = EmbeddedTipPolicy.dayStamp(System.currentTimeMillis()),
            createdAt = System.currentTimeMillis(),
        ),
    )
}
