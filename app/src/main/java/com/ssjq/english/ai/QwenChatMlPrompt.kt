package com.ssjq.english.ai

/**
 * Qwen3 使用的 ChatML 提示词构造。
 *
 * 模板拼接全部放在这里，原生层只接收拼接完成的提示词，便于单独验证。
 */
object QwenChatMlPrompt {

    /** 一条消息的起始标记 */
    const val START = "<|im_start|>"

    /** 一条消息的结束标记 */
    const val END = "<|im_end|>"

    /**
     * 空的思考块。
     *
     * Qwen3 默认先输出思考过程；把完整的空思考块（开始与结束标记）预先填进
     * 助手回复开头，模型会直接从正式回答开始生成。
     *
     * 这里必须带上结束标记：只填开始标记时模型会继续补思考内容，界面上就会
     * 出现裸露的 `<think>` 片段。
     */
    private const val EMPTY_THINK_BLOCK = "<think>\n\n</think>\n\n"

    /** 角色在提示词中的写法 */
    fun roleName(role: ChatRole): String = when (role) {
        ChatRole.SYSTEM -> "system"
        ChatRole.USER -> "user"
        ChatRole.ASSISTANT -> "assistant"
    }

    /**
     * 把消息序列拼成完整提示词。
     *
     * 空白消息会被跳过；末尾总是追加一条助手消息的开头，等待模型续写。
     */
    fun build(messages: List<ChatMessage>, disableThinking: Boolean = true): String {
        val builder = StringBuilder()
        messages.forEach { message ->
            val content = message.text.trim()
            if (content.isEmpty()) return@forEach
            builder.append(START).append(roleName(message.role)).append('\n')
            builder.append(content).append(END).append('\n')
        }
        builder.append(START).append(roleName(ChatRole.ASSISTANT)).append('\n')
        if (disableThinking) builder.append(EMPTY_THINK_BLOCK)
        return builder.toString()
    }

    /** 提示词的字符数量，用于界面提示上下文占用 */
    fun length(messages: List<ChatMessage>, disableThinking: Boolean = true): Int =
        build(messages, disableThinking).length
}
