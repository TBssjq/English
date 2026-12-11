package com.ssjq.english.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** GGUF 魔数校验：只有开头四个字节完全匹配才算真实权重 */
class GgufHeaderTest {

    @Test
    fun 魔数是四个字节的GGUF字面量() {
        val magic = GgufHeader.magic()
        assertEquals(4, magic.size)
        assertEquals("GGUF", String(magic, Charsets.US_ASCII))
    }

    @Test
    fun 头部匹配时返回真() {
        val bytes = byteArrayOf(0x47, 0x47, 0x55, 0x46, 0x03, 0x00, 0x00, 0x00)
        assertTrue(GgufHeader.matches(bytes))
    }

    @Test
    fun 只有魔数没有后续内容也算匹配() {
        assertTrue(GgufHeader.matches(GgufHeader.magic()))
    }

    @Test
    fun 字节不足四个时返回假() {
        assertFalse(GgufHeader.matches(ByteArray(0)))
        assertFalse(GgufHeader.matches(byteArrayOf(0x47, 0x47, 0x55)))
    }

    @Test
    fun 首字节不同时返回假() {
        val bytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        assertFalse(GgufHeader.matches(bytes))
    }

    @Test
    fun 末字节不同时返回假() {
        val bytes = byteArrayOf(0x47, 0x47, 0x55, 0x00)
        assertFalse(GgufHeader.matches(bytes))
    }

    @Test
    fun 魔数只看开头不看结尾() {
        val bytes = ByteArray(64)
        bytes[0] = 0x47
        bytes[1] = 0x47
        bytes[2] = 0x55
        bytes[3] = 0x46
        bytes[63] = 0x00
        assertTrue(GgufHeader.matches(bytes))
    }
}
