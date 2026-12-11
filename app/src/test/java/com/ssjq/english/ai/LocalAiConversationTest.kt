package com.ssjq.english.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 完整 AI 对话的存储规则：编解码、条数上限、启动问题只消费一次 */
class LocalAiConversationTest {

    private fun messages(count: Int): List<ChatMessage> =
        (1..count).map { index ->
            ChatMessage(
                if (index % 2 == 1) ChatRole.USER else ChatRole.ASSISTANT,
                "第 ${index} 条消息",
            )
        }

    @Test
    fun trimKeepsOnlyLatestMessages() {
        val trimmed = LocalAiConversationPolicy.trim(messages(25))
        assertEquals(LocalAiConversationPolicy.MAX_MESSAGES, trimmed.size)
        assertEquals("第 6 条消息", trimmed.first().text)
        assertEquals("第 25 条消息", trimmed.last().text)
    }

    @Test
    fun trimKeepsShortListUntouched() {
        val source = messages(3)
        assertEquals(source, LocalAiConversationPolicy.trim(source))
        assertEquals(emptyList<ChatMessage>(), LocalAiConversationPolicy.trim(emptyList()))
    }

    @Test
    fun codecRoundTripsMessagesWithSpecialCharacters() {
        val source = listOf(
            ChatMessage(ChatRole.USER, "换行\n与竖线|都在正文里"),
            ChatMessage(ChatRole.ASSISTANT, "回答里带表情符号 🙂 和制表符\t"),
            ChatMessage(ChatRole.SYSTEM, "系统提示"),
        )
        assertEquals(source, LocalAiConversationCodec.decode(LocalAiConversationCodec.encode(source)))
    }

    @Test
    fun codecKeepsAtMostTwentyMessages() {
        val decoded = LocalAiConversationCodec.decode(LocalAiConversationCodec.encode(messages(30)))
        assertEquals(LocalAiConversationPolicy.MAX_MESSAGES, decoded.size)
        assertEquals("第 30 条消息", decoded.last().text)
    }

    @Test
    fun codecSkipsBrokenLinesAndBlankText() {
        val raw = listOf(
            "v1",
            "USER|5L2g5aW9",
            "未知角色|5L2g5aW9",
            "没有分隔符的一行",
            "ASSISTANT|这不是合法的 Base64",
            "ASSISTANT|",
        ).joinToString("\n")
        val decoded = LocalAiConversationCodec.decode(raw)
        assertEquals(1, decoded.size)
        assertEquals(ChatRole.USER, decoded.first().role)
        assertEquals("你好", decoded.first().text)
    }

    @Test
    fun codecRejectsUnknownHeaderAndBlankInput() {
        assertEquals(emptyList<ChatMessage>(), LocalAiConversationCodec.decode(null))
        assertEquals(emptyList<ChatMessage>(), LocalAiConversationCodec.decode(""))
        assertEquals(emptyList<ChatMessage>(), LocalAiConversationCodec.decode("v2\nUSER|5L2g5aW9"))
        assertEquals(emptyList<ChatMessage>(), LocalAiConversationCodec.decode("随便一段文字"))
    }

    @Test
    fun emptyConversationEncodesToHeaderOnly() {
        assertEquals("v1", LocalAiConversationCodec.encode(emptyList()))
        assertEquals(emptyList<ChatMessage>(), LocalAiConversationCodec.decode("v1"))
    }

    @Test
    fun startupPromptIsSentOncePerToken() {
        // 没有携带启动问题时不发送
        assertFalse(LocalAiConversationPolicy.shouldAutoSend("", 0L, 0L))
        assertFalse(LocalAiConversationPolicy.shouldAutoSend("解释一下单词", 0L, 0L))
        // 首次携带标识进入需要发送
        assertTrue(LocalAiConversationPolicy.shouldAutoSend("解释一下单词", 123L, 0L))
        // 同一标识已经消费过就不再发送（屏幕旋转 / 再次进入都不重复）
        assertFalse(LocalAiConversationPolicy.shouldAutoSend("解释一下单词", 123L, 123L))
        // 换一个标识（用户再次从首页点提示词）重新发送
        assertTrue(LocalAiConversationPolicy.shouldAutoSend("解释一下单词", 456L, 123L))
    }
}
