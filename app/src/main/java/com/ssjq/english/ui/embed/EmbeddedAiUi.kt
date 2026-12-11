package com.ssjq.english.ui.embed

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ssjq.english.ai.embed.EmbeddedAiAvailability
import com.ssjq.english.ai.embed.EmbeddedAiHost
import com.ssjq.english.ai.embed.EmbeddedAskContext
import com.ssjq.english.ai.embed.EmbeddedPrompts
import com.ssjq.english.ai.embed.EmbeddedTipCache
import com.ssjq.english.ai.embed.EmbeddedTipEntry
import com.ssjq.english.ai.embed.EmbeddedTipKind
import com.ssjq.english.ai.embed.EmbeddedTipPolicy
import com.ssjq.english.data.WordDetail
import com.ssjq.english.ui.common.glassShadow
import com.ssjq.english.ui.common.LiquidGlassCard
import com.ssjq.english.ui.glass.LiquidCard
import com.ssjq.english.ui.glass.MochiGlassTier
import com.ssjq.english.ui.common.LiquidGlassDialog
import com.ssjq.english.ui.glass.GlassQuality
import com.ssjq.english.ui.glass.GlassShapes
import com.ssjq.english.ui.glass.LocalAppBackdrop
import com.kyant.backdrop.highlight.Highlight
import kotlinx.coroutines.launch

/**
 * 读取嵌入式提示总开关的统一状态。
 *
 * 首页设置栏写入开关后，所有嵌入式提示区块都在同一帧拿到新值，
 * 不必等页面回到前台重新查询偏好存储。
 */
@Composable
fun rememberEmbeddedTipsEnabled(): Boolean {
    val enabled by EmbeddedAiHost.tipsEnabled.collectAsState()
    return enabled
}

/**
 * 读取当前嵌入式 AI 是否可用。
 *
 * 状态会读文件确认权重完整性，所以放在 IO 线程；页面回到前台、总开关切换时
 * 各重查一次，用户在设置里开关、或者刚下载完模型回到页面，界面都能立刻跟上。
 */
@Composable
private fun rememberAiAvailability(respectTipsSwitch: Boolean): EmbeddedAiAvailability {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tipsEnabled = if (respectTipsSwitch) rememberEmbeddedTipsEnabled() else true
    var availability by remember {
        mutableStateOf(
            if (tipsEnabled) {
                EmbeddedAiAvailability.MODEL_MISSING
            } else {
                EmbeddedAiAvailability.DISABLED
            },
        )
    }
    var refreshToken by remember { mutableStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshToken += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(refreshToken, tipsEnabled) {
        availability = if (tipsEnabled) {
            EmbeddedAiHost.availability(context)
        } else {
            EmbeddedAiAvailability.DISABLED
        }
    }
    if (!tipsEnabled) return EmbeddedAiAvailability.DISABLED
    return availability
}

/** 可选提示用的可用性：跟随「AI 提示」总开关 */
@Composable
fun rememberEmbeddedAiAvailability(): EmbeddedAiAvailability =
    rememberAiAvailability(respectTipsSwitch = true)

/** 核心 AI 用的可用性：例句生成与就地提问不受提示开关影响 */
@Composable
fun rememberCoreAiAvailability(): EmbeddedAiAvailability =
    rememberAiAvailability(respectTipsSwitch = false)

/**
 * 首页的每日一句。
 *
 * 三层降级：
 * 1. 用户关了嵌入式提示 → 整块隐藏，首页回到纯本地状态，正在进行的生成随组合取消；
 * 2. 模型还没下好 → 显示不依赖 AI 的静态学习提示，不出现空白；
 * 3. 模型可用 → 命中当天缓存直接显示，否则异步生成，生成期间先显示静态提示。
 *
 * [enabled] 由调用方传入总开关当前值，与偏好存储同源，关闭时本函数立即返回，
 * 打开后重新走一遍缓存与生成流程，卡片可以恢复显示。
 */
@Composable
fun EmbeddedHomeDailyTip(
    dbName: String,
    bookName: String,
    dueCount: Int,
    wrongCount: Int,
    remainingWords: Int,
    goalWords: Int,
    streakDays: Int,
    fallbackMessage: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val availability = rememberEmbeddedAiAvailability()
    if (availability == EmbeddedAiAvailability.DISABLED) return

    val context = LocalContext.current
    val day = remember { EmbeddedTipPolicy.dayStamp(System.currentTimeMillis()) }
    // 键里带上三个指标的档位：同档内数量变化复用已生成的提示，跨档才重新推理
    val cacheKey = remember(dbName, day, dueCount, wrongCount, remainingWords) {
        EmbeddedTipPolicy.homeKey(dbName, day, dueCount, wrongCount, remainingWords)
    }
    var tipText by remember(cacheKey) {
        mutableStateOf(EmbeddedTipCache.read(context, cacheKey)?.text)
    }
    var generating by remember(cacheKey) { mutableStateOf(false) }

    // enabled 进 key：开关一关，这个协程被取消，正在进行的生成随之中断
    LaunchedEffect(cacheKey, availability, enabled) {
        if (!enabled) return@LaunchedEffect
        if (availability != EmbeddedAiAvailability.AVAILABLE) return@LaunchedEffect
        if (!tipText.isNullOrBlank()) return@LaunchedEffect
        generating = true
        val raw = EmbeddedAiHost.generate(
            context = context,
            messages = EmbeddedPrompts.homeDaily(
                bookName = bookName,
                dueCount = dueCount,
                wrongCount = wrongCount,
                remainingWords = remainingWords,
                goalWords = goalWords,
                streakDays = streakDays,
            ),
            timeoutMillis = EmbeddedTipPolicy.HOME_TIMEOUT_MILLIS,
        )
        val cleaned = raw?.let {
            EmbeddedTipPolicy.sanitizeFor(EmbeddedTipKind.HOME_DAILY, it)
        }.orEmpty()
        if (EmbeddedTipPolicy.isUsable(cleaned)) {
            EmbeddedTipCache.write(
                context,
                EmbeddedTipEntry(
                    key = cacheKey,
                    kind = EmbeddedTipKind.HOME_DAILY.name,
                    text = cleaned,
                    day = day,
                    createdAt = System.currentTimeMillis(),
                ),
            )
            tipText = cleaned
        }
        generating = false
    }

    val shown = tipText?.takeIf { it.isNotBlank() } ?: fallbackMessage
    LiquidCard(
        backdrop = LocalAppBackdrop.current,
        modifier = modifier.fillMaxWidth(),
        shape = GlassShapes.Card,
        tier = MochiGlassTier.Regular,
        surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "今日提示",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (generating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                    )
                } else if (!tipText.isNullOrBlank()) {
                    Text(
                        text = "AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = shown,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 单词详情里的 AI 提示区块：助记 + 易混词辨析。
 *
 * 结果按单词缓存，重复进同一个词不再推理；模型不可用或生成失败时整块不渲染，
 * 原有的释义、例句、记忆法不受影响。
 */
@Composable
fun EmbeddedWordTipSection(
    dbName: String,
    word: WordDetail,
    onAsk: (EmbeddedAskContext) -> Unit,
    modifier: Modifier = Modifier,
) {
    val availability = rememberEmbeddedAiAvailability()
    if (availability == EmbeddedAiAvailability.DISABLED) return
    if (availability != EmbeddedAiAvailability.AVAILABLE) {
        // 模型还没就绪：整块不再消失，留一行轻量引导 + 提问入口，
        // 提问面板自己会说明「尚未就绪」，用户不会被一个空白区块困住
        Column(modifier = modifier.fillMaxWidth()) {
            EmbeddedUnavailableHint(text = "本地 AI 未就绪，下载模型后这里会给出助记与易混词。")
            AskEntryRow(onClick = { onAsk(EmbeddedPrompts.wordAskContext(word)) })
        }
        return
    }

    val context = LocalContext.current
    val cacheKey = remember(dbName, word.wordId) {
        EmbeddedTipPolicy.wordKey(dbName, word.wordId)
    }
    var tipText by remember(cacheKey) {
        mutableStateOf(EmbeddedTipCache.read(context, cacheKey)?.text)
    }
    var generating by remember(cacheKey) { mutableStateOf(false) }
    var expanded by remember(cacheKey) { mutableStateOf(true) }

    LaunchedEffect(cacheKey) {
        if (!tipText.isNullOrBlank()) return@LaunchedEffect
        generating = true
        val raw = EmbeddedAiHost.generate(
            context = context,
            messages = EmbeddedPrompts.wordDetail(
                headWord = word.headWord,
                translation = EmbeddedPrompts.summarizeTranslation(word),
                remMethod = word.remMethod.orEmpty(),
                phrase = EmbeddedPrompts.summarizePhrases(word),
            ),
            timeoutMillis = EmbeddedTipPolicy.WORD_TIMEOUT_MILLIS,
        )
        val cleaned = raw?.let {
            EmbeddedTipPolicy.sanitizeFor(EmbeddedTipKind.WORD_DETAIL, it)
        }.orEmpty()
        if (EmbeddedTipPolicy.isUsable(cleaned)) {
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
            tipText = cleaned
        }
        generating = false
    }

    // 生成中且没有缓存时先不占位置，避免单词页高度跳动
    if (tipText.isNullOrBlank() && !generating) {
        AskEntryRow(onClick = { onAsk(EmbeddedPrompts.wordAskContext(word)) }, modifier = modifier)
        return
    }

    LiquidCard(
        backdrop = LocalAppBackdrop.current,
        modifier = modifier.fillMaxWidth(),
        shape = GlassShapes.Card,
        tier = MochiGlassTier.Regular,
        surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .animateContentSize(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "AI 记忆提示",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (generating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.5.dp,
                    )
                } else {
                    Text(
                        text = if (expanded) "收起" else "展开",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                if (tipText.isNullOrBlank()) {
                    Text(
                        text = "正在为这个词生成助记…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = tipText.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(onClick = { onAsk(EmbeddedPrompts.wordAskContext(word)) }) {
                    Text(text = "就这个词问 AI", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** 只有提问入口、没有提示正文的轻量行，用于提示为空时仍保留就地提问的能力 */
@Composable
private fun AskEntryRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier) {
        Text(text = "就这个词问 AI", style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * 答错后的一句话辨析。
 *
 * 只在答错状态下渲染；同一题按缓存键只生成一次，模型不可用、开关关闭或生成失败时
 * 整块不显示，判题与跳转不受影响。
 */
@Composable
fun EmbeddedWrongAnswerTip(
    dbName: String,
    wordId: String,
    promptText: String,
    correctAnswer: String,
    userAnswer: String,
    modifier: Modifier = Modifier,
) {
    if (!EmbeddedAiHost.isWrongAnswerTipEnabled()) return
    val availability = rememberEmbeddedAiAvailability()
    if (availability == EmbeddedAiAvailability.DISABLED) return
    if (availability != EmbeddedAiAvailability.AVAILABLE) {
        // 未就绪时只给一行引导，不占答错卡片的主要位置；总开关关闭时上面已直接返回
        EmbeddedUnavailableHint(
            text = "本地 AI 未就绪，模型下载好后这里会给一句辨析。",
            modifier = modifier,
        )
        return
    }

    val context = LocalContext.current
    val cacheKey = remember(dbName, wordId, correctAnswer) {
        EmbeddedTipPolicy.wrongKey(dbName, wordId, correctAnswer)
    }
    var tipText by remember(cacheKey) {
        mutableStateOf(EmbeddedTipCache.read(context, cacheKey)?.text)
    }

    LaunchedEffect(cacheKey) {
        if (!tipText.isNullOrBlank()) return@LaunchedEffect
        val raw = EmbeddedAiHost.generate(
            context = context,
            messages = EmbeddedPrompts.wrongAnswer(promptText, correctAnswer, userAnswer),
            timeoutMillis = EmbeddedTipPolicy.WRONG_TIMEOUT_MILLIS,
        )
        val cleaned = raw?.let {
            EmbeddedTipPolicy.sanitizeFor(EmbeddedTipKind.WRONG_ANSWER, it)
        }.orEmpty()
        if (EmbeddedTipPolicy.isUsable(cleaned)) {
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
            tipText = cleaned
        }
    }

    val shown = tipText?.takeIf { it.isNotBlank() } ?: return
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "一句话辨析",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = shown, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * 就地提问面板：把当前单词或题目作为背景，不必先跳到独立对话页。
 *
 * 回答只在面板内展示；模型不可用时给出中性说明，不抛错也不留空白。
 */
@Composable
fun EmbeddedAskDialog(
    context: EmbeddedAskContext,
    availability: EmbeddedAiAvailability,
    onDismiss: () -> Unit,
) {
    val appContext = LocalContext.current
    val scope = rememberCoroutineScope()
    var question by remember(context) { mutableStateOf(context.presets.firstOrNull().orEmpty()) }
    var answer by remember(context) { mutableStateOf("") }
    var asking by remember(context) { mutableStateOf(false) }
    var failed by remember(context) { mutableStateOf(false) }

    fun submit() {
        val text = question.trim()
        if (text.isEmpty() || asking) return
        if (availability != EmbeddedAiAvailability.AVAILABLE) return
        asking = true
        failed = false
        answer = ""
        scope.launch {
            val raw = EmbeddedAiHost.generate(
                context = appContext,
                messages = EmbeddedPrompts.ask(context, text),
                timeoutMillis = EmbeddedTipPolicy.ASK_TIMEOUT_MILLIS,
            )
            val cleaned = raw?.let { EmbeddedTipPolicy.sanitizeAnswer(it) }.orEmpty()
            if (EmbeddedTipPolicy.isUsable(cleaned)) {
                answer = cleaned
            } else {
                failed = true
            }
            asking = false
        }
    }

    LiquidGlassDialog(
        backdrop = LocalAppBackdrop.current,
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = context.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = context.background,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            context.presets.take(2).forEach { preset ->
                TextButton(
                    onClick = { question = preset },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 8.dp,
                        vertical = 2.dp,
                    ),
                ) {
                    Text(text = preset, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4,
            placeholder = { Text(text = "想问什么？") },
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { submit() },
                enabled = availability == EmbeddedAiAvailability.AVAILABLE && !asking,
            ) {
                Text(text = if (asking) "正在回答…" else "提问")
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onDismiss) { Text(text = "关闭") }
        }
        if (availability != EmbeddedAiAvailability.AVAILABLE) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "本地模型尚未就绪，下载完成后即可在这里直接提问。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (asking || answer.isNotBlank() || failed) {
            Spacer(modifier = Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = when {
                        asking -> "正在本地推理，请稍候…"
                        failed -> "这次没能生成回答，可以换个问法再试。"
                        else -> answer
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Start,
                )
            }
        }
    }
}
