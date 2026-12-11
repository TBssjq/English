package com.ssjq.english.ai.embed

import android.content.Context
import com.ssjq.english.ai.ChatMessage
import com.ssjq.english.ai.LocalAiEngine
import com.ssjq.english.ai.LocalAiEngineRegistry
import com.ssjq.english.ai.LocalAiPreferences
import com.ssjq.english.ai.LocalModelStore
import com.ssjq.english.ai.ModelState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 嵌入式提示共用的本地推理通道。
 *
 * 与对话页的区别：
 * - 引擎由本对象统一持有，同一时间只跑一次生成，用完一段时间自动释放；
 * - 每次请求都带超时，失败或超时都只返回 null，由调用方退回静态文案；
 * - 全部在 IO 线程执行，界面侧永远不会因为等模型而卡住。
 */
object EmbeddedAiHost {

    /** 原始输出超过这个长度就停止生成，清洗后反正也放不进卡片 */
    private const val MAX_RAW_CHARS = 800

    /** 中途停止后给原生线程一点收尾时间，避免下一次生成撞上未结束的推理 */
    private const val SETTLE_MILLIS = 300L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 保护引擎创建与释放 */
    private val engineLock = Mutex()

    /** 保证同一时刻只有一次生成 */
    private val generateLock = Mutex()

    private var engine: LocalAiEngine? = null

    private var releaseJob: Job? = null

    /**
     * 嵌入式提示总开关的统一状态源。
     *
     * 偏好存储只在第一次访问时读一次，之后开关由 [setTipsEnabled] 推送，
     * 界面收集这个状态就能立刻隐藏或恢复提示区块，不必等页面回到前台再查偏好。
     */
    private val tipsEnabledState: MutableStateFlow<Boolean> by lazy { MutableStateFlow(isEnabled()) }

    /** 界面观察用的只读开关状态，与偏好存储保持同一语义 */
    val tipsEnabled: StateFlow<Boolean> get() = tipsEnabledState.asStateFlow()

    /** 嵌入式提示总开关，同步读取持久化值，引擎侧复核用 */
    fun isEnabled(): Boolean = runCatching { LocalAiPreferences.isEmbeddedTipsEnabled() }
        .getOrDefault(true)

    /**
     * 写入总开关：先落盘，再推送状态，关闭时同时释放推理引擎。
     *
     * 界面只调用这一个入口，状态源与持久化值不会分叉。
     */
    fun setTipsEnabled(enabled: Boolean) {
        LocalAiPreferences.setEmbeddedTipsEnabled(enabled)
        tipsEnabledState.value = enabled
        if (!enabled) releaseNow()
    }

    /** 答错辨析开关：总开关关闭时一律不显示 */
    fun isWrongAnswerTipEnabled(): Boolean =
        isEnabled() && runCatching { LocalAiPreferences.isWrongAnswerTipEnabled() }.getOrDefault(true)

    /**
     * 当前能不能用 AI 提示。
     *
     * 会读文件确认权重是否完整，所以放在 IO 线程，界面只在进入页面时问一次。
     */
    /**
     * 引擎与权重是否就绪。
     *
     * 这里不检查「AI 提示」总开关：例句生成与就地提问属于核心功能，
     * 关闭提示开关只是隐藏可选的助记、每日一句等卡片，不应切断用户主动发起的推理。
     * 可选提示由各自的界面层用 [isEnabled] 提前判停。
     */
    suspend fun availability(context: Context): EmbeddedAiAvailability = withContext(Dispatchers.IO) {
        if (!LocalAiEngineRegistry.installed) return@withContext EmbeddedAiAvailability.ENGINE_MISSING
        val status = runCatching { LocalModelStore.status(context.applicationContext) }.getOrNull()
        if (status?.state == ModelState.READY) {
            EmbeddedAiAvailability.AVAILABLE
        } else {
            EmbeddedAiAvailability.MODEL_MISSING
        }
    }

    /**
     * 跑一次提示生成。
     *
     * 返回模型原始输出（可能带思考块，交给 [EmbeddedTipPolicy.sanitize] 清洗），
     * 任何异常、超时、取消都返回 null，调用方不得依赖它一定成功。
     */
    suspend fun generate(
        context: Context,
        messages: List<ChatMessage>,
        timeoutMillis: Long,
    ): String? {
        return generateLock.withLock {
            val target = obtainEngine(context) ?: return@withLock null
            val builder = StringBuilder()
            var abortedEarly = false
            val raw = try {
                withTimeoutOrNull(timeoutMillis) {
                    target.generate(messages)
                        .takeWhile { builder.length < MAX_RAW_CHARS }
                        .collect { piece -> builder.append(piece) }
                    builder.toString()
                }
            } catch (error: Throwable) {
                // 生成失败时引擎状态不可信，直接释放，下次重新加载
                releaseEngine()
                return@withLock null
            }
            if (raw == null) {
                abortedEarly = true
            } else if (builder.length >= MAX_RAW_CHARS) {
                abortedEarly = true
            }
            if (abortedEarly) delay(SETTLE_MILLIS)
            scheduleIdleRelease()
            (raw ?: builder.toString()).takeIf { it.isNotBlank() }
        }
    }

    /** 立即释放引擎，模型设置变更或页面要求释放时调用 */
    fun releaseNow() {
        scope.launch { releaseEngine() }
    }

    private suspend fun obtainEngine(context: Context): LocalAiEngine? = engineLock.withLock {
        engine?.let { return@withLock it }
        val created = runCatching { LocalAiEngineRegistry.create(context.applicationContext) }
            .getOrNull() ?: return@withLock null
        val path = runCatching { LocalModelStore.modelFile(context.applicationContext).absolutePath }
            .getOrNull()
        if (path.isNullOrBlank()) {
            runCatching { created.close() }
            return@withLock null
        }
        val loaded = runCatching { created.load(path) }.isSuccess
        if (!loaded) {
            runCatching { created.close() }
            return@withLock null
        }
        engine = created
        created
    }

    private suspend fun releaseEngine() {
        engineLock.withLock {
            releaseJob?.cancel()
            releaseJob = null
            val current = engine
            engine = null
            runCatching { current?.close() }
        }
    }

    /** 一段时间没有新请求就释放引擎，把常驻内存还给系统 */
    private fun scheduleIdleRelease() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(EmbeddedTipPolicy.IDLE_RELEASE_MILLIS)
            releaseEngine()
        }
    }
}
