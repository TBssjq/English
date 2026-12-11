package com.ssjq.english.ai

import android.content.Context
import kotlinx.coroutines.flow.Flow

/**
 * 本地推理引擎接口。
 *
 * 权重加载与文本生成都由 native 推理层实现，界面只依赖这个接口：
 * native 层完成实现后在应用启动时通过 [LocalAiEngineRegistry.install] 注册即可接管对话。
 */
interface LocalAiEngine {

    /** 引擎名称，展示在对话界面顶部 */
    val displayName: String

    /** 加载权重；失败时抛出异常，由界面展示原因。路径来自 [LocalModelStore.modelFile] */
    suspend fun load(modelPath: String)

    /**
     * 按消息序列生成回复，逐段返回增量文本。
     * 调用方取消收集的协程即代表停止生成，实现需要在该协程被取消时结束推理。
     */
    fun generate(messages: List<ChatMessage>): Flow<String>

    /** 释放权重占用的内存 */
    fun close()
}

/**
 * 引擎注册点。
 *
 * 界面通过 [create] 取得引擎实例；没有注册时返回 null，界面据此提示推理层尚未接入，
 * 权重下载与状态管理仍然可用。
 */
object LocalAiEngineRegistry {

    @Volatile
    private var factory: ((Context) -> LocalAiEngine)? = null

    fun install(factory: (Context) -> LocalAiEngine) {
        this.factory = factory
    }

    fun create(context: Context): LocalAiEngine? = factory?.invoke(context)

    val installed: Boolean get() = factory != null
}
