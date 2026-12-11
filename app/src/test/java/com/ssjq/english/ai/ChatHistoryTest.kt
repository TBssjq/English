package com.ssjq.english.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 对话历史的增删与上下文裁剪 */
class ChatHistoryTest {

    @Test
    fun 追加消息会去掉首尾空白() {
        val result = ChatHistory.add(emptyList(), ChatRole.USER, "  hello  ")
        assertEquals(1, result.size)
        assertEquals("hello", result[0].text)
        assertEquals(ChatRole.USER, result[0].role)
    }

    @Test
    fun 空白内容不会进入历史() {
        val source = listOf(ChatMessage(ChatRole.USER, "hi"))
        assertEquals(source, ChatHistory.add(source, ChatRole.USER, "   "))
        assertEquals(source, ChatHistory.add(source, ChatRole.USER, ""))
    }

    @Test
    fun 生成占位是空的助手消息() {
        val result = ChatHistory.startAssistant(listOf(ChatMessage(ChatRole.USER, "hi")))
        assertEquals(2, result.size)
        assertEquals(ChatRole.ASSISTANT, result.last().role)
        assertEquals("", result.last().text)
    }

    @Test
    fun 增量文本追加到最后一条消息() {
        var messages = ChatHistory.startAssistant(listOf(ChatMessage(ChatRole.USER, "hi")))
        messages = ChatHistory.appendToLast(messages, "你")
        messages = ChatHistory.appendToLast(messages, "好")
        assertEquals("你好", messages.last().text)
        assertEquals("hi", messages.first().text)
    }

    @Test
    fun 追加增量不会改动前面的消息() {
        val source = listOf(
            ChatMessage(ChatRole.USER, "a"),
            ChatMessage(ChatRole.ASSISTANT, "b"),
        )
        val result = ChatHistory.appendToLast(source, "c")
        assertEquals("b", source.last().text)
        assertEquals("bc", result.last().text)
        assertEquals(2, result.size)
    }

    @Test
    fun 空列表追加增量原样返回() {
        assertEquals(emptyList<ChatMessage>(), ChatHistory.appendToLast(emptyList(), "x"))
        val source = listOf(ChatMessage(ChatRole.USER, "a"))
        assertEquals(source, ChatHistory.appendToLast(source, ""))
    }

    @Test
    fun 删除最后一条可丢弃占位() {
        val source = listOf(
            ChatMessage(ChatRole.USER, "a"),
            ChatMessage(ChatRole.ASSISTANT, ""),
        )
        val result = ChatHistory.dropLast(source)
        assertEquals(1, result.size)
        assertEquals(ChatRole.USER, result.last().role)
        assertEquals(emptyList<ChatMessage>(), ChatHistory.dropLast(emptyList()))
    }

    @Test
    fun 上下文只保留最近若干条非空消息() {
        val messages = buildList {
            add(ChatMessage(ChatRole.USER, "第一句"))
            add(ChatMessage(ChatRole.ASSISTANT, "第一条回复"))
            add(ChatMessage(ChatRole.USER, "第二句"))
            add(ChatMessage(ChatRole.ASSISTANT, ""))
            add(ChatMessage(ChatRole.USER, "第三句"))
        }
        val context = ChatHistory.contextFor(messages, systemPrompt = "", limit = 2)
        assertEquals(2, context.size)
        assertEquals("第二句", context[0].text)
        assertEquals("第三句", context[1].text)
    }

    @Test
    fun 系统提示放在最前面() {
        val messages = listOf(ChatMessage(ChatRole.USER, "你好"))
        val context = ChatHistory.contextFor(messages, systemPrompt = " 你是英语老师 ", limit = 8)
        assertEquals(2, context.size)
        assertEquals(ChatRole.SYSTEM, context.first().role)
        assertEquals("你是英语老师", context.first().text)
    }

    @Test
    fun 空白系统提示不写进上下文() {
        val messages = listOf(ChatMessage(ChatRole.USER, "你好"))
        val context = ChatHistory.contextFor(messages, systemPrompt = "   ", limit = 8)
        assertEquals(1, context.size)
        assertEquals(ChatRole.USER, context.first().role)
    }

    @Test
    fun 消息少于限制时全部保留() {
        val messages = listOf(
            ChatMessage(ChatRole.USER, "a"),
            ChatMessage(ChatRole.ASSISTANT, "b"),
        )
        val context = ChatHistory.contextFor(messages, systemPrompt = "", limit = 20)
        assertEquals(messages, context)
    }

    @Test
    fun 限制为零或负数时至少保留一条() {
        val messages = listOf(
            ChatMessage(ChatRole.USER, "a"),
            ChatMessage(ChatRole.ASSISTANT, "b"),
        )
        val context = ChatHistory.contextFor(messages, systemPrompt = "", limit = 0)
        assertEquals(1, context.size)
        assertEquals("b", context.first().text)
    }

    @Test
    fun 上下文裁剪不会碰到原列表() {
        val messages = listOf(
            ChatMessage(ChatRole.USER, "a"),
            ChatMessage(ChatRole.ASSISTANT, "b"),
            ChatMessage(ChatRole.USER, "c"),
        )
        val context = ChatHistory.contextFor(messages, systemPrompt = "s", limit = 1)
        assertEquals(3, messages.size)
        assertEquals(2, context.size)
        assertTrue(context.last().text == "c")
    }
}
