@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.ssjq.english.ui.wordlist

import com.ssjq.english.ui.common.glassInnerShadow
import com.ssjq.english.ui.common.glassShadow

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ToggleOff
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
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
import com.ssjq.english.data.DatabaseManager
import com.ssjq.english.data.LibraryCatalog
import com.ssjq.english.data.WordListItem
import com.ssjq.english.ui.common.FancyToast
import com.ssjq.english.ui.common.ImportExportDialog
import com.ssjq.english.ui.common.LiquidGlassCard
import com.ssjq.english.ui.common.LiquidGlassDialog
import com.ssjq.english.ui.common.LiquidGlassListItem
import com.ssjq.english.ui.common.ShimmerBox
import com.ssjq.english.ui.common.performExport
import com.ssjq.english.ui.common.performImport
import com.ssjq.english.ui.common.rememberShimmerAlpha
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val GROUP_SIZE = 30

@Composable
fun WordListScreen(
    dbName: String,
    onBack: () -> Unit,
    onWordClick: (String) -> Unit,
    onStartStudy: () -> Unit,
    onSearch: () -> Unit,
    onOpenLibrary: (com.ssjq.english.ui.nav.LibraryType) -> Unit,
    onStartQuiz: (mode: String?) -> Unit,
) {
    val context = LocalContext.current
    var words by remember { mutableStateOf<List<WordListItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    // 错题/收藏数量 + 背诵进度 + 自动收藏开关：进入页面与从子页返回时刷新
    var wrongCount by remember { mutableStateOf(0) }
    var favoriteCount by remember { mutableStateOf(0) }
    var studyIndex by remember { mutableStateOf(0) }
    var studyTotal by remember { mutableStateOf(0) }
    var autoFav by remember { mutableStateOf(false) }
    // 词级状态集合（一次性加载，避免列表项逐个查询）
    var wrongIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var favoriteIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val snackbarHost = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showQuizDialog by remember { mutableStateOf(false) }
    var showImportExportDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    /**
     * 刷新各计数。会读取四次 SP 里的 JSON，必须放到 IO 线程，
     * 否则在返回本页面（ON_RESUME）或切词库时阻塞主线程。
     */
    suspend fun refreshCounts() {
        data class Counts(
            val wrongCount: Int,
            val favoriteCount: Int,
            val studyIndex: Int,
            val studyTotal: Int,
            val autoFav: Boolean,
            val wrongIds: Set<String>,
            val favoriteIds: Set<String>,
        )
        // IO 线程只负责取值，状态回到主线程赋值
        val counts = withContext(Dispatchers.IO) {
            Counts(
                wrongCount = com.ssjq.english.data.UserLibrary.wrongCount(dbName),
                favoriteCount = com.ssjq.english.data.UserLibrary.favoriteCount(dbName),
                studyIndex = com.ssjq.english.data.UserLibrary.studyIndex(dbName),
                studyTotal = words.size,
                autoFav = com.ssjq.english.data.UserLibrary.autoFavoriteEnabled(dbName),
                wrongIds = com.ssjq.english.data.UserLibrary.wrongWords(dbName).map { it.wordId }.toSet(),
                favoriteIds = com.ssjq.english.data.UserLibrary.favorites(dbName).map { it.wordId }.toSet(),
            )
        }
        wrongCount = counts.wrongCount
        favoriteCount = counts.favoriteCount
        studyIndex = counts.studyIndex
        studyTotal = counts.studyTotal
        autoFav = counts.autoFav
        wrongIds = counts.wrongIds
        favoriteIds = counts.favoriteIds
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) scope.launch { refreshCounts() }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(dbName) {
        loading = true
        words = withContext(Dispatchers.IO) {
            val db = DatabaseManager.openDatabase(context, dbName)
            try {
                DatabaseManager.getWordList(db)
            } finally {
                DatabaseManager.release(db)
            }
        }
        loading = false
        refreshCounts()
    }

    val groups = remember(words) {
        words.groupBy { (it.wordRank - 1) / GROUP_SIZE }
            .toSortedMap()
            .map { (idx, list) -> "List ${idx + 1}" to list }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // 全应用共享的背景采样层
    val liquidBackdrop = LocalAppBackdrop.current

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = Color.Transparent,
        snackbarHost = {
            SnackbarHost(snackbarHost) { data ->
                LiquidGlassCard(
                    backdrop = liquidBackdrop,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = GlassShapes.Card,
                    blurRadius = 6.dp,
                    lensHeight = 10.dp,
                    lensAmount = 16.dp,
                    surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    shadow = glassShadow(12.dp, 0.2f),
                    highlight = Highlight.Default.copy(alpha = 0.6f),
                ) {
                    Text(
                        text = data.visuals.message,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        topBar = {
            LargeTopAppBar(
                modifier = Modifier.glassTopBar(liquidBackdrop),
                colors = glassTopBarColors(),
                title = { Text(LibraryCatalog.displayName(dbName), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Filled.Search, "搜索")
                    }
                    IconButton(onClick = { onOpenLibrary(com.ssjq.english.ui.nav.LibraryType.WRONG) }) {
                        BadgedIconBox(
                            count = wrongCount,
                            icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, "错题本") },
                        )
                    }
                    IconButton(onClick = { onOpenLibrary(com.ssjq.english.ui.nav.LibraryType.FAVORITE) }) {
                        BadgedIconBox(
                            count = favoriteCount,
                            icon = {
                                Image(
                                    painter = painterResource(R.drawable.diamond),
                                    contentDescription = "收藏夹",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                        )
                    }
                    // 溢出菜单：自动收藏开关 + 清空进度（带文字说明）
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, "更多")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (autoFav) "自动收藏：开启中" else "自动收藏：已关闭") },
                            onClick = {
                                val next = !autoFav
                                autoFav = next
                                scope.launch(Dispatchers.IO) {
                                    com.ssjq.english.data.UserLibrary.setAutoFavorite(dbName, next)
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    if (autoFav) Icons.Filled.ToggleOn else Icons.Filled.ToggleOff,
                                    contentDescription = null,
                                    tint = if (autoFav) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            trailingIcon = {
                                Text(
                                    "不认识→错题本+收藏夹",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("清空背诵进度") },
                            onClick = {
                                menuExpanded = false
                                showResetDialog = true
                            },
                            leadingIcon = { Icon(Icons.Filled.DeleteSweep, null) },
                            trailingIcon = {
                                Text(
                                    "$studyIndex/$studyTotal",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("数据管理") },
                            onClick = {
                                menuExpanded = false
                                showImportExportDialog = true
                            },
                            leadingIcon = { Icon(Icons.Filled.Shuffle, null) },
                            trailingIcon = {
                                Text(
                                    "导入/导出",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            Row(verticalAlignment = Alignment.Bottom) {
                // 开始背诵按钮（液态玻璃 FAB）
                LiquidGlassCard(
                    backdrop = liquidBackdrop,
                    onClick = { onStartStudy() },
                    shape = GlassShapes.Panel,
                    blurRadius = 8.dp,
                    lensHeight = 12.dp,
                    lensAmount = 20.dp,
                    surfaceColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shadow = glassShadow(16.dp, 0.25f),
                    highlight = Highlight.Default.copy(alpha = 0.8f),
                    innerShadow = glassInnerShadow(6.dp, 0.08f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow, null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        // 与恢复规则保持一致：背到最后一词时详情页会从头开始，
                        // 这里也显示「开始背诵」，避免出现「继续背诵 99/100」却从第 1 个起
                        val canContinue = studyTotal > 1 && studyIndex in 1 until (studyTotal - 1)
                        Text(
                            if (canContinue) "继续背诵 ($studyIndex/$studyTotal)" else "开始背诵",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (loading) {
            // 骨架屏占位：所有占位块共享一个呼吸动画
            val shimmerAlpha = rememberShimmerAlpha()
            LazyVerticalGrid(
                columns = GridCells.Adaptive(320.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(8) { SkeletonRow(shimmerAlpha) }
            }
        } else {
            // 自适应栅格：手机单列，平板/折叠屏自动多列
            LazyVerticalGrid(
                columns = GridCells.Adaptive(320.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // 显眼的快速测验入口卡片（全宽）
                item(key = "quiz-entry", span = { GridItemSpan(maxLineSpan) }) {
                    QuizEntryCard(
                        onClick = { showQuizDialog = true },
                        backdrop = liquidBackdrop,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (groups.isEmpty()) {
                    item(key = "empty-words", span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "这个词库还没有可学习的单词",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "换一本词库，或重新导入词库文件后再试",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
                groups.forEach { (title, list) ->
                    item(key = "h-$title", span = { GridItemSpan(maxLineSpan) }) {
                        GroupHeader(
                            title = title,
                            total = list.size,
                            studied = list.count { it.wordId in wrongIds || it.wordId in favoriteIds },
                        )
                    }
                    // key 带分组标题：同一 word_id 可能出现在不同分组或第三方词库中
                    items(list, key = { "${title}-${it.wordId}" }) { word ->
                        WordRow(
                            word = word,
                            isWrong = word.wordId in wrongIds,
                            isFavorite = word.wordId in favoriteIds,
                            onClick = { onWordClick(word.wordId) },
                            backdrop = liquidBackdrop,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
    } // end of Box (liquid glass background)

    // 清空进度确认对话框（Scaffold 之外，避免 padding 干扰）
    if (showResetDialog) {
        LiquidGlassDialog(
            backdrop = liquidBackdrop,
            onDismissRequest = { showResetDialog = false },
        ) {
            Text(
                "清空背诵进度",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "下次开始背诵将从头开始。错题本与收藏夹不会被清空。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { showResetDialog = false }) { Text("取消") }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    com.ssjq.english.data.UserLibrary.resetStudyIndex(dbName)
                    studyIndex = 0
                    showResetDialog = false
                }) { Text("清空") }
            }
        }
    }

    // 快速测验模式选择对话框
    if (showQuizDialog) {
        QuizModeDialog(
            backdrop = liquidBackdrop,
            onDismiss = { showQuizDialog = false },
            onSelect = { mode -> onStartQuiz(mode) },
        )
    }

    ImportExportDialog(
        backdrop = liquidBackdrop,
        visible = showImportExportDialog,
        onDismiss = { showImportExportDialog = false },
        onExportRequested = { uri, exportScope, groupName, dbName, contentType ->
            scope.launch {
                val message = withContext(Dispatchers.IO) {
                    performExport(context, uri, exportScope, groupName, dbName, contentType)
                }
                snackbarHost.showSnackbar(message)
            }
        },
        onImportConfirmed = { uri, strategy ->
            scope.launch {
                val message = withContext(Dispatchers.IO) {
                    performImport(context, uri, strategy)
                }
                snackbarHost.showSnackbar(message)
            }
        },
    )
}

/** 骨架屏行：模拟列表项布局 */
@Composable
private fun SkeletonRow(shimmerAlpha: Float) {
    OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = GlassShapes.Item) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ShimmerBox(Modifier.size(28.dp).clip(CircleShape), shimmerAlpha)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                ShimmerBox(Modifier.fillMaxWidth(0.5f).height(18.dp), shimmerAlpha)
                Spacer(Modifier.height(6.dp))
                ShimmerBox(Modifier.fillMaxWidth(0.3f).height(12.dp), shimmerAlpha)
            }
        }
    }
}

@Composable
private fun WordRow(
    word: WordListItem,
    isWrong: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    LiquidGlassListItem(
        backdrop = backdrop,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusIndicator(isWrong = isWrong, isFavorite = isFavorite)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        word.headWord,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (isFavorite) {
                        Spacer(Modifier.width(6.dp))
                        Image(
                            painter = painterResource(R.drawable.diamond),
                            contentDescription = "已收藏",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Text(
                    word.tranCn ?: "No.${word.wordRank}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (word.star > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Star, null, tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp))
                    Text(" ${word.star}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/**
 * 学习状态指示器（左侧圆形）：
 * - 错题：红色实心
 * - 已收藏(非错题)：暖黄实心
 * - 未学：浅灰描边
 */
@Composable
private fun StatusIndicator(isWrong: Boolean, isFavorite: Boolean) {
    val color = when {
        isWrong -> MaterialTheme.colorScheme.error
        isFavorite -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Box(
        modifier = Modifier.size(12.dp).clip(CircleShape).background(color)
    )
}

/** 分组头：标题 + 词数 + 进度条 */
@Composable
private fun GroupHeader(title: String, total: Int, studied: Int) {
    val progress = if (total > 0) studied.toFloat() / total else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(600),
        label = "grpProgress",
    )
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "$studied / $total",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        )
    }
}

/** 带数量徽标的图标按钮内容（顶栏用） */
@Composable
private fun BadgedIconBox(count: Int, icon: @Composable () -> Unit) {
    if (count > 0) {
        BadgedBox(badge = { Badge { Text("$count") } }) { icon() }
    } else {
        icon()
    }
}

/**
 * 快速测验入口大卡片：列表顶部显眼位置，带渐变图标和副标题。
 * 点击后弹出模式选择对话框，选一个模式开始测验。
 */
@Composable
private fun QuizEntryCard(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    LiquidGlassCard(
        backdrop = backdrop,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = GlassShapes.Card,
        blurRadius = 8.dp,
        lensHeight = 14.dp,
        lensAmount = 24.dp,
        surfaceColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
        shadow = glassShadow(18.dp, 0.18f),
        highlight = Highlight.Default.copy(alpha = 0.7f),
        innerShadow = glassInnerShadow(8.dp, 0.06f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 大图标
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(
                        MaterialTheme.colorScheme.primary,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Quiz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "快速测验",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "7 种考察模式，检验真实掌握程度",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "开始",
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/**
 * 快速测验模式选择对话框：选一个模式立即开始。
 * mode 参数：null=随机，"EnSelectCn"/"CnSelectEn"/"AudioSelect"/"Spelling"=固定模式
 */
@Composable
fun QuizModeDialog(
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    onSelect: (mode: String?) -> Unit,
) {
    val options = listOf(
        Triple("随机模式", "7 种模式加权随机切换", null),
        Triple("英选中", "看英文选中文释义", "EnSelectCn"),
        Triple("中选英", "看中文选英文单词", "CnSelectEn"),
        Triple("听音辨意", "听发音选正确释义", "AudioSelect"),
        Triple("拼写测试", "看中文拼写英文单词", "Spelling"),
        // 词组题取自词库 phrases 表，没有词组的词条不会出现在词组测验里
        Triple("词组英选中", "看英文词组选中文释义", "PhraseEnSelectCn"),
        Triple("词组中选英", "看中文释义选英文词组", "PhraseCnSelectEn"),
    )
    LiquidGlassDialog(backdrop = backdrop, onDismissRequest = onDismiss) {
        Text(
            "选择测验模式",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (label, desc, mode) ->
                androidx.compose.material3.ListItem(
                    headlineContent = { Text(label, fontWeight = FontWeight.SemiBold) },
                    supportingContent = { Text(desc) },
                    leadingContent = {
                        androidx.compose.material3.Icon(
                            if (mode == null) Icons.Filled.Shuffle else Icons.Filled.PlayArrow,
                            null,
                            tint = if (mode == null) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSelect(mode)
                            onDismiss()
                        },
                    colors = androidx.compose.material3.ListItemDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    ),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    }
}
