@file:OptIn(ExperimentalMaterial3Api::class)

package com.ssjq.english.ui.checkin

import com.ssjq.english.ui.common.glassInnerShadow
import com.ssjq.english.ui.common.glassShadow

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.ssjq.english.ui.glass.GlassShapes
import com.ssjq.english.ui.glass.LocalAppBackdrop
import com.ssjq.english.ui.glass.glassTopBar
import com.ssjq.english.ui.glass.glassTopBarColors
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.ssjq.english.R
import com.ssjq.english.data.CheckInManager
import com.ssjq.english.data.CheckInRecord
import com.ssjq.english.data.CheckInStats
import com.ssjq.english.ui.common.LiquidGlassCard
import com.ssjq.english.ui.common.LiquidGlassListItem
import androidx.compose.material3.Surface
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 每日打卡页：今日状态卡片 + 统计仪表盘 + GitHub 风格贡献热力图 + 成就徽章 + 近期记录。
 * 自动打卡 —— 用户在背诵/测验中的学习行为会自动累加到当日记录，无需手动点击。
 */
@Composable
fun CheckInScreen(onBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val scope = rememberCoroutineScope()
    // 先给默认值，避免首帧就在主线程解析 SP 里的 JSON（记录多时卡顿）
    var stats by remember { mutableStateOf(CheckInManager.EmptyStats) }
    var recent by remember { mutableStateOf<List<CheckInRecord?>>(emptyList()) }
    // 全应用共享的背景采样层
    val liquidBackdrop = LocalAppBackdrop.current

    // stats()/recentDays() 都要解析 SP 里的 JSON，统一放到 IO 线程刷新，
    // 并在从其它页面返回时（学习行为会触发自动打卡）重新拉取
    fun refresh() {
        scope.launch {
            // IO 线程只负责取值，状态回到主线程赋值
            val snapshot = withContext(Dispatchers.IO) {
                CheckInManager.stats() to CheckInManager.recentDays(84)
            }
            stats = snapshot.first
            recent = snapshot.second
        }
    }
    LaunchedEffect(Unit) { refresh() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            LargeTopAppBar(
                modifier = Modifier.glassTopBar(liquidBackdrop),
                colors = glassTopBarColors(),
                title = { Text("每日打卡", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
        ) {
            // 今日状态英雄卡片
            item(key = "hero") { TodayHeroCard(stats, liquidBackdrop) }

            // 快速统计三连卡
            item(key = "quick-stats") { QuickStatsRow(stats, liquidBackdrop) }

            // 贡献热力图
            item(key = "heatmap") { ContributionHeatmap(recent, liquidBackdrop) }

            // 成就徽章
            item(key = "achievements") { AchievementBadges(stats, liquidBackdrop) }

            // 近期记录
            item(key = "recent-header") {
                Text(
                    "近 7 天记录",
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            val last7 = recent.takeLast(7).filterNotNull()
            if (last7.isEmpty()) {
                item(key = "empty") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "还没有学习记录，去词库开始背诵吧",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(last7.reversed(), key = { it.date }) { record ->
                    RecentRecordItem(record, liquidBackdrop)
                }
            }
        }
    }
    } // end of Box (liquid glass background)
}

// ---------------- 今日状态英雄卡片 ----------------

@Composable
private fun TodayHeroCard(stats: CheckInStats, backdrop: Backdrop) {
    val today = stats.todayRecord
    val checkedIn = stats.isCheckedInToday
    LiquidGlassCard(
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = GlassShapes.Panel,
        blurRadius = 10.dp,
        lensHeight = 16.dp,
        lensAmount = 28.dp,
        surfaceColor = (if (checkedIn)
            MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant).copy(alpha = 0.55f),
        shadow = glassShadow(24.dp, 0.2f),
        highlight = Highlight.Default.copy(alpha = 0.8f),
        innerShadow = glassInnerShadow(10.dp, 0.06f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.linearGradient(
                        colors = if (checkedIn) listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        ) else listOf(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f),
                        ),
                    ),
                )
                .padding(24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 火焰图标：累计打卡时做轻微脉冲动画
                FlameIcon(
                    streak = stats.currentStreak,
                    active = checkedIn,
                    modifier = Modifier.size(72.dp),
                )
                Spacer(Modifier.width(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (checkedIn) "今天已打卡" else "今天还未打卡",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (checkedIn)
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "已累计 ${stats.currentStreak} 天 · 最长 ${stats.longestStreak} 天",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (checkedIn)
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (today != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = buildString {
                                append("今日：${today.wordsLearned} 词 · ${today.studyMinutes} 分钟")
                                if (today.quizTotal > 0) {
                                    append(" · 刷题 ${today.quizTotal} 题（答对 ${today.quizCorrect}）")
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (checkedIn)
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    } else {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "去词库背诵或测验即可自动打卡",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FlameIcon(streak: Int, active: Boolean, modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "flame")
    val scale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = if (active && streak > 0) 1.12f else 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "scale",
    )
    val tint = when {
        streak >= 30 -> Color(0xFFE65100) // 深橙
        streak >= 7 -> Color(0xFFFF6D00)  // 橙
        streak >= 3 -> Color(0xFFFFAB00)  // 琥珀
        active -> Color(0xFFFFC107)       // 黄
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.LocalFireDepartment,
                contentDescription = "累计 $streak 天",
                tint = tint,
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
            )
        }
    }
}

// ---------------- 快速统计三连卡 ----------------

@Composable
private fun QuickStatsRow(stats: CheckInStats, backdrop: Backdrop) {
    // 单词学习与刷题答题并列成两项独立指标：2x2 四卡，窄屏也不会因挤成一行而截断数值
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatMiniCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.CalendarMonth,
                value = "${stats.totalDays}",
                label = "累计天数",
                backdrop = backdrop,
            )
            StatMiniCard(
                modifier = Modifier.weight(1f),
                icon = Icons.AutoMirrored.Filled.MenuBook,
                value = "${stats.totalWordsLearned}",
                label = "学习单词",
                backdrop = backdrop,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatMiniCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Quiz,
                value = "${stats.totalQuizTotal}",
                // 主数值是答题总数，副标题补充「刷题轮数 · 答对数」，两条信息都不丢
                label = if (stats.totalQuizTotal > 0) {
                    "${stats.totalQuizSessions} 轮 · 答对 ${stats.totalQuizCorrect}"
                } else {
                    "刷题答题"
                },
                backdrop = backdrop,
            )
            StatMiniCard(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Timer,
                value = "${stats.totalMinutes}",
                label = "累计分钟",
                backdrop = backdrop,
            )
        }
    }
}

@Composable
private fun StatMiniCard(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    backdrop: Backdrop,
) {
    LiquidGlassCard(
        backdrop = backdrop,
        modifier = modifier,
        shape = GlassShapes.Card,
        blurRadius = 5.dp,
        lensHeight = 8.dp,
        lensAmount = 14.dp,
        surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
        shadow = glassShadow(10.dp, 0.12f),
        highlight = Highlight.Default.copy(alpha = 0.5f),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                icon, null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------- GitHub 风格贡献热力图 ----------------

@Composable
private fun ContributionHeatmap(records: List<CheckInRecord?>, backdrop: Backdrop) {
    // records 已按日期升序排列，长度 84（12 周）。热力图按列（周）排布，每列 7 天。
    val weeks = records.chunked(7)
    // 热力图外层同样使用液态玻璃，格子本身保持高对比底色保证可读
    LiquidGlassCard(
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = GlassShapes.Card,
        blurRadius = 6.dp,
        lensHeight = 10.dp,
        lensAmount = 18.dp,
        surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
        shadow = glassShadow(14.dp, 0.15f),
        highlight = Highlight.Default.copy(alpha = 0.6f),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.CalendarMonth, null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "近 12 周学习热力图",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(16.dp))
            // 热力图主体：横向滚动避免溢出
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                weeks.forEach { week ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        week.forEach { record ->
                            HeatmapCell(record)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // 图例
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "少",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                listOf(0, 1, 2, 3, 4).forEach { level ->
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                heatColor(
                                    level = level,
                                    primary = MaterialTheme.colorScheme.primary,
                                    emptyColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            ),
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    "多",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HeatmapCell(record: CheckInRecord?) {
    val level = heatLevel(record)
    val color = heatColor(
        level = level,
        primary = MaterialTheme.colorScheme.primary,
        emptyColor = MaterialTheme.colorScheme.surfaceVariant,
    )
    Box(
        modifier = Modifier
            .size(14.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color),
    )
}

/** 根据学习强度分级 0-4：单词 + 刷题答题数 + 时长 */
private fun heatLevel(record: CheckInRecord?): Int {
    if (record == null) return 0
    // 刷题答题数同样计入强度，避免「只刷题没翻卡」的日子在热力图上显示为空白
    val score = record.wordsLearned + record.quizTotal + record.studyMinutes / 2
    return when {
        score == 0 -> 0
        score < 10 -> 1
        score < 30 -> 2
        score < 60 -> 3
        else -> 4
    }
}

/** 热力图配色（跟随主题 primary，深浅色模式自动适配） */
private fun heatColor(level: Int, primary: Color, emptyColor: Color): Color = when (level) {
    0 -> emptyColor
    1 -> primary.copy(alpha = 0.25f)
    2 -> primary.copy(alpha = 0.5f)
    3 -> primary.copy(alpha = 0.75f)
    else -> primary
}

// ---------------- 成就徽章 ----------------

@Composable
private fun AchievementBadges(stats: CheckInStats, backdrop: Backdrop) {
    val achievements = remember(stats) { buildAchievements(stats) }
    LiquidGlassCard(
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = GlassShapes.Card,
        blurRadius = 6.dp,
        lensHeight = 10.dp,
        lensAmount = 18.dp,
        surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
        shadow = glassShadow(14.dp, 0.15f),
        highlight = Highlight.Default.copy(alpha = 0.6f),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.trophy_hi_res),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "成就徽章",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(16.dp))
            // 3 列网格
            val rows = achievements.chunked(3)
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { a ->
                        BadgeItem(
                            modifier = Modifier.weight(1f),
                            achievement = a,
                        )
                    }
                    // 补齐占位
                    repeat(3 - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

private data class Achievement(
    val iconRes: Int,
    val title: String,
    val desc: String,
    val unlocked: Boolean,
    val tint: Color,
)

private fun buildAchievements(stats: CheckInStats): List<Achievement> {
    return listOf(
        Achievement(
            R.drawable.treefood, "初心者", "首次打卡",
            stats.totalDays >= 1, Color(0xFF7CB342),
        ),
        Achievement(
            R.drawable.treefood, "三日之约", "累计打卡 3 天",
            stats.longestStreak >= 3, Color(0xFFFFAB00),
        ),
        Achievement(
            R.drawable.treefood, "一周不落", "累计打卡 7 天",
            stats.longestStreak >= 7, Color(0xFFFF6D00),
        ),
        Achievement(
            R.drawable.treefood, "半月坚持", "累计打卡 15 天",
            stats.longestStreak >= 15, Color(0xFFE65100),
        ),
        Achievement(
            R.drawable.treefood, "月度达人", "累计打卡 30 天",
            stats.longestStreak >= 30, Color(0xFFD32F2F),
        ),
        Achievement(
            R.drawable.treefood, "百日长征", "累计打卡 100 天",
            stats.longestStreak >= 100, Color(0xFF6A1B9A),
        ),
        Achievement(
            R.drawable.stinky_turn1, "百词斩", "累计学习 100 词",
            stats.totalWordsLearned >= 100, Color(0xFF1565C0),
        ),
        Achievement(
            R.drawable.zengarden_wateringcan1, "千词破", "累计学习 1000 词",
            stats.totalWordsLearned >= 1000, Color(0xFF0D47A1),
        ),
        Achievement(
            R.drawable.zengarden_wateringcan1_gold, "勤学不倦", "累计学习 500 分钟",
            stats.totalMinutes >= 500, Color(0xFF00838F),
        ),
        Achievement(
            R.drawable.stinky_turn1, "小试牛刀", "累计刷题 50 题",
            stats.totalQuizTotal >= 50, Color(0xFF6D4C41),
        ),
        Achievement(
            R.drawable.treefood, "百题斩", "累计刷题 100 题",
            stats.totalQuizTotal >= 100, Color(0xFF00897B),
        ),
        Achievement(
            R.drawable.zengarden_wateringcan1_gold, "千题之王", "累计刷题 1000 题",
            stats.totalQuizTotal >= 1000, Color(0xFF4527A0),
        ),
    )
}

@Composable
private fun BadgeItem(modifier: Modifier = Modifier, achievement: Achievement) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(
                    if (achievement.unlocked) achievement.tint.copy(alpha = 0.15f)
                    else MaterialTheme.colorScheme.surfaceVariant,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(achievement.iconRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alpha = if (achievement.unlocked) 1f else 0.35f,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            achievement.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (achievement.unlocked) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        Text(
            achievement.desc,
            style = MaterialTheme.typography.labelSmall,
            color = if (achievement.unlocked) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
    }
}

// ---------------- 近期记录项 ----------------

@Composable
private fun RecentRecordItem(record: CheckInRecord, backdrop: Backdrop) {
    val dateFmt = remember { SimpleDateFormat("MM-dd EEE", Locale.getDefault()) }
    val date = remember(record.date) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val parsed = checkNotNull(sdf.parse(record.date)) { "打卡日期格式错误: ${record.date}" }
        dateFmt.format(parsed)
    }
    LiquidGlassListItem(
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.MenuBook, null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    date,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        append("${record.wordsLearned} 词")
                        if (record.wordsMastered > 0) append(" · 认识 ${record.wordsMastered}")
                        if (record.studyMinutes > 0) append(" · ${record.studyMinutes} 分钟")
                        if (record.quizTotal > 0) {
                            append(" · 刷题 ${record.quizTotal} 题 · 答对 ${record.quizCorrect}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
