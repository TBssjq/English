package com.ssjq.english.ai

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 后台下载的当前状况 */
sealed interface ModelTransfer {

    /** 没有进行中的下载 */
    data object Idle : ModelTransfer

    /** 正在下载，[progress] 是最新进度 */
    data class Running(val progress: DownloadProgress) : ModelTransfer

    /** 下载失败，[partialBytes] 是已经留在磁盘上的字节数，重试时从该位置继续 */
    data class Failed(val message: String, val partialBytes: Long) : ModelTransfer

    /** 下载完成，[bytes] 是权重文件的字节数 */
    data class Completed(val bytes: Long) : ModelTransfer
}

/**
 * 应用级的模型下载器。
 *
 * 下载挂在应用作用域上，退出本地 AI 页面或切换到别的页面都不会中断，
 * 首启提示与本地 AI 页面观察同一份状态，进度只在这里产生。
 */
object ModelDownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<ModelTransfer>(ModelTransfer.Idle)
    val state: StateFlow<ModelTransfer> = _state.asStateFlow()

    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var job: Job? = null

    val isRunning: Boolean get() = job?.isActive == true

    /** 应用启动时绑定进程级 Context，避免持有 Activity 引用 */
    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * 开始下载，已经在下时直接返回。
     *
     * 磁盘上残留的 .part 会被 [ModelDownloader] 接着写，所以取消后重试、
     * 或者进程被系统回收后再次进入应用都能续传。
     */
    fun start() {
        synchronized(lock) {
            if (job?.isActive == true) return
            val context = appContext
                ?: error("ModelDownloadManager 未初始化，请先调用 attach(context)")
            job = scope.launch { runDownload(context) }
        }
    }

    /** 取消下载，已经写入的字节保留在临时文件里，下次继续 */
    fun cancel() {
        synchronized(lock) {
            job?.cancel()
            job = null
        }
    }

    /** 清除失败记录，让界面回到未开始的状态 */
    fun clearFailure() {
        if (_state.value is ModelTransfer.Failed) _state.value = ModelTransfer.Idle
    }

    private suspend fun runDownload(context: Context) {
        try {
            val partialBytes = LocalModelStore.status(context).partialBytes
            _state.value = ModelTransfer.Running(
                DownloadProgress(partialBytes, LocalModelSpec.EXPECTED_BYTES),
            )
            val source = ModelSource.resolve(LocalAiPreferences.loadModelSource())
            val bytes = ModelDownloader(context, source).download { latest ->
                _state.value = ModelTransfer.Running(latest)
            }
            _state.value = ModelTransfer.Completed(bytes)
        } catch (e: CancellationException) {
            _state.value = ModelTransfer.Idle
            throw e
        } catch (e: Exception) {
            val partialBytes = LocalModelStore.status(context).partialBytes
            _state.value = ModelTransfer.Failed(e.message ?: "模型下载失败", partialBytes)
        }
    }
}
