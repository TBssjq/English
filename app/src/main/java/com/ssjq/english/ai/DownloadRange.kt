package com.ssjq.english.ai

/** 响应中的区间信息。[total] 为 -1 表示服务器没有给出总长度（Content-Range 里的星号）。 */
data class ContentRange(val start: Long, val end: Long, val total: Long)

/**
 * 断点续传的区间计算与解析。
 *
 * 续传的正确性依赖服务器返回的区间与本地已有字节严格对齐：本地已有 N 字节，
 * 就必须要求服务器从第 N 字节开始返回。偏移对不上还继续追加写入，文件会变成错误的字节序列。
 */
object DownloadRange {

    /** 生成 Range 请求头的值；没有已下载字节时返回 null，表示请求整个文件。 */
    fun requestHeader(existingBytes: Long): String? =
        if (existingBytes <= 0L) null else "bytes=$existingBytes-"

    /**
     * 解析 Content-Range 响应头，格式为 `bytes <start>-<end>/<total>`。
     *
     * 总长度可能是星号，此时返回的 total 为 -1。格式不合规时返回 null，
     * 由调用方判定为下载失败。
     */
    fun parseContentRange(value: String?): ContentRange? {
        val text = value?.trim().orEmpty()
        if (!text.startsWith("bytes", ignoreCase = true)) return null
        val body = text.substring("bytes".length).trim()
        val slash = body.indexOf('/')
        if (slash <= 0 || slash == body.lastIndex) return null
        val rangePart = body.substring(0, slash).trim()
        val totalPart = body.substring(slash + 1).trim()
        val dash = rangePart.indexOf('-')
        if (dash <= 0 || dash == rangePart.lastIndex) return null
        val start = rangePart.substring(0, dash).trim().toLongOrNull() ?: return null
        val end = rangePart.substring(dash + 1).trim().toLongOrNull() ?: return null
        val total = if (totalPart == "*") -1L else (totalPart.toLongOrNull() ?: return null)
        if (start < 0L || end < start) return null
        return ContentRange(start = start, end = end, total = total)
    }
}

/** 一次下载进度采样。[totalBytes] 小于等于 0 表示服务器没有给出总长度。 */
data class DownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long = 0L,
) {
    /** 0f~1f 的完成比例，总长度未知时为 0f */
    val fraction: Float
        get() {
            if (totalBytes <= 0L) return 0f
            return (downloadedBytes.toDouble() / totalBytes.toDouble()).coerceIn(0.0, 1.0).toFloat()
        }

    /** 百分比整数，用于文案 */
    val percent: Int get() = (fraction * 100f).toInt()

    val totalKnown: Boolean get() = totalBytes > 0L
}

/**
 * 以滑动时间窗计算下载速度。
 *
 * 逐块回调的瞬时速度抖动很大，界面上的数字会来回跳；
 * 取窗口内首尾两个采样点计算，读数稳定且能反映最近的实际速率。
 */
class DownloadSpeedMeter(private val windowMillis: Long = 2000L) {

    private data class Sample(val atMillis: Long, val bytes: Long)

    private val samples = ArrayDeque<Sample>()

    /** 记录一次采样并返回最近窗口内的每秒字节数 */
    fun sample(downloadedBytes: Long, nowMillis: Long): Long {
        while (samples.isNotEmpty() && nowMillis - samples.first().atMillis > windowMillis) {
            samples.removeFirst()
        }
        samples.addLast(Sample(nowMillis, downloadedBytes))
        val first = samples.first()
        val elapsed = nowMillis - first.atMillis
        if (elapsed <= 0L) return 0L
        val delta = downloadedBytes - first.bytes
        if (delta <= 0L) return 0L
        return delta * 1000L / elapsed
    }

    fun reset() {
        samples.clear()
    }
}
