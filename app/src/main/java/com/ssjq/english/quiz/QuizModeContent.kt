package com.ssjq.english.quiz

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ssjq.english.R
import com.ssjq.english.ui.glass.GlassQuality
import com.ssjq.english.ui.glass.LiquidButton
import com.ssjq.english.ui.glass.LiquidCard
import com.ssjq.english.ui.glass.LocalAppBackdrop
import kotlin.math.max

/** 选项按钮状态 */
enum class OptionState { Idle, Correct, Wrong, WrongHighlight }

/**
 * 通用选项按钮：
 * - Idle：白底灰边
 * - Correct：绿底白字 + ✓
 * - Wrong：红底白字 + ✗（用户选错的那个）
 * - WrongHighlight：浅绿边（正确答案，在用户选错时高亮）
 */
@Composable
fun OptionButton(
    text: String,
    state: OptionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 选项含义：词组题答完后每个选项下方补一行解释，
     * 其它题型不需要时保持空串，布局与原来一致。
     */
    meaning: String = "",
) {
    val containerColor by animateColorAsState(
        targetValue = when (state) {
            OptionState.Idle -> MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
            OptionState.Correct -> MaterialTheme.colorScheme.primary
            OptionState.Wrong -> MaterialTheme.colorScheme.error
            OptionState.WrongHighlight -> MaterialTheme.colorScheme.primaryContainer
        },
        animationSpec = tween(200),
        label = "optColor",
    )
    val contentColor by animateColorAsState(
        targetValue = when (state) {
            OptionState.Idle -> MaterialTheme.colorScheme.onSurface
            OptionState.Correct -> MaterialTheme.colorScheme.onPrimary
            OptionState.Wrong -> MaterialTheme.colorScheme.onError
            OptionState.WrongHighlight -> MaterialTheme.colorScheme.onPrimaryContainer
        },
        animationSpec = tween(200),
        label = "optText",
    )
    val borderColor by animateColorAsState(
        targetValue = when (state) {
            OptionState.Idle -> MaterialTheme.colorScheme.outlineVariant
            OptionState.Correct -> MaterialTheme.colorScheme.primary
            OptionState.Wrong -> MaterialTheme.colorScheme.error
            OptionState.WrongHighlight -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(200),
        label = "optBorder",
    )
    // 判题瞬间从选项中心扩散两道液面涟漪，正确与错误用各自的语义色
    val splash = remember { Animatable(0f) }
    LaunchedEffect(state) {
        if (state == OptionState.Idle) {
            splash.snapTo(0f)
        } else {
            splash.snapTo(0f)
            splash.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
        }
    }

    LiquidCard(
        backdrop = LocalAppBackdrop.current,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (state == OptionState.Idle) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                }
            ),
        shape = RoundedCornerShape(16.dp),
        blurRadius = GlassQuality.adaptiveBlur(4.dp, 0.9f),
        lensHeight = 8.dp,
        lensAmount = 14.dp,
        surfaceColor = containerColor.copy(alpha = 0.82f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = if (isEnglishText(text)) FontFamily.Serif else FontFamily.Default,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                )
                if (meaning.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = meaning,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.75f),
                    )
                }
            }
            if (state == OptionState.Correct) {
                Icon(Icons.Filled.Check, "正确", tint = contentColor, modifier = Modifier.size(20.dp))
            } else if (state == OptionState.Wrong) {
                Icon(Icons.Filled.Close, "错误", tint = contentColor, modifier = Modifier.size(20.dp))
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val progress = splash.value
            if (progress > 0.01f && progress < 0.99f) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = max(size.width, size.height) * 0.62f * progress
                drawCircle(
                    color = borderColor.copy(alpha = (1f - progress) * 0.55f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx()),
                )
                drawCircle(
                    color = borderColor.copy(alpha = (1f - progress) * 0.22f),
                    radius = radius * 0.74f,
                    center = center,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
    }
}

/** 简单判断文本是否为英文 */
private fun isEnglishText(text: String): Boolean {
    return text.all { it.isLetter() && it.code < 256 || it in " -'" } && text.any { it.isLetter() }
}

/**
 * 8 种模式的题目区 UI，按 mode 分发。
 */
@Composable
fun QuizModeContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    spellingInput: String,
    onSelectOption: (String) -> Unit,
    onSpellingChange: (String) -> Unit,
    onSpellingSubmit: () -> Unit,
    onReplayAudio: () -> Unit,
    modifier: Modifier = Modifier,
    /** 例句听力题：是否在题面上显示例句文本（用户偏好，切换后立即生效） */
    sentenceVisible: Boolean = false,
    /** 例句音频加载失败：例句题必须明确告知，不能静默 */
    speechFailed: Boolean = false,
    /** 例句生成失败后的重试入口 */
    onRetrySentence: () -> Unit = {},
    /** 例句生成失败后的跳过入口 */
    onSkipQuestion: () -> Unit = {},
    /** 本地模型不可用或生成失败后，把本题改为听音辨意 */
    onFallbackToAudio: () -> Unit = {},
) {
    when (question.mode) {
        is QuizMode.EnSelectCn -> EnSelectCnContent(
            question = question,
            answerResult = answerResult,
            onSelect = onSelectOption,
            modifier = modifier,
        )
        is QuizMode.CnSelectEn -> CnSelectEnContent(
            question = question,
            answerResult = answerResult,
            onSelect = onSelectOption,
            onReplayAudio = onReplayAudio,
            modifier = modifier,
        )
        is QuizMode.AudioSelect -> AudioSelectContent(
            question = question,
            answerResult = answerResult,
            speechFailed = speechFailed,
            onSelect = onSelectOption,
            onReplay = onReplayAudio,
            modifier = modifier,
        )
        is QuizMode.Spelling -> SpellingContent(
            question = question,
            answerResult = answerResult,
            input = spellingInput,
            onInputChange = onSpellingChange,
            onSubmit = onSpellingSubmit,
            onReplayAudio = onReplayAudio,
            modifier = modifier,
        )
        is QuizMode.AudioSpelling -> AudioSpellingContent(
            question = question,
            answerResult = answerResult,
            speechFailed = speechFailed,
            input = spellingInput,
            onInputChange = onSpellingChange,
            onSubmit = onSpellingSubmit,
            onReplayAudio = onReplayAudio,
            modifier = modifier,
        )
        is QuizMode.PhraseEnSelectCn -> PhraseEnSelectCnContent(
            question = question,
            answerResult = answerResult,
            onSelect = onSelectOption,
            modifier = modifier,
        )
        is QuizMode.PhraseCnSelectEn -> PhraseCnSelectEnContent(
            question = question,
            answerResult = answerResult,
            onSelect = onSelectOption,
            modifier = modifier,
        )
        is QuizMode.SentenceSelect -> SentenceSelectContent(
            question = question,
            answerResult = answerResult,
            sentenceVisible = sentenceVisible,
            speechFailed = speechFailed,
            onSelect = onSelectOption,
            onReplay = onReplayAudio,
            onRetry = onRetrySentence,
            onSkip = onSkipQuestion,
            onFallback = onFallbackToAudio,
            modifier = modifier,
        )
    }
}

/**
 * 例句听力：中央播放按钮 + 可选例句文本 + 4 个中文选项。
 *
 * 例句文本默认隐藏（纯听力），用户在顶栏打开「显示例句」后立即显示；
 * 例句还在生成时给出加载态，生成失败时给出重试与跳过，避免卡在一道无解题上。
 */
@Composable
private fun SentenceSelectContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    sentenceVisible: Boolean,
    speechFailed: Boolean,
    onSelect: (String) -> Unit,
    onReplay: () -> Unit,
    onRetry: () -> Unit,
    onSkip: () -> Unit,
    onFallback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sentence = question.sentence?.takeIf { it.isNotBlank() }
    val idle = answerResult is AnswerResult.Idle

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            question.promptText,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        IconButton(
            onClick = onReplay,
            enabled = sentence != null,
            modifier = Modifier.size(96.dp)
                .background(
                    if (sentence != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    CircleShape,
                ),
        ) {
            Image(
                painter = painterResource(R.drawable.phonograph),
                contentDescription = "播放例句",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(52.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (sentence != null) "点击重播" else "例句准备中",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        when {
            question.sentenceFailed -> {
                Text(
                    "例句生成失败，本地模型未就绪或超时",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiquidButton(
                        onClick = onRetry,
                        backdrop = LocalAppBackdrop.current,
                        enabled = idle,
                        height = 44.dp,
                        surfaceColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    ) {
                        Text(
                            "重新生成",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    LiquidButton(
                        onClick = onSkip,
                        backdrop = LocalAppBackdrop.current,
                        enabled = idle,
                        height = 44.dp,
                        surfaceColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    ) {
                        Text(
                            "跳过本题",
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                TextButton(onClick = onFallback, enabled = idle) {
                    Text("改用听音辨意", fontWeight = FontWeight.Medium)
                }
            }
            sentence == null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "正在为这个单词准备例句…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            sentenceVisible -> Text(
                text = sentence,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Serif,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            else -> Text(
                text = "例句只朗读不显示，可在右上角开启显示",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (speechFailed && !question.sentenceFailed) {
            Spacer(Modifier.height(8.dp))
            Text(
                "例句音频加载失败，请检查网络后重试",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onReplay) {
                Text("重试播放")
            }
        }
        Spacer(Modifier.height(24.dp))
        OptionsList(
            options = question.options,
            correctAnswer = question.correctAnswer,
            answerResult = answerResult,
            onSelect = onSelect,
        )
    }
}

/** 词组英选中：英文词组题面 + 4 个中文释义选项，答后每个选项补出对应的英文词组 */
@Composable
private fun PhraseEnSelectCnContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        Text(
            "选择该词组的中文释义",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = question.promptText,
            style = MaterialTheme.typography.headlineMedium,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(32.dp))
        OptionsList(
            options = question.options,
            correctAnswer = question.correctAnswer,
            answerResult = answerResult,
            onSelect = onSelect,
            optionMeanings = question.optionMeanings,
        )
    }
}

/** 词组中选英：中文释义题面 + 4 个英文词组选项，答后每个选项补出对应的中文释义 */
@Composable
private fun PhraseCnSelectEnContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        Text(
            "选择对应的英文词组",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = question.promptText,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(32.dp))
        OptionsList(
            options = question.options,
            correctAnswer = question.correctAnswer,
            answerResult = answerResult,
            onSelect = onSelect,
            optionMeanings = question.optionMeanings,
        )
    }
}

/** 英选中：英文大标题 + 音标 + 4个中文选项 */
@Composable
private fun EnSelectCnContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        Text(
            text = question.promptText,
            style = MaterialTheme.typography.displayMedium,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (question.phonetic.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                "/${question.phonetic}/",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(32.dp))
        OptionsList(
            options = question.options,
            correctAnswer = question.correctAnswer,
            answerResult = answerResult,
            onSelect = onSelect,
        )
    }
}

/** 中选英：中文大标题 + 4个英文选项 */
@Composable
private fun CnSelectEnContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    onSelect: (String) -> Unit,
    onReplayAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        Text(
            text = question.promptText,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (question.phonetic.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "/${question.phonetic}/",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(32.dp))
        OptionsList(
            options = question.options,
            correctAnswer = question.correctAnswer,
            answerResult = answerResult,
            onSelect = onSelect,
        )
    }
}

/** 听音辨意：中央播放按钮 + 4个中文选项 */
@Composable
private fun AudioSelectContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    speechFailed: Boolean,
    onSelect: (String) -> Unit,
    onReplay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 自动播放由 QuizState 统一控制（避免与 ViewModel 的 speak() 重复触发导致 MediaPlayer 竞争）
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            "请听发音，选择正确释义",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        // 大播放按钮
        IconButton(
            onClick = onReplay,
            modifier = Modifier.size(96.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        ) {
            Image(
                painter = painterResource(R.drawable.phonograph),
                contentDescription = "播放发音",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(52.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "点击重播",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (speechFailed) {
            Spacer(Modifier.height(8.dp))
            Text(
                "发音加载失败，请检查网络后点击重播",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(24.dp))
        OptionsList(
            options = question.options,
            correctAnswer = question.correctAnswer,
            answerResult = answerResult,
            onSelect = onSelect,
        )
    }
}

/** 拼写测试：中文提示 + 输入框 + 提交按钮 */
@Composable
private fun SpellingContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    input: String,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onReplayAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val idle = answerResult is AnswerResult.Idle

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            question.promptText,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (question.phonetic.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "/${question.phonetic}/",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(onClick = { onReplayAudio() }, modifier = Modifier.size(32.dp)) {
                    Image(
                        painter = painterResource(R.drawable.phonograph),
                        contentDescription = "播放发音",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(32.dp))
        LiquidCard(
            backdrop = LocalAppBackdrop.current,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            blurRadius = 6.dp,
            lensHeight = 12.dp,
            lensAmount = 20.dp,
            surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.20f),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                placeholder = { Text("输入英文单词…") },
                // 字号放大到 headlineMedium 并拉开字距，方便逐字母核对自己输入的内容
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    letterSpacing = 2.sp,
                ),
                singleLine = true,
                enabled = idle,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (idle && input.isNotBlank()) onSubmit() }),
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                    unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "已输入 ${input.length} / 目标 ${question.correctAnswer.length} 字符",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        // 「差一点」同样要标出写错的那个字母，只有答错才标红会让最需要提示的情况缺少提示
        val diffInfo = when (answerResult) {
            is AnswerResult.Wrong -> answerResult.diffInfo
            is AnswerResult.AlmostCorrect -> answerResult.diffInfo
            else -> emptyList()
        }
        if (diffInfo.isNotEmpty()) {
            Text(
                buildDiffText(diffInfo, MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.error),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    letterSpacing = 2.sp,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "标红为错误字母",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(24.dp))
        LiquidButton(
            onClick = onSubmit,
            backdrop = LocalAppBackdrop.current,
            enabled = idle && input.isNotBlank(),
            height = 52.dp,
            surfaceColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "提交答案",
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }

    LaunchedEffect(Unit) {
        if (idle) focusRequester.requestFocus()
    }
}

/** 选项列表公共组件 */
@Composable
private fun OptionsList(
    options: List<String>,
    correctAnswer: String,
    answerResult: AnswerResult,
    onSelect: (String) -> Unit,
    /** 选项含义（词组题）：答题后在每个选项下方展示，其它题型传空 Map 不改变布局 */
    optionMeanings: Map<String, String> = emptyMap(),
) {
    val showMeanings = optionMeanings.isNotEmpty() && answerResult !is AnswerResult.Idle
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { option ->
            val state = when (answerResult) {
                is AnswerResult.Idle -> OptionState.Idle
                is AnswerResult.Correct -> {
                    if (option == correctAnswer) OptionState.Correct else OptionState.Idle
                }
                is AnswerResult.AlmostCorrect -> {
                    if (option == correctAnswer) OptionState.Correct else OptionState.Idle
                }
                is AnswerResult.Wrong -> {
                    when {
                        option == correctAnswer -> OptionState.WrongHighlight
                        option == answerResult.userAnswer -> OptionState.Wrong
                        else -> OptionState.Idle
                    }
                }
                is AnswerResult.Skipped -> {
                    // 跳过后直接标出正确答案，让这道题仍有学习价值
                    if (option == correctAnswer) OptionState.Correct else OptionState.Idle
                }
            }
            OptionButton(
                text = option,
                state = state,
                onClick = { onSelect(option) },
                meaning = if (showMeanings) optionMeanings[option].orEmpty() else "",
            )
        }
        // 大字体下最后一个选项贴底时仍能滚出一点余量，避免看起来被裁掉
        Spacer(Modifier.height(24.dp))
    }
}

/** 构建字母级差异文本：错误字母标红 */
private fun buildDiffText(
    diffInfo: List<com.ssjq.english.quiz.CharDiff>,
    correctColor: androidx.compose.ui.graphics.Color,
    errorColor: androidx.compose.ui.graphics.Color,
): AnnotatedString {
    return buildAnnotatedString {
        diffInfo.forEach { diff ->
            val style = if (diff.isCorrect) {
                SpanStyle(color = correctColor)
            } else {
                SpanStyle(color = errorColor, fontWeight = FontWeight.Bold)
            }
            pushStyle(style)
            append(diff.char)
            pop()
        }
    }
}

/** 听音拼写：播放发音 + 输入框 + 字母级错误标红 */
@Composable
private fun AudioSpellingContent(
    question: QuizQuestion,
    answerResult: AnswerResult,
    speechFailed: Boolean,
    input: String,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onReplayAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val idle = answerResult is AnswerResult.Idle

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            question.promptText,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(24.dp))
        IconButton(
            onClick = onReplayAudio,
            modifier = Modifier.size(96.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        ) {
            Image(
                painter = painterResource(R.drawable.phonograph),
                contentDescription = "播放发音",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(52.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "点击重播",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (speechFailed) {
            Spacer(Modifier.height(8.dp))
            Text(
                "发音加载失败，请检查网络后点击重播",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        if (question.phonetic.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "/${question.phonetic}/",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(32.dp))
        LiquidCard(
            backdrop = LocalAppBackdrop.current,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            blurRadius = 6.dp,
            lensHeight = 12.dp,
            lensAmount = 20.dp,
            surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.20f),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                placeholder = { Text("输入英文单词…") },
                // 字号放大到 headlineMedium 并拉开字距，方便逐字母核对自己输入的内容
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    letterSpacing = 2.sp,
                ),
                singleLine = true,
                enabled = idle,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (idle && input.isNotBlank()) onSubmit() }),
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                    unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "已输入 ${input.length} / 目标 ${question.correctAnswer.length} 字符",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        // 「差一点」同样要标出写错的那个字母，只有答错才标红会让最需要提示的情况缺少提示
        val diffInfo = when (answerResult) {
            is AnswerResult.Wrong -> answerResult.diffInfo
            is AnswerResult.AlmostCorrect -> answerResult.diffInfo
            else -> emptyList()
        }
        if (diffInfo.isNotEmpty()) {
            Text(
                buildDiffText(diffInfo, MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.error),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    letterSpacing = 2.sp,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "标红为错误字母",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(24.dp))
        LiquidButton(
            onClick = onSubmit,
            backdrop = LocalAppBackdrop.current,
            enabled = idle && input.isNotBlank(),
            height = 52.dp,
            surfaceColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "提交答案",
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }

    LaunchedEffect(Unit) {
        if (idle) focusRequester.requestFocus()
    }
}
