package com.ssjq.english.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QwenChatMlPromptTest {

    @Test
    fun `提示词按 ChatML 顺序拼接角色与内容`() {
        val messages = listOf(
            ChatMessage(ChatRole.SYSTEM, "你是助手"),
            ChatMessage(ChatRole.USER, "你好"),
        )

        val prompt = QwenChatMlPrompt.build(messages, disableThinking = false)

        assertEquals(
            "<|im_start|>system\n你是助手<|im_end|>\n" +
                "<|im_start|>user\n你好<|im_end|>\n" +
                "<|im_start|>assistant\n",
            prompt,
        )
    }

    @Test
    fun `关闭思考时在助手开头预填完整空思考块`() {
        val prompt = QwenChatMlPrompt.build(
            listOf(ChatMessage(ChatRole.USER, "你好")),
            disableThinking = true,
        )

        // 开始与结束标记都要有，否则模型会继续补思考内容，界面上残留 think 标签
        assertTrue(prompt.endsWith("<|im_start|>assistant\n<think>\n\n</think>\n\n"))
    }

    @Test
    fun `空白消息不会写入提示词`() {
        val messages = listOf(
            ChatMessage(ChatRole.USER, "   "),
            ChatMessage(ChatRole.ASSISTANT, ""),
            ChatMessage(ChatRole.USER, "继续"),
        )

        val prompt = QwenChatMlPrompt.build(messages, disableThinking = false)

        assertFalse(prompt.contains("im_start|>assistant\n<|im_end|>"))
        val starts = Regex(Regex.escape(QwenChatMlPrompt.START)).findAll(prompt).count()
        assertEquals(2, starts)
    }

    @Test
    fun `消息内容首尾空白被裁掉`() {
        val prompt = QwenChatMlPrompt.build(
            listOf(ChatMessage(ChatRole.USER, "  你好  ")),
            disableThinking = false,
        )

        assertTrue(prompt.contains("<|im_start|>user\n你好<|im_end|>"))
    }

    @Test
    fun `长度统计与实际提示词一致`() {
        val messages = listOf(ChatMessage(ChatRole.USER, "hello"))

        assertEquals(
            QwenChatMlPrompt.build(messages).length,
            QwenChatMlPrompt.length(messages),
        )
    }

    @Test
    fun `角色名称与模板一致`() {
        assertEquals("system", QwenChatMlPrompt.roleName(ChatRole.SYSTEM))
        assertEquals("user", QwenChatMlPrompt.roleName(ChatRole.USER))
        assertEquals("assistant", QwenChatMlPrompt.roleName(ChatRole.ASSISTANT))
    }
}
