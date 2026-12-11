package com.ssjq.english.service

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import java.net.URLEncoder

/** 取流或解码迟迟没有结果时的兜底时长，避免发音入口长时间无反馈 */
private const val PRONUNCIATION_TIMEOUT_MS = 5_000L

/**
 * 有道词典发音播放器。
 *
 * 全程只保留一个 MediaPlayer 实例：新的发音会先释放上一个，页面销毁时必须调用 [release]。
 *
 * 支持预热：[preload] 提前把某个词的音频 load 好（prepareAsync 到 ready 但不播放），
 * 用户随后点发音时直接 start，省掉网络取流的那一段延迟。
 * 由于始终只有一个实例，缓存天然只覆盖「当前关心的那一个词」，不会随翻词累积内存。
 */
class PronunciationPlayer {

    private var player: MediaPlayer? = null

    /** 当前装载的音源标识，形如 `word#type`；null 表示没有实例 */
    private var loadedKey: String? = null

    /** 当前实例是否已 prepare 完成，可以立刻 start */
    private var prepared = false

    /** 预热装载完成后是否要自动播放：预热时为 false，用户点发音时才置 true */
    private var playWhenReady = false

    /** 当前音源的准备完成回调：MediaPlayer 可以出声或已经失败时触发一次 */
    private var readyCallback: ((Boolean) -> Unit)? = null

    /** 当前音源的播完回调：例句题用它开始计时，单词发音传 null */
    private var completion: ((Boolean) -> Unit)? = null

    /** 媒体播放器卡在取流阶段时的兜底计时 */
    private val mainHandler = Handler(Looper.getMainLooper())
    private var failureTimeout: Runnable? = null

    /**
     * 预热：把 word 的发音装载到内存但不播放。
     * 已经装载同一个音源时直接返回，避免重复建连；失败静默忽略（预热不该影响交互）。
     */
    @Synchronized
    fun preload(word: String, type: Int = 2) {
        if (word.isBlank()) return
        val key = keyOf(word, type)
        if (key == loadedKey) return
        releaseInternal()
        runCatching { load(key, word, type, autoStart = false) }
            .onFailure { releaseInternal() }
    }

    @Synchronized
    fun speak(word: String, type: Int = 2) {
        speak(word, type, onReady = null, onDone = null)
    }

    /**
     * 朗读任意文本并回调结果。
     *
     * 有道词典的 dictvoice 接口对单词与整句使用同一条取流地址，例句直接走这里，
     * 不再依赖系统 TTS。回调只触发一次：正常播完为 true，被新发音打断、
     * 取流失败或解码失败为 false。
     */
    @Synchronized
    fun speak(word: String, type: Int, onReady: ((Boolean) -> Unit)? = null, onDone: ((Boolean) -> Unit)? = null) {
        if (word.isBlank()) {
            notifyReady(false)
            onDone?.invoke(false)
            return
        }
        // 新请求会打断上一段音频，上一段的等待方必须先收到失败，避免计时永远不放开
        notifyReady(false)
        notifyCompletion(false)
        val key = keyOf(word, type)
        val current = player
        if (current != null && key == loadedKey && prepared) {
            readyCallback = onReady
            completion = onDone
            notifyReady(true)
            val started = runCatching {
                current.seekTo(0)
                current.start()
            }.isSuccess
            if (!started) notifyCompletion(false)
            return
        }
        releaseInternal()
        readyCallback = onReady
        completion = onDone
        runCatching { load(key, word, type, autoStart = true) }
            .onSuccess { armFailureTimeout() }
            .onFailure {
                cancelFailureTimeout()
                notifyReady(false)
                notifyCompletion(false)
            }
    }

    @Synchronized
    fun release() {
        releaseInternal()
    }

    private fun releaseInternal() {
        cancelFailureTimeout()
        notifyReady(false)
        notifyCompletion(false)
        player?.let { mp ->
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        player = null
        loadedKey = null
        prepared = false
        playWhenReady = false
    }

    private fun load(key: String, word: String, type: Int, autoStart: Boolean) {
        val encoded = URLEncoder.encode(word, "UTF-8")
        val url = "https://dict.youdao.com/dictvoice?audio=$encoded&type=$type"
        var created: MediaPlayer? = null
        val result = runCatching {
            created = MediaPlayer()
            created!!.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(url)
                setOnPreparedListener { mp ->
                    // 回调可能在别的线程，状态字段与 start 都要同步
                    synchronized(this@PronunciationPlayer) {
                        if (player !== mp) return@synchronized
                        prepared = true
                        cancelFailureTimeout()
                        notifyReady(true)
                        if (playWhenReady) {
                            playWhenReady = false
                            val started = runCatching { mp.start() }.isSuccess
                            if (!started) notifyCompletion(false)
                        }
                    }
                }
                setOnCompletionListener { mp -> onCompleted(mp) }
                setOnErrorListener { mp, _, _ ->
                    finish(mp)
                    true
                }
                prepareAsync()
            }
        }
        result.onSuccess {
            player = created
            loadedKey = key
            prepared = false
            playWhenReady = autoStart
        }
        result.onFailure { e ->
            created?.reset()
            created?.release()
            player = null
            loadedKey = null
            prepared = false
            playWhenReady = false
            notifyReady(false)
            notifyCompletion(false)
            throw e
        }
    }

    /**
     * 正常播完：保留已 prepare 的实例。
     *
     * 旧实现播完就 release，用户对同一个词再点一次发音又要重新走一遍网络取流；
     * 现在实例留着（仍是同一个词、同一路音源），下次点击 seekTo(0) 直接出声，
     * 内存上依旧只占一个 MediaPlayer，不会随点击次数增长。
     */
    @Synchronized
    private fun onCompleted(mp: MediaPlayer) {
        if (player !== mp) {
            mp.release()
            return
        }
        // 停在结尾，下一次 start 前 speak 会先 seekTo(0)
        prepared = true
        playWhenReady = false
        cancelFailureTimeout()
        notifyReady(true)
        notifyCompletion(true)
    }

    /** 出错：释放该实例；它仍是当前实例时顺带清空字段，避免留下已释放的引用 */
    @Synchronized
    private fun finish(mp: MediaPlayer) {
        // 先 reset 再 release，清掉 NuCachedSource / GenericSource 的内部缓存状态，
        // 否则同一进程里网络恢复后继续复用旧实例会一直失败
        runCatching { mp.reset() }
        runCatching { mp.release() }
        if (player === mp) {
            cancelFailureTimeout()
            player = null
            loadedKey = null
            prepared = false
            playWhenReady = false
        }
        notifyReady(false)
        notifyCompletion(false)
    }

    /**
     * 媒体播放器迟迟没有 prepare 完成时，主动按失败收尾。
     * 有道接口断网时 MediaPlayer 会反复重试，没有超时兜底就会一直静默。
     */
    private fun armFailureTimeout() {
        if (prepared) return
        cancelFailureTimeout()
        val timeout = Runnable {
            synchronized(this@PronunciationPlayer) {
                if (!prepared) player?.let { finish(it) }
            }
        }
        failureTimeout = timeout
        mainHandler.postDelayed(timeout, PRONUNCIATION_TIMEOUT_MS)
    }

    private fun cancelFailureTimeout() {
        failureTimeout?.let(mainHandler::removeCallbacks)
        failureTimeout = null
    }

    /** 准备回调只触发一次：true 表示可以出声，false 表示取流或解码失败 */
    private fun notifyReady(success: Boolean) {
        val callback = readyCallback ?: return
        readyCallback = null
        callback(success)
    }

    /** 回调只触发一次；没有等待方时什么都不做 */
    private fun notifyCompletion(success: Boolean) {
        val callback = completion ?: return
        completion = null
        callback(success)
    }

    private fun keyOf(word: String, type: Int): String = "$word#$type"
}
