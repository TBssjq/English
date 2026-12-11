package com.ssjq.english.ai

import java.util.Locale

/**
 * 本地模型的固定信息。
 *
 * 文件名、下载地址与体积约束集中在这里，下载逻辑与界面展示共用同一份定义。
 */
object LocalModelSpec {

    /** 应用私有目录下的模型子目录名 */
    const val DIRECTORY = "models"

    /** 权重文件名，保存在 filesDir/models 下，不进入 APK */
    const val FILE_NAME = "Qwen3-1.7B-Q4_K_M.gguf"

    const val DISPLAY_NAME = "Qwen3-1.7B"

    const val QUANTIZATION = "Q4_K_M"

    /**
     * 官方权重的字节数，用于在界面上给出体积预期。
     *
     * 数值取自 ModelScope 上该文件的记录大小，与默认下载源返回的 Content-Range 总长度一致。
     */
    const val EXPECTED_BYTES = 1_107_409_472L

    /**
     * 可以认定为完整权重的最小体积。
     *
     * 传输中断留下的残缺文件同样带 GGUF 魔数，只有体积检查能把它和真实权重区分开。
     */
    const val MIN_PLAUSIBLE_BYTES = 200L * 1024L * 1024L
}

/** 模型文件状态 */
enum class ModelState {
    /** 既没有模型文件，也没有未完成的下载 */
    MISSING,

    /** 存在文件但不是完整的 GGUF 权重 */
    INVALID,

    /** 完整的 GGUF 权重，可以直接加载 */
    READY,
}

/**
 * 一次状态查询的结果。
 *
 * [partialBytes] 是未完成下载留下的临时文件体积，界面据此提示从该位置续传。
 */
data class ModelStatus(
    val state: ModelState,
    val bytes: Long = 0L,
    val partialBytes: Long = 0L,
) {
    val hasPartial: Boolean get() = partialBytes > 0L
}

/** 字节数的可读形式：权重体积用 GiB/MiB，传输速度用 MiB/s。 */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = listOf("B", "KiB", "MiB", "GiB", "TiB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    if (index == 0) return "$bytes B"
    return String.format(Locale.US, "%.2f %s", value, units[index])
}

/** 传输速度的可读形式 */
fun formatSpeed(bytesPerSecond: Long): String =
    if (bytesPerSecond <= 0L) "—" else "${formatBytes(bytesPerSecond)}/s"
