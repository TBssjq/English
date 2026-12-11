package com.ssjq.english.ai

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/** 模型下载中的失败，消息直接展示给用户 */
class ModelDownloadException(message: String) : Exception(message)

/**
 * 模型文件的存放与状态查询。
 *
 * 权重保存在应用私有目录 filesDir/models 下，卸载应用即随之清除，
 * 不需要存储权限，也不会进入相册或下载目录。
 */
object LocalModelStore {

    fun modelsDir(context: Context): File = File(context.filesDir, LocalModelSpec.DIRECTORY)

    fun modelFile(context: Context): File = File(modelsDir(context), LocalModelSpec.FILE_NAME)

    /** 下载中的临时文件：与正式文件同目录同分区，完成后直接改名，不需要再复制一份 */
    fun partialFile(context: Context): File =
        File(modelsDir(context), LocalModelSpec.FILE_NAME + ".part")

    /** 查询当前模型状态，包含未完成下载已经积累的字节数 */
    fun status(context: Context): ModelStatus {
        val model = modelFile(context)
        val partial = partialFile(context)
        val partialBytes = if (partial.isFile) partial.length() else 0L
        if (!model.isFile) return ModelStatus(ModelState.MISSING, 0L, partialBytes)
        val bytes = model.length()
        val valid = bytes >= LocalModelSpec.MIN_PLAUSIBLE_BYTES && GgufHeader.matches(GgufHeader.readFrom(model))
        return ModelStatus(if (valid) ModelState.READY else ModelState.INVALID, bytes, partialBytes)
    }

    /** 删除权重与未完成的临时文件，返回是否已经不剩文件 */
    fun delete(context: Context): Boolean {
        val model = modelFile(context)
        val partial = partialFile(context)
        if (model.isFile && !model.delete()) return false
        if (partial.isFile && !partial.delete()) return false
        return !model.exists() && !partial.exists()
    }

    /**
     * 只清掉未完成的临时文件，保留已经就绪的权重。
     *
     * 更换下载源后，旧的临时文件来自另一台服务器上的文件，续传位置对不上，
     * 只能从头开始，所以在换源时把残留的临时文件清掉。
     */
    fun discardPartial(context: Context): Boolean {
        val partial = partialFile(context)
        if (!partial.isFile) return true
        return partial.delete()
    }
}

/**
 * 模型下载：流式写入临时文件，协程被取消后保留已下载部分，下次从断点继续。
 *
 * 进度回调在 IO 线程触发，界面侧只把最新值写入状态。
 */
class ModelDownloader(
    private val context: Context,
    downloadUrl: String = ModelSource.DEFAULT_URL,
) {

    /** 实际请求的地址：用户没有配置自定义源时使用魔搭直链 */
    private val url: String = ModelSource.resolve(downloadUrl)

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** 完成一次完整下载，返回最终文件的字节数 */
    suspend fun download(onProgress: (DownloadProgress) -> Unit): Long = withContext(Dispatchers.IO) {
        val dir = LocalModelStore.modelsDir(context)
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw ModelDownloadException("无法创建模型目录：${dir.absolutePath}")
        }
        val partial = LocalModelStore.partialFile(context)
        val existing = if (partial.isFile) partial.length() else 0L

        val request = Request.Builder()
            .url(url)
            // 压缩后的响应体与 Range 偏移不兼容，必须要求服务器返回原始字节
            .header("Accept-Encoding", "identity")
            .apply { DownloadRange.requestHeader(existing)?.let { header("Range", it) } }
            .get()
            .build()

        var totalBytes = -1L
        client.newCall(request).execute().use { response ->
            val body = response.body ?: throw ModelDownloadException("服务器没有返回文件内容")
            val startAt: Long
            when (response.code) {
                206 -> {
                    val range = DownloadRange.parseContentRange(response.header("Content-Range"))
                        ?: throw ModelDownloadException("服务器返回的续传区间无法解析")
                    if (range.start != existing) {
                        throw ModelDownloadException(
                            "续传位置不匹配：本地已有 $existing 字节，服务器从 ${range.start} 字节开始返回",
                        )
                    }
                    startAt = existing
                    totalBytes = range.total
                }

                200 -> {
                    // 服务器忽略了 Range 请求头，只能从头写一遍
                    startAt = 0L
                    totalBytes = body.contentLength()
                }

                416 -> {
                    partial.delete()
                    throw ModelDownloadException("本地临时文件与服务器文件长度不一致，已清理临时文件，请重新下载")
                }

                else -> throw ModelDownloadException(
                    "下载失败：HTTP ${response.code}（来源 ${ModelSource.describe(url)}）",
                )
            }

            RandomAccessFile(partial, "rw").use { file ->
                file.setLength(startAt)
                file.seek(startAt)
                val input = body.byteStream()
                val buffer = ByteArray(BUFFER_BYTES)
                val meter = DownloadSpeedMeter()
                var downloaded = startAt
                var lastEmitAt = SystemClock.elapsedRealtime()
                onProgress(DownloadProgress(downloaded, totalBytes))
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    file.write(buffer, 0, read)
                    downloaded += read
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastEmitAt >= PROGRESS_INTERVAL_MILLIS) {
                        lastEmitAt = now
                        onProgress(
                            DownloadProgress(downloaded, totalBytes, meter.sample(downloaded, now)),
                        )
                    }
                }
                onProgress(DownloadProgress(downloaded, totalBytes))
            }
        }

        val finalBytes = partial.length()
        if (totalBytes > 0L && finalBytes != totalBytes) {
            throw ModelDownloadException("下载不完整：已写入 $finalBytes 字节，服务器文件为 $totalBytes 字节")
        }
        if (finalBytes < LocalModelSpec.MIN_PLAUSIBLE_BYTES) {
            throw ModelDownloadException("下载内容体积异常：$finalBytes 字节")
        }
        if (!GgufHeader.matches(GgufHeader.readFrom(partial))) {
            throw ModelDownloadException("下载内容不是 GGUF 权重文件，请检查下载地址")
        }

        val target = LocalModelStore.modelFile(context)
        if (target.isFile && !target.delete()) {
            throw ModelDownloadException("无法覆盖已有模型文件：${target.absolutePath}")
        }
        if (!partial.renameTo(target)) {
            throw ModelDownloadException("无法把临时文件改名为模型文件：${target.absolutePath}")
        }
        finalBytes
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
        const val PROGRESS_INTERVAL_MILLIS = 120L
    }
}
