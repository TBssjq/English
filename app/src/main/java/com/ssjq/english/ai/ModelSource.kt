package com.ssjq.english.ai

/**
 * 模型权重的下载源。
 *
 * 默认地址是魔搭 ModelScope 的公开直链，国内下载稳定；用户可以在本地 AI 页面把它换成
 * 自己对象存储或 CDN 上的同一份 GGUF 文件。换源只影响后续下载，已经下载完成的权重不受影响。
 */
object ModelSource {

    /**
     * 默认下载地址。
     *
     * ModelScope 把这个地址重定向到国内 CDN 上的对象存储，落地的响应带 206 与完整总长度，
     * [DownloadRange] 的断点续传依赖这一点。
     */
    const val DEFAULT_URL =
        "https://modelscope.cn/models/unsloth/Qwen3-1.7B-GGUF/resolve/master/Qwen3-1.7B-Q4_K_M.gguf"

    private const val MAX_URL_LENGTH = 2048

    private val SUPPORTED_SCHEMES = listOf("https://", "http://")

    /**
     * 校验并规整用户填写的地址。
     *
     * 空串表示沿用默认源。协议不对、带空白字符或缺少域名时抛出异常，
     * 界面把异常消息原样显示在输入框下方，让用户当场改正。
     */
    fun normalize(customUrl: String): String {
        val text = customUrl.trim()
        if (text.isEmpty()) return ""
        if (text.length > MAX_URL_LENGTH) {
            throw IllegalArgumentException("下载地址过长，请控制在 $MAX_URL_LENGTH 个字符以内")
        }
        val lower = text.lowercase()
        if (SUPPORTED_SCHEMES.none { lower.startsWith(it) }) {
            throw IllegalArgumentException("下载地址必须以 http:// 或 https:// 开头")
        }
        if (text.any { it.isWhitespace() }) {
            throw IllegalArgumentException("下载地址不能包含空格或换行")
        }
        if (hostOf(text).isEmpty()) {
            throw IllegalArgumentException("下载地址缺少域名部分")
        }
        return text
    }

    /** 实际使用的下载地址：自定义地址为空时回落到默认源 */
    fun resolve(customUrl: String): String = normalize(customUrl).ifEmpty { DEFAULT_URL }

    /** 下载源的展示名称：默认源写出平台名，自定义源只写域名 */
    fun describe(url: String): String {
        val text = url.trim()
        if (text.isEmpty() || text == DEFAULT_URL) return "魔搭 ModelScope 直链"
        val host = hostOf(text)
        return host.ifEmpty { text }
    }

    private fun hostOf(url: String): String =
        url.substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .lowercase()
}
