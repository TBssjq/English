package com.ssjq.english.quiz

import com.ssjq.english.ui.common.glassInnerShadow
import com.ssjq.english.ui.common.glassShadow

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.ssjq.english.ui.glass.LocalAppBackdrop
import com.ssjq.english.ui.glass.LocalGlassPalette
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.ssjq.english.data.QuizRecordSummary
import com.ssjq.english.data.WordDetail
import com.ssjq.english.ui.common.LiquidGlassCard
import com.ssjq.english.ui.glass.GlassQuality
import com.ssjq.english.ui.glass.GlassShapes
import com.ssjq.english.ui.glass.LiquidButton
import com.ssjq.english.ui.common.LiquidGlassListItem
import com.ssjq.english.ui.embed.EmbeddedSessionSummaryTip
import kotlin.math.roundToInt

/**
 * 结果统计页：环形进度 + 正确率 + 各模式分布 + 错题回顾/再来一轮按钮
 */
@Composable
fun ResultScreen(
    correctCount: Int,
    totalCount: Int,
    wrongWords: Int,
    wrongWordList: List<WordDetail>,
    onOpenWord: (WordDetail) -> Unit,
    modeStats: Map<QuizMode, Pair<Int, Int>>,
    onRestart: () -> Unit,
    onReviewWrong: () -> Unit,
    modifier: Modifier = Modifier,
    /** 本次开始前的最近一次测验记录，用于回顾与对比 */
    previousRecord: QuizRecordSummary? = null,
    /** 当前词库标识，仅用于嵌入式 AI 复盘的缓存键，缺失时退化为全局键 */
    dbName: String = "",
    /**
     * 空题原因：词组模式在词库里一个可用词组都没有时由 [QuizState.emptyReason] 给出。
     * 空结果页靠它说明「为什么没题、该换什么模式」，只说「没有题目」等于让用户自己猜。
     */
    emptyHint: String? = null,
) {
    val accuracy = if (totalCount > 0) correctCount.toFloat() / totalCount else 0f
    val accuracyPercent = (accuracy * 100).roundToInt()
    // 圆环从 0 扫到最终值，百分比同步递增，让结果页有「水波填满」的节奏
    val animatedAccuracy by animateFloatAsState(
        targetValue = accuracy,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "accuracyArc",
    )
    val animatedPercent by animateIntAsState(
        targetValue = accuracyPercent,
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "accuracyText",
    )
    val grade = getGrade(accuracy)
    val isDark = LocalGlassPalette.current.isDark
    val gradeColor = getGradeColor(grade, isDark)
    // 用具体数字和可执行的下一步替代空泛赞美：
    // 结果页是一轮体验的「峰终」，用户记住的是这里给出的确定感
    val encouragement = when {
        totalCount == 0 -> emptyHint?.let { "$it，换个模式再试试" } ?: "这一轮没有题目，换个模式再试试"
        accuracy >= 0.9 -> "答对 $correctCount / $totalCount，状态很稳！"
        accuracy >= 0.7 -> "答对 $correctCount / $totalCount，保持这个节奏"
        accuracy >= 0.5 -> "答对 $correctCount / $totalCount，错题已收进错题本"
        else -> "答对 $correctCount / $totalCount，再练一轮就熟了"
    }

    // 全应用共享的背景采样层
    val liquidBackdrop = LocalAppBackdrop.current

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Icon(
            Icons.Outlined.EmojiEvents, "成绩",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (totalCount > 0 && accuracy >= 0.9) "这一轮很稳！" else "测验完成！",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            encouragement,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // AI 复盘：只给一个下一步动作，不重复上面的正确率数字；
        // 关闭提示或模型未就绪时按组件自身规则降级，不影响成绩展示
        if (totalCount > 0) {
            Spacer(Modifier.height(14.dp))
            EmbeddedSessionSummaryTip(
                dbName = dbName,
                correctCount = correctCount,
                totalCount = totalCount,
                wrongWords = wrongWords,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (previousRecord != null) {
            Spacer(Modifier.height(16.dp))
            LiquidGlassCard(
                backdrop = liquidBackdrop,
                modifier = Modifier.fillMaxWidth(),
                shape = GlassShapes.Item,
                blurRadius = GlassQuality.adaptiveBlur(6.dp, 0.85f),
                surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        "上次测验",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${previousRecord.correct} / ${previousRecord.total} 题 · 正确率 ${previousRecord.accuracy}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    val diff = accuracyPercent - previousRecord.accuracy
                    Text(
                        // 退步时给可执行的下一步，避免用「下降」做终结性评价
                        if (diff >= 0) "本次提升 $diff%" else "比上次少 ${-diff}%，再来一轮就追上了",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (diff >= 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(32.dp))

        // 正确率圆环：底环、渐变进度弧与内侧玻璃圆盘三层叠出厚度，
        // 替代两个实心圆，圆环之外可以透出全局晶体背景
        Box(
            modifier = Modifier.size(180.dp),
            contentAlignment = Alignment.Center,
        ) {
            val ringTrack = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
            val ringStart = MaterialTheme.colorScheme.primary
            val ringEnd = MaterialTheme.colorScheme.tertiary
            val discColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.62f)
            val discBorder = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 13.dp.toPx()
                drawCircle(color = ringTrack, style = Stroke(width = strokeWidth))
                val innerRadius = (size.minDimension - strokeWidth * 3f) / 2f
                drawCircle(color = discColor, radius = innerRadius)
                drawCircle(
                    color = discBorder,
                    radius = innerRadius,
                    style = Stroke(width = 1.dp.toPx()),
                )
                if (animatedAccuracy > 0f) {
                    drawArc(
                        brush = Brush.sweepGradient(listOf(ringStart, ringEnd, ringStart)),
                        startAngle = -90f,
                        sweepAngle = 360f * animatedAccuracy.coerceIn(0f, 1f),
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    grade,
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold,
                    color = gradeColor,
                    fontFamily = FontFamily.Serif,
                    fontSize = 64.sp,
                )
                Text(
                    "等级",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "$animatedPercent% 正确率 · 答对 $correctCount / $totalCount 题",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(32.dp))

        // 各模式统计（液态玻璃）
        LiquidGlassCard(
            backdrop = liquidBackdrop,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            blurRadius = 6.dp,
            lensHeight = 10.dp,
            lensAmount = 18.dp,
            surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            shadow = glassShadow(14.dp, 0.15f),
            highlight = Highlight.Default.copy(alpha = 0.6f),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "各模式表现",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                QuizMode.all.forEach { mode ->
                    val (correct, total) = modeStats[mode] ?: (0 to 0)
                    if (total > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                mode.label,
                                modifier = Modifier.width(80.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // 进度条背景
                            Box(
                                modifier = Modifier.weight(1f).height(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                val pct = if (total > 0) correct.toFloat() / total else 0f
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(pct)
                                        .height(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "$correct/$total",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(48.dp),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // 答错的单词：每个条目都可进入对应单词卡片
        if (wrongWordList.isNotEmpty()) {
            Text(
                "答错的单词 · 点击查看详情",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                wrongWordList.forEach { word ->
                    LiquidGlassListItem(
                        backdrop = liquidBackdrop,
                        onClick = { onOpenWord(word) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    word.headWord,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                word.trans.firstOrNull()?.tranCn?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // 操作按钮
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LiquidButton(
                onClick = onRestart,
                backdrop = liquidBackdrop,
                height = 52.dp,
                surfaceColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    Icons.Filled.Refresh,
                    null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "再来一轮",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            LiquidButton(
                onClick = onReviewWrong,
                backdrop = liquidBackdrop,
                enabled = wrongWords > 0,
                height = 52.dp,
                surfaceColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    Icons.Filled.School,
                    null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "错题回顾 ($wrongWords)",
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
    } // end of Box (liquid glass background)
}

private fun getGrade(accuracy: Float): String {
    return when {
        accuracy >= 0.95 -> "S"
        accuracy >= 0.90 -> "A"
        accuracy >= 0.80 -> "B"
        accuracy >= 0.70 -> "C"
        accuracy >= 0.60 -> "D"
        else -> "F"
    }
}

private fun getGradeColor(grade: String, isDark: Boolean): Color {
    return if (isDark) {
        when (grade) {
            "S" -> Color(0xFFFFD54F)
            "A" -> Color(0xFF81C784)
            "B" -> Color(0xFF64B5F6)
            "C" -> Color(0xFFFFB74D)
            "D" -> Color(0xFFEF9A9A)
            else -> Color(0xFFB0BEC5)
        }
    } else {
        when (grade) {
            "S" -> Color(0xFF9A7B1C)
            "A" -> Color(0xFF2E7D32)
            "B" -> Color(0xFF1565C0)
            "C" -> Color(0xFFB45309)
            "D" -> Color(0xFFC62828)
            else -> Color(0xFF546E7A)
        }
    }
}
