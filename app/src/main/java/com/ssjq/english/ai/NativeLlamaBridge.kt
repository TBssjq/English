package com.ssjq.english.ai

/**
 * 原生推理库的 JNI 入口。
 *
 * 动态库在类初始化时加载一次。若当前设备缺少对应 ABI 的库，
 * [requireReady] 会抛出带原因的异常，界面据此提示用户，而不是静默降级。
 */
internal object NativeLlamaBridge {

    private const val LIBRARY_NAME = "qwenengine"

    private val loadFailure: String? = runCatching { System.loadLibrary(LIBRARY_NAME) }
        .exceptionOrNull()
        ?.message

    /** 动态库是否加载成功 */
    val ready: Boolean get() = loadFailure == null

    /** 动态库不可用时抛出异常，由界面展示原因 */
    fun requireReady() {
        val failure = loadFailure ?: return
        throw IllegalStateException("本地推理库未能加载：$failure")
    }

    /** 加载模型，返回原生句柄；失败时抛出异常 */
    external fun nativeLoad(modelPath: String, contextSize: Int, threadCount: Int): Long

    /**
     * 按提示词生成文本，逐段回调 [sink]。
     *
     * 正常结束或被停止时返回 null，失败时返回错误说明。
     */
    external fun nativeGenerate(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        repeatPenalty: Float,
        repeatLastN: Int,
        sink: NativeTokenSink,
    ): String?

    /** 请求停止当前生成，可从任意线程调用 */
    external fun nativeStop(handle: Long)

    /** 释放模型与上下文 */
    external fun nativeFree(handle: Long)

    /** 返回实际生效的上下文窗口大小 */
    external fun nativeContextSize(handle: Long): Int

    /** 返回 llama.cpp 版本号 */
    external fun nativeVersion(): String
}
