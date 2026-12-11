package com.ssjq.english.ai

import java.io.File
import java.io.FileInputStream

/**
 * GGUF 文件头校验。
 *
 * GGUF 权重的前四个字节固定为 ASCII 字面量 GGUF。传输被中断、被跳转到错误页面、
 * 或者磁盘上残留的是别的文件时，开头都不会是这个标记。
 */
object GgufHeader {

    /** 魔数长度 */
    const val MAGIC_LENGTH = 4

    /** 期望的魔数字节：G G U F */
    fun magic(): ByteArray = byteArrayOf(0x47, 0x47, 0x55, 0x46)

    /** 判断字节序列的开头是否为 GGUF 魔数 */
    fun matches(bytes: ByteArray): Boolean {
        val expected = magic()
        if (bytes.size < MAGIC_LENGTH) return false
        for (index in expected.indices) {
            if (bytes[index] != expected[index]) return false
        }
        return true
    }

    /** 读取文件开头的魔数字节。文件不存在时由 [FileInputStream] 抛出异常。 */
    fun readFrom(file: File): ByteArray {
        val buffer = ByteArray(MAGIC_LENGTH)
        FileInputStream(file).use { input ->
            var read = 0
            while (read < MAGIC_LENGTH) {
                val count = input.read(buffer, read, MAGIC_LENGTH - read)
                if (count <= 0) break
                read += count
            }
            return if (read == MAGIC_LENGTH) buffer else buffer.copyOf(read)
        }
    }
}
