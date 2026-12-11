package com.ssjq.english.quiz

/**
 * 例句生成链路的前置门禁，全部是纯函数。
 *
 * `QuizState.ensureSentence()` 依赖 Android Context、提示缓存与本地模型，
 * 在 JVM 单测里跑不起来；这里把其中两块纯判定抽出来：
 * ①这一题这一轮该不该发起请求；②缓存与模型输出能不能直接上屏。
 * 抽出来后行为可以固定：同一题同一轮只请求一次、失败后不自动重试、
 * 用户手动重试能再次发起、缓存里的脏数据要丢掉重新生成。
 */
object SentenceGate {

    /** 门禁结论：跳过本题，或进入「先查缓存、未命中再生成」流程 */
    enum class Decision { SKIP, LOOK_UP_CACHE }

    /**
     * 请求去重键：一轮种子 + 题号 + 单词。
     *
     * 同一轮里同一题只允许发起一次，切题或换一轮都会换键；
     * 手动重试靠清空已记录的键来放行，而不是改这个键的算法。
     */
    fun requestKey(seed: Long, index: Int, wordId: String): String = "$seed#$index#$wordId"

    /**
     * 当前题是否需要去找例句。
     *
     * @param isSentenceMode 当前题型是不是例句听力
     * @param sentence 已有的例句（词库例句或上一轮生成结果）
     * @param failed 上一次生成是否已失败：失败后停在界面上等用户点重试，不自动重发
     * @param lastRequestKey 上一次已发起的请求键，手动重试时会被清空
     * @param requestKey 本次请求键
     */
    fun decide(
        isSentenceMode: Boolean,
        sentence: String?,
        failed: Boolean,
        lastRequestKey: String?,
        requestKey: String,
    ): Decision {
        if (!isSentenceMode) return Decision.SKIP
        if (!sentence.isNullOrBlank()) return Decision.SKIP
        if (failed) return Decision.SKIP
        if (lastRequestKey == requestKey) return Decision.SKIP
        return Decision.LOOK_UP_CACHE
    }

    /** 缓存里的例句能否直接上屏：仍要满足例句条件，旧的坏数据丢掉重新生成 */
    fun cachedOrNull(cachedText: String?, headWord: String): String? =
        cachedText?.takeIf { SentenceProvider.isUsableSentence(it, headWord) }

    /** 模型输出清洗成可朗读的例句；返回空串表示这次生成不可用，交给失败分支 */
    fun generatedOrEmpty(raw: String?, headWord: String): String =
        raw?.let { SentenceProvider.sanitizeGenerated(it, headWord) }.orEmpty()
}
