package com.ssjq.english.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 断点续传的区间计算与响应头解析 */
class DownloadRangeTest {

    @Test
    fun 没有已下载字节时不发Range头() {
        assertNull(DownloadRange.requestHeader(0L))
        assertNull(DownloadRange.requestHeader(-1L))
    }

    @Test
    fun 有已下载字节时从该位置续传() {
        assertEquals("bytes=1024-", DownloadRange.requestHeader(1024L))
    }

    @Test
    fun 解析标准区间() {
        val range = DownloadRange.parseContentRange("bytes 1024-2047/4096")
        assertEquals(1024L, range?.start)
        assertEquals(2047L, range?.end)
        assertEquals(4096L, range?.total)
    }

    @Test
    fun 总长度是星号时记为未知() {
        val range = DownloadRange.parseContentRange("bytes 0-99/*")
        assertEquals(0L, range?.start)
        assertEquals(99L, range?.end)
        assertEquals(-1L, range?.total)
    }

    @Test
    fun 大小写与多余空格不影响解析() {
        val range = DownloadRange.parseContentRange("  Bytes   10-19 / 100 ")
        assertEquals(10L, range?.start)
        assertEquals(19L, range?.end)
        assertEquals(100L, range?.total)
    }

    @Test
    fun 非法区间返回空() {
        assertNull(DownloadRange.parseContentRange(null))
        assertNull(DownloadRange.parseContentRange(""))
        assertNull(DownloadRange.parseContentRange("items 0-10/100"))
        assertNull(DownloadRange.parseContentRange("bytes 10/100"))
        assertNull(DownloadRange.parseContentRange("bytes 10-5/100"))
        assertNull(DownloadRange.parseContentRange("bytes -1-5/100"))
        assertNull(DownloadRange.parseContentRange("bytes 0-99/abc"))
    }

    @Test
    fun 进度比例按总长度计算并收敛到区间内() {
        assertEquals(0.5f, DownloadProgress(512L, 1024L).fraction, 0.0001f)
        assertEquals(50, DownloadProgress(512L, 1024L).percent)
        assertEquals(1f, DownloadProgress(2048L, 1024L).fraction, 0.0001f)
        assertEquals(0f, DownloadProgress(10L, 0L).fraction, 0.0001f)
        assertFalse(DownloadProgress(10L, 0L).totalKnown)
        assertTrue(DownloadProgress(10L, 100L).totalKnown)
    }

    @Test
    fun 速度取窗口内首尾采样() {
        val meter = DownloadSpeedMeter()
        assertEquals(0L, meter.sample(0L, 0L))
        // 一秒钟写入 1000 字节
        assertEquals(1000L, meter.sample(1000L, 1000L))
        // 再过一秒又写 1000 字节，窗口内速率保持约 1000 每秒
        assertEquals(1000L, meter.sample(2000L, 2000L))
    }

    @Test
    fun 超出窗口的旧采样会被丢弃() {
        val meter = DownloadSpeedMeter()
        meter.sample(0L, 0L)
        meter.sample(100L, 1000L)
        // 5 秒之后的第一笔采样：旧记录都在窗口外，只保留最新一笔，速率无法计算
        assertEquals(0L, meter.sample(500L, 6000L))
        assertEquals(200L, meter.sample(700L, 7000L))
    }

    @Test
    fun 重置后重新开始计算() {
        val meter = DownloadSpeedMeter()
        meter.sample(0L, 0L)
        meter.sample(1000L, 1000L)
        meter.reset()
        assertEquals(0L, meter.sample(2000L, 2000L))
    }
}
