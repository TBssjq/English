package com.ssjq.english.ui.localai

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ssjq.english.ai.ChatHistory
import com.ssjq.english.ai.ChatMessage
import com.ssjq.english.ai.ChatRole
import com.ssjq.english.ai.DownloadProgress
import com.ssjq.english.ai.LocalAiConversationPolicy
import com.ssjq.english.ai.LocalAiConversationStore
import com.ssjq.english.ai.LocalAiEngineRegistry
import com.ssjq.english.ai.LocalAiPreferences
import com.ssjq.english.ai.LocalAiSettings
import com.ssjq.english.ai.LocalModelSpec
import com.ssjq.english.ai.LocalModelStore
import com.ssjq.english.ai.MessageParts
import com.ssjq.english.ai.ModelDownloadManager
import com.ssjq.english.ai.ModelSource
import com.ssjq.english.ai.ModelState
import com.ssjq.english.ai.ModelStatus
import com.ssjq.english.ai.ModelTransfer
import com.ssjq.english.ai.NativeSamplingConfig
import com.ssjq.english.ai.ThinkBlockParser
import com.ssjq.english.ai.TokenEstimator
import com.ssjq.english.ai.formatBytes
import com.ssjq.english.ai.formatSpeed
import com.ssjq.english.ui.common.LiquidGlassDialog
import com.ssjq.english.ui.common.LiquidGlassCard
import com.ssjq.english.ui.common.glassShadow
import com.kyant.backdrop.highlight.Highlight
import com.ssjq.english.ui.glass.GlassQuality
import com.ssjq.english.ui.glass.GlassShapes
import com.ssjq.english.ui.glass.LiquidButton
import com.ssjq.english.ui.glass.LocalAppBackdrop
import com.ssjq.english.ui.glass.glassTopBar
import com.ssjq.english.ui.glass.glassTopBarColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 本地 AI 助手页。
 *
 * 模型未就绪时展示下载与状态管理，就绪后展示离线对话界面。
 * 对话生成通过 [com.ssjq.english.ai.LocalAiEngine] 接口完成，native 推理层接入后自动接管。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalAiScreen(
    onBack: () -> Unit,
    initialPrompt: String = "",
    startupToken: Long = 0L,
) {
    val context = LocalContext.current
    val backdrop = LocalAppBackdrop.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var status by remember { mutableStateOf(ModelStatus(ModelState.MISSING)) }
    var statusLoaded by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }

    // 下载挂在应用作用域上，离开本页不会中断，这里只观察它的状态
    val transfer by ModelDownloadManager.state.collectAsState()
    val progress = (transfer as? ModelTransfer.Running)?.progress
    val downloading = transfer is ModelTransfer.Running

    // 对话从磁盘恢复：返回首页、旋转屏幕、进程被回收后回到本页都能看到上一轮内容
    val stored = remember { LocalAiConversationStore.load(context) }
    var messages by remember { mutableStateOf(stored.messages) }
    var consumedStartupToken by remember { mutableLongStateOf(stored.consumedStartupToken) }
    var input by remember { mutableStateOf("") }
    var generating by remember { mutableStateOf(false) }
    var generateJob by remember { mutableStateOf<Job?>(null) }

    // 本轮生成的运行指标（估算 token、耗时、上下文占用），供顶部指标条展示
    var stats by remember { mutableStateOf(ChatRunStats()) }

    var settings by remember { mutableStateOf(LocalAiPreferences.load()) }
    var sourceUrl by remember { mutableStateOf(LocalAiPreferences.loadModelSource()) }
    var showSettings by remember { mutableStateOf(false) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var reloadToken by remember { mutableIntStateOf(0) }

    val engine = remember(context) { LocalAiEngineRegistry.create(context) }
    var engineLoaded by remember { mutableStateOf(false) }
    val transferFailure = (transfer as? ModelTransfer.Failed)?.message

    // 首次进入查询磁盘状态
    LaunchedEffect(Unit) {
        status = withContext(Dispatchers.IO) { LocalModelStore.status(context) }
        statusLoaded = true
    }

    // 权重就绪后加载；重试按钮通过递增 reloadToken 再次触发
    LaunchedEffect(reloadToken, engine, status.state) {
        val current = engine ?: return@LaunchedEffect
        if (status.state != ModelState.READY) return@LaunchedEffect
        engineLoaded = false
        try {
            current.load(LocalModelStore.modelFile(context).absolutePath)
            engineLoaded = true
            failure = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e.message ?: "模型加载失败"
        }
    }

    // 后台下载结束时刷新磁盘状态，权重就绪会自动触发上面的加载
    LaunchedEffect(transfer) {
        when (val current = transfer) {
            is ModelTransfer.Completed -> {
                status = withContext(Dispatchers.IO) { LocalModelStore.status(context) }
                Toast.makeText(
                    context,
                    "模型已就绪，共 ${formatBytes(current.bytes)}",
                    Toast.LENGTH_SHORT,
                ).show()
            }

            is ModelTransfer.Failed -> {
                status = withContext(Dispatchers.IO) { LocalModelStore.status(context) }
            }

            else -> Unit
        }
    }

    // 离开页面立即释放权重占用的内存，下载由应用级管理器继续
    DisposableEffect(engine) {
        onDispose {
            generateJob?.cancel()
            engine?.close()
        }
    }

    fun refreshStatus() {
        scope.launch {
            status = withContext(Dispatchers.IO) { LocalModelStore.status(context) }
            statusLoaded = true
        }
    }

    fun startDownload() {
        failure = null
        ModelDownloadManager.start()
    }

    fun stopDownload() {
        ModelDownloadManager.cancel()
        refreshStatus()
    }

    fun deleteModel() {
        generateJob?.cancel()
        generateJob = null
        generating = false
        // 删掉权重只清推理状态，对话记录留在磁盘：重新下载后还能接着看上一轮内容
        engineLoaded = false
        engine?.close()
        failure = null
        scope.launch {
            val deleted = withContext(Dispatchers.IO) { LocalModelStore.delete(context) }
            if (!deleted) failure = "模型文件删除失败，请检查目录权限"
            status = withContext(Dispatchers.IO) { LocalModelStore.status(context) }
        }
    }

    fun send(text: String = input) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || generating) return
        val currentEngine = engine
        if (currentEngine == null) {
            failure = "本地推理层尚未接入，模型下载与状态管理可以正常使用"
            return
        }
        if (!engineLoaded) {
            failure = "模型正在加载，请稍候"
            return
        }
        input = ""
        failure = null
        messages = ChatHistory.add(messages, ChatRole.USER, trimmed)
        val payload = ChatHistory.contextFor(
            messages = messages,
            systemPrompt = settings.systemPrompt,
            limit = settings.contextMessageLimit,
        )
        messages = ChatHistory.startAssistant(messages)
        generating = true

        // 提示词、已生成内容与耗时都基于本轮真实数据统计，界面据此显示速度与上下文占用
        val promptTokens = payload.sumOf { TokenEstimator.estimate(it.text) }
        val startedAt = System.currentTimeMillis()
        val answer = StringBuilder()
        // 首字时刻用于把 prefill（读提示词）与 decode（逐字生成）分开，速度只算 decode
        var firstTokenMs = 0L
        stats = ChatRunStats(promptTokens = promptTokens, running = true)

        generateJob = scope.launch {
            try {
                currentEngine.generate(payload).collect { chunk ->
                    messages = ChatHistory.appendToLast(messages, chunk)
                    answer.append(chunk)
                    val now = System.currentTimeMillis()
                    if (firstTokenMs == 0L) firstTokenMs = now - startedAt
                    stats = stats.copy(
                        completionTokens = TokenEstimator.estimate(answer.toString()),
                        elapsedMs = now - startedAt,
                        firstTokenMs = firstTokenMs,
                        running = true,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e.message ?: "生成失败"
                if (messages.lastOrNull()?.text.isNullOrBlank()) {
                    messages = ChatHistory.dropLast(messages)
                }
            } finally {
                generating = false
                generateJob = null
                stats = stats.copy(
                    elapsedMs = System.currentTimeMillis() - startedAt,
                    running = false,
                )
            }
        }
    }

    // 从首页小提示进入时，模型就绪后自动开始一轮对话。
    // 是否已经发送过以磁盘上的标识为准：页面重建、旋转屏幕都不会重复发送同一句启动问题
    LaunchedEffect(engineLoaded, initialPrompt, startupToken) {
        if (!engineLoaded) return@LaunchedEffect
        if (!LocalAiConversationPolicy.shouldAutoSend(initialPrompt, startupToken, consumedStartupToken)) {
            return@LaunchedEffect
        }
        // 先落盘消费记录再发内容，避免生成过程中离开页面后再次进来又发一遍
        consumedStartupToken = startupToken
        LocalAiConversationStore.markStartupConsumed(context, startupToken)
        val extra = settings.startupPrompt
            .takeIf { it.isNotBlank() && it != LocalAiSettings.DEFAULT_STARTUP_PROMPT }
        val prompt = if (extra == null) initialPrompt else "$initialPrompt\n$extra"
        send(prompt)
    }

    // 消息条数变化或一轮生成结束时写盘；生成过程中逐字增加不写盘，避免每个字都同步写一次文件
    LaunchedEffect(messages.size, generating) {
        LocalAiConversationStore.saveMessages(context, messages)
    }

    fun stopGenerating() {
        generateJob?.cancel()
        generateJob = null
        generating = false
        stats = stats.copy(running = false, stopped = true)
        val last = messages.lastOrNull()
        if (last != null && last.role == ChatRole.ASSISTANT && last.text.isBlank()) {
            messages = ChatHistory.dropLast(messages)
        }
    }

    // 清空对话：删掉已经显示的内容，会话标识保留，同一轮里不再重复发送启动问题
    fun clearConversation() {
        generateJob?.cancel()
        generateJob = null
        generating = false
        messages = emptyList()
        failure = null
        stats = ChatRunStats()
        LocalAiConversationStore.saveMessages(context, emptyList())
    }

    // 新对话：换一个会话标识重置消费记录，界面回到空白输入状态
    fun startNewConversation() {
        generateJob?.cancel()
        generateJob = null
        generating = false
        messages = emptyList()
        failure = null
        stats = ChatRunStats()
        LocalAiConversationStore.startNewSession(context)
        consumedStartupToken = 0L
    }

    // 新消息出现时直接滚到底部；生成过程中只有在用户仍停在底部附近时才跟随，
    // 这样上翻回看历史不会被新内容反复拽回末尾
    val lastTextLength = messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex)
    }
    LaunchedEffect(lastTextLength) {
        if (messages.isEmpty()) return@LaunchedEffect
        val lastIndex = messages.lastIndex
        val visibleLast = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            ?: return@LaunchedEffect
        if (visibleLast >= lastIndex - 1) listState.scrollToItem(lastIndex)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    modifier = Modifier.glassTopBar(backdrop),
                    colors = glassTopBarColors(),
                    title = { Text("本地 AI 助手") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        if (messages.isNotEmpty()) {
                            IconButton(onClick = { startNewConversation() }) {
                                Icon(Icons.Filled.Add, "新对话")
                            }
                            IconButton(onClick = { clearConversation() }) {
                                Icon(Icons.Filled.Delete, "清空对话")
                            }
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Filled.Settings, "对话设置")
                        }
                    },
                )
            },
        ) { padding ->
            Column(modifier = Modifier.padding(padding).fillMaxSize()) {
                when {
                    !statusLoaded -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }

                    status.state == ModelState.READY -> ChatPanel(
                        messages = messages,
                        input = input,
                        generating = generating,
                        engineReady = engineLoaded,
                        engineInstalled = engine != null,
                        failure = failure,
                        stats = stats,
                        contextLimit = NativeSamplingConfig.DEFAULT_CONTEXT_SIZE,
                        listState = listState,
                        onInputChange = { input = it },
                        onSend = { send() },
                        onStop = { stopGenerating() },
                        onOpenSettings = { showSettings = true },
                        onRetryLoad = { reloadToken++ },
                    )

                    else -> SetupPanel(
                        backdrop = backdrop,
                        status = status,
                        progress = progress,
                        downloading = downloading,
                        failure = failure ?: transferFailure,
                        sourceUrl = sourceUrl,
                        onChangeSource = { showSourceDialog = true },
                        onDownload = { startDownload() },
                        onStop = { stopDownload() },
                        onDelete = { deleteModel() },
                        onRefresh = { refreshStatus() },
                    )
                }
            }
        }

        if (showSettings) {
            SettingsDialog(
                backdrop = backdrop,
                settings = settings,
                onDismiss = { showSettings = false },
                onSave = {
                    settings = it
                    LocalAiPreferences.save(it)
                    showSettings = false
                },
            )
        }

        if (showSourceDialog) {
            ModelSourceDialog(
                backdrop = backdrop,
                currentUrl = sourceUrl,
                onDismiss = { showSourceDialog = false },
                onSave = { url ->
                    val before = sourceUrl
                    val normalized = LocalAiPreferences.saveModelSource(url)
                    sourceUrl = normalized
                    showSourceDialog = false
                    // 换源后旧的临时文件来自另一份文件，续传位置对不上，只能清掉重新开始
                    if (normalized != before && status.hasPartial) {
                        scope.launch {
                            withContext(Dispatchers.IO) { LocalModelStore.discardPartial(context) }
                            status = withContext(Dispatchers.IO) { LocalModelStore.status(context) }
                        }
                    }
                },
            )
        }
    }
}

/** 权重未就绪时的下载与状态面板 */
/** 设置页三块信息卡共用的玻璃容器，统一圆角、模糊与棱镜高光。 */
@Composable
private fun SetupPanelCard(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassCard(
        backdrop = LocalAppBackdrop.current,
        modifier = modifier.fillMaxWidth(),
        shape = GlassShapes.Card,
        blurRadius = GlassQuality.adaptiveBlur(6.dp, 0.9f),
        lensHeight = 12.dp,
        lensAmount = 20.dp,
        surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shadow = glassShadow(12.dp, 0.12f),
        highlight = Highlight.Default.copy(alpha = 0.55f),
        content = content,
    )
}

@Composable
private fun SetupPanel(
    backdrop: com.kyant.backdrop.Backdrop,
    status: ModelStatus,
    progress: DownloadProgress?,
    downloading: Boolean,
    failure: String?,
    sourceUrl: String,
    onChangeSource: () -> Unit,
    onDownload: () -> Unit,
    onStop: () -> Unit,
    onDelete: () -> Unit,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        SetupPanelCard {
            Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.SmartToy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "本地模型 ${LocalModelSpec.DISPLAY_NAME}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "量化 ${LocalModelSpec.QUANTIZATION} · 约 ${formatBytes(LocalModelSpec.EXPECTED_BYTES)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "权重下载后保存在应用私有目录，推理过程不联网，卸载应用时一并清除。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        SetupPanelCard {
            Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                val stateText = when {
                    downloading -> "正在下载"
                    status.state == ModelState.READY -> "已就绪"
                    status.state == ModelState.INVALID -> "文件不完整"
                    status.hasPartial -> "等待续传"
                    else -> "未下载"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "状态",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        stateText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (status.state != ModelState.MISSING || status.hasPartial || downloading) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "本地文件",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            when {
                                status.state == ModelState.INVALID -> "${formatBytes(status.bytes)}，需重新下载"
                                status.bytes > 0L -> formatBytes(status.bytes)
                                else -> "${formatBytes(status.partialBytes)} 已下载"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                val latest = progress
                if (downloading && latest != null) {
                    Spacer(Modifier.height(14.dp))
                    if (latest.totalKnown) {
                        LinearProgressIndicator(
                            progress = { latest.fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (latest.totalKnown) {
                                "${latest.percent}% · ${formatBytes(latest.downloadedBytes)} / ${formatBytes(latest.totalBytes)}"
                            } else {
                                formatBytes(latest.downloadedBytes)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            formatSpeed(latest.bytesPerSecond),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                failure?.let { reason ->
                    Spacer(Modifier.height(12.dp))
                    Text(
                        reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        SetupPanelCard {
            Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "下载源",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        ModelSource.describe(sourceUrl.ifEmpty { ModelSource.DEFAULT_URL }),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (sourceUrl.isEmpty()) {
                        "默认从魔搭 ModelScope 拉取，国内网络直连即可。" +
                            "也可以把同一份文件放到自己的对象存储或 CDN 上，换成自定义地址。"
                    } else {
                        "正在使用自定义地址，需与默认源为同一份 GGUF 文件。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (sourceUrl.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        sourceUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onChangeSource, enabled = !downloading) {
                    Text(if (sourceUrl.isEmpty()) "更换下载源" else "修改下载源")
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        LiquidButton(
            onClick = onDownload,
            backdrop = backdrop,
            height = 56.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                Icons.Filled.Download,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    downloading -> "下载中"
                    status.hasPartial -> "继续下载（${formatBytes(status.partialBytes)}）"
                    status.state == ModelState.INVALID -> "重新下载"
                    else -> "下载模型"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            if (downloading) {
                TextButton(onClick = onStop) { Text("停止下载") }
            } else {
                TextButton(onClick = onRefresh) { Text("刷新状态") }
            }
            Spacer(Modifier.weight(1f))
            if (!downloading && (status.state == ModelState.READY || status.hasPartial || status.bytes > 0L)) {
                TextButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("删除文件")
                }
            }
        }
    }
}

/** 权重就绪后的对话界面 */
@Composable
private fun ChatPanel(
    messages: List<ChatMessage>,
    input: String,
    generating: Boolean,
    engineReady: Boolean,
    engineInstalled: Boolean,
    failure: String?,
    stats: ChatRunStats,
    contextLimit: Int,
    listState: LazyListState,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetryLoad: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (!engineInstalled) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "本地推理层尚未接入，模型文件已就绪",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onOpenSettings) { Text("设置") }
            }
        } else if (!engineReady) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "模型加载中",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetryLoad) { Text("重新加载") }
            }
        }

        failure?.let { reason ->
            Text(
                reason,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        RunStatsBar(stats = stats, contextLimit = contextLimit)

        if (messages.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SmartToy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "模型已在本地运行，提问不会上传到网络",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                itemsIndexed(messages) { index, message ->
                    MessageBubble(
                        message = message,
                        // 只有最后一条助手消息且正在生成时，才把气泡当成流式内容
                        streaming = generating && index == messages.lastIndex &&
                            message.role == ChatRole.ASSISTANT,
                    )
                }
            }
        }

        // 输入区独占一层背景，并留出系统导航栏与键盘空间，避免任何元素压住输入框
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("输入问题…") },
                    maxLines = 4,
                    shape = GlassShapes.Item,
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = { if (generating) onStop() else onSend() },
                    enabled = generating || (input.isNotBlank() && engineReady),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = if (generating) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (generating) "停止生成" else "发送",
                    )
                }
            }
        }
    }
}

/**
 * 一轮生成的运行指标。
 *
 * 原生层只回传文本片段，拿不到逐 token 计数，这里全部按 [TokenEstimator] 估算，
 * 界面上统一带 ≈ 前缀，避免把估算值当成真实用量。
 */
private data class ChatRunStats(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val elapsedMs: Long = 0L,
    val firstTokenMs: Long = 0L,
    val running: Boolean = false,
    val stopped: Boolean = false,
) {

    /**
     * 生成速度：只统计首字之后的 decode 阶段。
     *
     * 提示词处理（prefill）与逐字生成的开销差一个数量级，混在一起算会把小模型的速度
     * 压到零点几 tok/s，和 PocketPal 这类开源方案的基准口径也不一致。
     */
    val tokensPerSecond: Float
        get() {
            if (completionTokens <= 0) return 0f
            val decodeMs = if (firstTokenMs > 0L) (elapsedMs - firstTokenMs) else elapsedMs
            if (decodeMs < 200L) return 0f
            return completionTokens * 1000f / decodeMs
        }

    /** 上下文占用：提示词与已生成内容合计 */
    val contextTokens: Int get() = promptTokens + completionTokens

    val hasData: Boolean get() = promptTokens > 0 || completionTokens > 0
}

/**
 * 运行指标条：生成速度与上下文占用。
 *
 * 参考 PocketPal 等开源本地方案把 tokens/s 与上下文用量放在对话页常驻位置：
 * 速度让用户直观感知设备推理能力，上下文进度在接近上限时变色提醒。
 */
@Composable
private fun RunStatsBar(stats: ChatRunStats, contextLimit: Int) {
    if (!stats.hasData) return
    val ratio = if (contextLimit > 0) {
        (stats.contextTokens.toFloat() / contextLimit).coerceIn(0f, 1f)
    } else {
        0f
    }
    val warn = ratio >= 0.85f
    val accent = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "≈ " + String.format(Locale.US, "%.1f", stats.tokensPerSecond) + " tok/s",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "上下文 ≈ ${stats.contextTokens} / $contextLimit",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = when {
                    stats.running && stats.firstTokenMs > 0L ->
                        "首字 " + String.format(Locale.US, "%.1f s", stats.firstTokenMs / 1000.0)
                    stats.running -> "读提示词…"
                    stats.stopped -> "已停止 · " + String.format(Locale.US, "%.1f s", stats.elapsedMs / 1000.0)
                    else -> String.format(Locale.US, "%.1f s", stats.elapsedMs / 1000.0)
                },
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = accent,
            trackColor = accent.copy(alpha = 0.15f),
        )
    }
}

/**
 * 单条消息气泡。
 *
 * 用户消息原样显示；助手消息先经 [ThinkBlockParser] 拆出思考内容，再用
 * [AssistantMessageBody] 渲染可折叠思考区与 Markdown 正文，气泡里不再残留 think 标签。
 */
@Composable
private fun MessageBubble(message: ChatMessage, streaming: Boolean = false) {
    val isUser = message.role == ChatRole.USER
    val background = if (isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    }
    val textColor = if (isUser) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .background(color = background, shape = GlassShapes.Item)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (isUser) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor,
                )
            } else {
                val parts: MessageParts = remember(message.text) { ThinkBlockParser.split(message.text) }
                AssistantMessageBody(parts = parts, textColor = textColor, streaming = streaming)
            }
        }
    }
}

/** 对话设置：系统提示与历史消息条数 */
@Composable
private fun SettingsDialog(
    backdrop: com.kyant.backdrop.Backdrop,
    settings: LocalAiSettings,
    onDismiss: () -> Unit,
    onSave: (LocalAiSettings) -> Unit,
) {
    var draftPrompt by remember { mutableStateOf(settings.systemPrompt) }
    var draftLimit by remember { mutableFloatStateOf(settings.contextMessageLimit.toFloat()) }
    var draftStartupEnabled by remember { mutableStateOf(settings.startupTipEnabled) }
    var draftStartupPrompt by remember { mutableStateOf(settings.startupPrompt) }
    var draftThinking by remember { mutableStateOf(settings.thinkingEnabled) }

    // 弹窗是居中面板，正文超过屏幕高度时按钮会被顶出去；
    // 正文单独限高滚动，取消与保存固定在面板底部，200% 字体下也能操作
    // 用当前窗口容器高度换算，横竖屏与分屏都按真实可用高度算，
    // 不读 Configuration 的屏幕尺寸，避免被系统字体缩放与窗口模式带偏
    val windowInfo = LocalWindowInfo.current
    val windowDensity = LocalDensity.current
    val bodyMaxHeight = with(windowDensity) { (windowInfo.containerSize.height * 0.62f).toDp() }

    LiquidGlassDialog(backdrop = backdrop, onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = bodyMaxHeight)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "对话设置",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = draftPrompt,
                onValueChange = {
                    draftPrompt = if (it.length <= LocalAiSettings.MAX_PROMPT_LENGTH) it
                    else it.substring(0, LocalAiSettings.MAX_PROMPT_LENGTH)
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("系统提示") },
                placeholder = { Text("留空表示不附带系统提示") },
                minLines = 2,
                maxLines = 4,
                shape = GlassShapes.Item,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("显示思考过程", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "开启后模型先推理再回答，思考内容折叠在气泡内；关闭更省时间与上下文",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = draftThinking,
                    onCheckedChange = { draftThinking = it },
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("显示 AI 悬浮球", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "只控制首页可拖动的 AI 入口，点开进入完整 AI 对话；" +
                            "「AI 提示」只控制每日一句、单词助记、短语用法、答错辨析、出题建议和结果复盘。" +
                            "例句朗读与就地提问属于核心功能，不受这两个开关影响",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = draftStartupEnabled,
                    onCheckedChange = { draftStartupEnabled = it },
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = draftStartupPrompt,
                onValueChange = {
                    draftStartupPrompt = if (it.length <= LocalAiSettings.MAX_PROMPT_LENGTH) it
                    else it.substring(0, LocalAiSettings.MAX_PROMPT_LENGTH)
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("启动对话补充提示") },
                placeholder = { Text("可留空；填写后会在从首页小提示进入 AI 时追加发送") },
                minLines = 2,
                maxLines = 3,
                shape = GlassShapes.Item,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "携带历史消息 ${draftLimit.toInt()} 条",
                style = MaterialTheme.typography.bodyMedium,
            )
            Slider(
                value = draftLimit,
                onValueChange = { draftLimit = it },
                valueRange = LocalAiSettings.MIN_CONTEXT_LIMIT.toFloat()..
                    LocalAiSettings.MAX_CONTEXT_LIMIT.toFloat(),
                steps = LocalAiSettings.MAX_CONTEXT_LIMIT - LocalAiSettings.MIN_CONTEXT_LIMIT - 1,
            )
            Text(
                "条数越多上下文越完整，生成速度越慢",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("取消") }
            TextButton(
                onClick = {
                    // 用 copy 保留本弹窗不涉及的字段，避免保存时把「AI 提示」与「答错辨析」
                    // 两个开关悄悄写回默认值 true
                    onSave(
                        settings.copy(
                            contextMessageLimit = draftLimit.toInt(),
                            systemPrompt = draftPrompt,
                            startupTipEnabled = draftStartupEnabled,
                            startupPrompt = draftStartupPrompt,
                            thinkingEnabled = draftThinking,
                        ),
                    )
                },
            ) { Text("保存") }
        }
    }
}

/** 下载源配置：默认使用魔搭直链，也可以换成自有对象存储或 CDN 上的地址 */
@Composable
private fun ModelSourceDialog(
    backdrop: com.kyant.backdrop.Backdrop,
    currentUrl: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember { mutableStateOf(currentUrl) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember {
        mutableStateOf(ModelSource.describe(currentUrl.ifEmpty { ModelSource.DEFAULT_URL }))
    }

    // 边输入边校验，错误就地显示在输入框下方，保存按钮只在地址合法时可用
    fun inspect(text: String) {
        draft = text
        try {
            preview = ModelSource.describe(ModelSource.resolve(text))
            error = null
        } catch (e: IllegalArgumentException) {
            error = e.message ?: "下载地址无效"
        }
    }

    // 与设置弹窗同一条规则：正文限高滚动，保存按钮固定在面板底部
    val sourceBodyMaxHeight = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.height * 0.62f).toDp()
    }

    LiquidGlassDialog(backdrop = backdrop, onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = sourceBodyMaxHeight)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "模型下载源",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "留空使用${ModelSource.describe(ModelSource.DEFAULT_URL)}。" +
                    "换成自有地址时，文件需与默认源为同一份 GGUF，服务器需支持 Range 续传。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = draft,
                onValueChange = { inspect(it) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("下载地址") },
                placeholder = { Text("留空使用默认源") },
                minLines = 2,
                maxLines = 4,
                isError = error != null,
                shape = GlassShapes.Item,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                error ?: "当前来源：$preview",
                style = MaterialTheme.typography.bodySmall,
                color = if (error != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("取消") }
            TextButton(onClick = { onSave(draft) }, enabled = error == null) { Text("保存") }
        }
    }
}
