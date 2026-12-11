package com.ssjq.english.ai

/**
 * 原生推理层回传增量文本的接收器。
 *
 * 方法由 JNI 直接调用，传入的是已经按 UTF-8 完整字符切分好的字节，
 * Kotlin 侧只做一次解码即可，不会出现半个汉字。
 */
interface NativeTokenSink {

    /** 接收一段增量文本的 UTF-8 字节 */
    fun onBytes(bytes: ByteArray)
}
