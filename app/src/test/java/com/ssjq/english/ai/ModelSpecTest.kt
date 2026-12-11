package com.ssjq.english.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 模型固定信息与展示文案 */
class ModelSpecTest {

    @Test
    fun 默认下载源指向魔搭且文件名一致() {
        assertTrue(ModelSource.DEFAULT_URL.endsWith(LocalModelSpec.FILE_NAME))
        assertTrue(ModelSource.DEFAULT_URL.startsWith("https://modelscope.cn/"))
        assertTrue(LocalModelSpec.FILE_NAME.endsWith(".gguf"))
    }

    @Test
    fun 未配置自定义源时回落到默认源() {
        assertEquals(ModelSource.DEFAULT_URL, ModelSource.resolve(""))
        assertEquals(ModelSource.DEFAULT_URL, ModelSource.resolve("   "))
        assertEquals(
            "https://cdn.example.com/models/Qwen3-1.7B-Q4_K_M.gguf",
            ModelSource.resolve("  https://cdn.example.com/models/Qwen3-1.7B-Q4_K_M.gguf  "),
        )
    }

    @Test
    fun 自定义源只接受带域名的完整地址() {
        val rejected = listOf(
            "http://",
            "ftp://cdn.example.com/a.gguf",
            "https://",
            "https:///a.gguf",
            "https://cdn.example.com/a b.gguf",
            "cdn.example.com/a.gguf",
        )
        rejected.forEach {
            assertThrows(IllegalArgumentException::class.java) { ModelSource.normalize(it) }
        }
        assertEquals(
            "https://oss.example.com:8443/a/b.gguf?sign=x",
            ModelSource.normalize("https://oss.example.com:8443/a/b.gguf?sign=x"),
        )
    }

    @Test
    fun 体积下限小于预期体积() {
        assertTrue(LocalModelSpec.MIN_PLAUSIBLE_BYTES < LocalModelSpec.EXPECTED_BYTES)
        assertTrue(LocalModelSpec.MIN_PLAUSIBLE_BYTES > 0L)
    }

    @Test
    fun 字节数按单位换算() {
        assertEquals("0 B", formatBytes(0L))
        assertEquals("0 B", formatBytes(-5L))
        assertEquals("512 B", formatBytes(512L))
        assertEquals("1.00 KiB", formatBytes(1024L))
        assertEquals("1.50 KiB", formatBytes(1536L))
        assertEquals("1.00 MiB", formatBytes(1024L * 1024L))
        assertEquals("1.03 GiB", formatBytes(LocalModelSpec.EXPECTED_BYTES))
    }

    @Test
    fun 速度为未知时给占位符() {
        assertEquals("—", formatSpeed(0L))
        assertEquals("—", formatSpeed(-1L))
        assertEquals("1.00 MiB/s", formatSpeed(1024L * 1024L))
    }

    @Test
    fun 状态默认为未下载() {
        val status = ModelStatus(ModelState.MISSING)
        assertEquals(0L, status.bytes)
        assertFalse(status.hasPartial)
    }

    @Test
    fun 有临时文件时标记可续传() {
        val status = ModelStatus(ModelState.MISSING, bytes = 0L, partialBytes = 1024L)
        assertTrue(status.hasPartial)
    }
}
