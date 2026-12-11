package com.ssjq.english.ai

/** 消息角色，命名与 GGUF 模型使用的对话模板一致 */
enum class ChatRole { SYSTEM, USER, ASSISTANT }

/** 一条对话消息 */
data class ChatMessage(val role: ChatRole, val text: String)

/**
 * 对话历史的纯函数操作。
 *
 * 界面负责持有列表，这里只负责增删与上下文裁剪，便于单独验证。
 */
object ChatHistory {

    /** 追加一条消息；空白内容直接忽略，避免把空回车送进模型 */
    fun add(messages: List<ChatMessage>, role: ChatRole, text: String): List<ChatMessage> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return messages
        return messages + ChatMessage(role, trimmed)
    }

    /** 追加一条空的助手消息作为生成占位，生成过程中往这条里追加增量文本 */
    fun startAssistant(messages: List<ChatMessage>): List<ChatMessage> =
        messages + ChatMessage(ChatRole.ASSISTANT, "")

    /** 往最后一条消息追加增量文本；列表为空时原样返回 */
    fun appendToLast(messages: List<ChatMessage>, chunk: String): List<ChatMessage> {
        if (messages.isEmpty() || chunk.isEmpty()) return messages
        val last = messages.last()
        return messages.dropLast(1) + last.copy(text = last.text + chunk)
    }

    /** 删除最后一条消息，用于生成失败或停止后丢弃空的助手占位 */
    fun dropLast(messages: List<ChatMessage>): List<ChatMessage> =
        if (messages.isEmpty()) messages else messages.dropLast(1)

    /**
     * 构造发给引擎的上下文。
     *
     * 只保留最近 [limit] 条非空消息，系统提示非空白时置于最前。
     * 本地 1.7B 模型的上下文窗口有限，历史消息越多生成越慢。
     */
    fun contextFor(
        messages: List<ChatMessage>,
        systemPrompt: String,
        limit: Int,
    ): List<ChatMessage> {
        val effectiveLimit = limit.coerceAtLeast(1)
        val usable = messages.filter { it.text.isNotBlank() }
        val tail = if (usable.size <= effectiveLimit) usable else usable.takeLast(effectiveLimit)
        val prompt = systemPrompt.trim()
        return if (prompt.isEmpty()) tail else listOf(ChatMessage(ChatRole.SYSTEM, prompt)) + tail
    }
}
