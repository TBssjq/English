package com.ssjq.english.ai.embed

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 嵌入式提示的纯函数规则：缓存键、日期标记、文案清洗与各类上限。
 *
 * 这里不碰 Android API，便于用单元测试固定行为：
 * 键必须稳定（否则重复推理），日期必须按本地时区跨天失效（否则每日一句不会刷新）。
 */
object EmbeddedTipPolicy {

    /** 就地提问的回答上限 */
    const val ANSWER_MAX_CHARS = 600

    /** 生成结果短于这个长度视为无效，不写缓存也不展示 */
    const val MIN_USABLE_CHARS = 4

    /** 首页每日一句的字数上限：一句话就该在一行半内说完 */
    const val HOME_MAX_CHARS = 48

    /** 单词详情提示的字数上限：助记与易混词两部分 */
    const val WORD_MAX_CHARS = 200

    /** 答错辨析的字数上限：一句话，不拖慢判题节奏 */
    const val WRONG_MAX_CHARS = 60

    /** 短语用法提示的字数上限：只讲一个搭配，两行内说完 */
    const val PHRASE_MAX_CHARS = 110

    /** 出题建议的字数上限：一句话点明练哪种题型 */
    const val PLAN_MAX_CHARS = 48

    /** 结果页复盘的字数上限：一句话说清下一步 */
    const val SUMMARY_MAX_CHARS = 60

    /** 例句的字数上限：朗读句子的长度，超出会被截断成半句话 */
    const val SENTENCE_MAX_CHARS = 160

    /** 单轮提示最多生成的 token 数，越少越快 */
    const val HOME_MAX_TOKENS = 64
    const val WORD_MAX_TOKENS = 192
    const val WRONG_MAX_TOKENS = 64
    const val PHRASE_MAX_TOKENS = 128
    const val PLAN_MAX_TOKENS = 64
    const val SUMMARY_MAX_TOKENS = 64
    const val SENTENCE_MAX_TOKENS = 96

    /** 就地提问允许更长的回答 */
    const val ASK_MAX_TOKENS = 256

    /** 各类提示的超时：到点即放弃，界面回退到静态文案 */
    const val HOME_TIMEOUT_MILLIS = 40_000L
    const val WORD_TIMEOUT_MILLIS = 60_000L
    const val WRONG_TIMEOUT_MILLIS = 35_000L
    const val PHRASE_TIMEOUT_MILLIS = 50_000L
    const val PLAN_TIMEOUT_MILLIS = 40_000L
    const val SUMMARY_TIMEOUT_MILLIS = 40_000L
    const val ASK_TIMEOUT_MILLIS = 120_000L

    /** 例句生成的超时：出题节奏快，等太久不如直接让用户跳过 */
    const val SENTENCE_TIMEOUT_MILLIS = 45_000L

    /** 连续这么久没有推理请求就释放引擎，把内存还给系统 */
    const val IDLE_RELEASE_MILLIS = 120_000L

    /** 缓存条数上限，超出按生成时间淘汰最旧的条目 */
    const val MAX_CACHE_ENTRIES = 400

    /** 缓存键前缀，便于整体清理 */
    private const val KEY_PREFIX = "embed"

    /** 生成结果的当天标记，格式 yyyy-MM-dd，按设备时区取值 */
    fun dayStamp(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val date: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return date.toString()
    }

    /**
     * 待复习数量与错题数量的档位：0、1 到 5、6 到 20、20 以上。
     *
     * 数量每变一个就在键里换一个值，等于每背一个单词都要重新推理；
     * 压成档位后，只有跨档才重新生成，同档内的变化不打断已缓存的提示。
     */
    fun countBucket(count: Int): String = when {
        count <= 0 -> "0"
        count <= 5 -> "1-5"
        count <= 20 -> "6-20"
        else -> "20+"
    }

    /** 今日剩余目标的档位：0、1 到 5、5 以上，目标细化到个位数没有意义 */
    fun goalBucket(remaining: Int): String = when {
        remaining <= 0 -> "0"
        remaining <= 5 -> "1-5"
        else -> "5+"
    }

    /**
     * 首页每日一句的键：词库 + 当天日期 + 三个指标档位。
     *
     * 同一天同一词库，只要待复习、错题、剩余目标都留在同一档，就复用已生成的提示；
     * 跨天或跨档才重新生成。
     */
    fun homeKey(
        dbName: String,
        day: String,
        dueCount: Int,
        wrongCount: Int,
        remainingWords: Int,
    ): String = "$KEY_PREFIX|home|${normalizeKeyPart(dbName)}|$day|" +
        "${countBucket(dueCount)}|${countBucket(wrongCount)}|${goalBucket(remainingWords)}"

    /** 单词详情的键：词库 + 单词，长期有效 */
    fun wordKey(dbName: String, wordId: String): String =
        "$KEY_PREFIX|word|${normalizeKeyPart(dbName)}|${normalizeKeyPart(wordId)}"

    /** 答错辨析的键：词库 + 单词 + 正确答案，同一题只生成一次 */
    fun wrongKey(dbName: String, wordId: String, correctAnswer: String): String =
        "$KEY_PREFIX|wrong|${normalizeKeyPart(dbName)}|${normalizeKeyPart(wordId)}|" +
            normalizeKeyPart(correctAnswer)

    /** 短语用法提示的键：词库 + 单词，与助记分开缓存 */
    fun phraseKey(dbName: String, wordId: String): String =
        "$KEY_PREFIX|phrase|${normalizeKeyPart(dbName)}|${normalizeKeyPart(wordId)}"

    /** 出题建议的键：词库 + 当天日期，每天每个词库只生成一次 */
    fun quizPlanKey(dbName: String, day: String): String =
        "$KEY_PREFIX|plan|${normalizeKeyPart(dbName)}|$day"

    /** 结果页复盘的键：词库 + 当天 + 题量，同一天同题量不重复推理 */
    fun sessionKey(dbName: String, day: String, total: Int): String =
        "$KEY_PREFIX|summary|${normalizeKeyPart(dbName)}|$day|$total"

    /** 例句的键：词库 + 单词，长期有效，同一个词只生成一次 */
    fun sentenceKey(dbName: String, wordId: String): String =
        "$KEY_PREFIX|sentence|${normalizeKeyPart(dbName)}|${normalizeKeyPart(wordId)}"

    /** 键里不允许出现分隔符，避免不同词库的键撞在一起 */
    private fun normalizeKeyPart(raw: String): String =
        raw.trim().replace('|', '/').replace('\n', ' ')

    /** 按种类给出字数上限 */
    fun maxChars(kind: EmbeddedTipKind): Int = when (kind) {
        EmbeddedTipKind.HOME_DAILY -> HOME_MAX_CHARS
        EmbeddedTipKind.WORD_DETAIL -> WORD_MAX_CHARS
        EmbeddedTipKind.WRONG_ANSWER -> WRONG_MAX_CHARS
        EmbeddedTipKind.PHRASE_DETAIL -> PHRASE_MAX_CHARS
        EmbeddedTipKind.QUIZ_PLAN -> PLAN_MAX_CHARS
        EmbeddedTipKind.SESSION_SUMMARY -> SUMMARY_MAX_CHARS
        EmbeddedTipKind.SENTENCE_GEN -> SENTENCE_MAX_CHARS
    }

    /** 按种类给出 token 上限 */
    fun maxTokens(kind: EmbeddedTipKind): Int = when (kind) {
        EmbeddedTipKind.HOME_DAILY -> HOME_MAX_TOKENS
        EmbeddedTipKind.WORD_DETAIL -> WORD_MAX_TOKENS
        EmbeddedTipKind.WRONG_ANSWER -> WRONG_MAX_TOKENS
        EmbeddedTipKind.PHRASE_DETAIL -> PHRASE_MAX_TOKENS
        EmbeddedTipKind.QUIZ_PLAN -> PLAN_MAX_TOKENS
        EmbeddedTipKind.SESSION_SUMMARY -> SUMMARY_MAX_TOKENS
        EmbeddedTipKind.SENTENCE_GEN -> SENTENCE_MAX_TOKENS
    }

    /** 按种类给出超时时间 */
    fun timeoutMillis(kind: EmbeddedTipKind): Long = when (kind) {
        EmbeddedTipKind.HOME_DAILY -> HOME_TIMEOUT_MILLIS
        EmbeddedTipKind.WORD_DETAIL -> WORD_TIMEOUT_MILLIS
        EmbeddedTipKind.WRONG_ANSWER -> WRONG_TIMEOUT_MILLIS
        EmbeddedTipKind.PHRASE_DETAIL -> PHRASE_TIMEOUT_MILLIS
        EmbeddedTipKind.QUIZ_PLAN -> PLAN_TIMEOUT_MILLIS
        EmbeddedTipKind.SESSION_SUMMARY -> SUMMARY_TIMEOUT_MILLIS
        EmbeddedTipKind.SENTENCE_GEN -> SENTENCE_TIMEOUT_MILLIS
    }

    private val THINKING_BLOCK = Regex("<\\s*(think|redacted_thinking)\\s*>.*?<\\s*/\\s*\\1\\s*>", RegexOption.DOT_MATCHES_ALL)

    /** 问题回答保留换行，只去掉思考块与首尾空白 */
    fun stripThinking(raw: String): String =
        THINKING_BLOCK.replace(raw, " ").replace(Regex("\\n{3,}"), "\n\n").trim()

    /** 问答回答的长度上限，超过按段落边界截断 */
    fun sanitizeAnswer(raw: String, maxChars: Int = ANSWER_MAX_CHARS): String {
        val text = stripThinking(raw).replace("```", " ")
        if (text.length <= maxChars) return text
        val window = text.substring(0, maxChars)
        val lastBreak = window.lastIndexOfAny(charArrayOf('。', '！', '？', '\n'))
        val cut = if (lastBreak >= MIN_USABLE_CHARS) window.substring(0, lastBreak + 1) else window
        return cut.trim()
    }

    /** 模型偶尔会把提示词原样抄回来，去掉这些开场标签 */
    private val LEADING_LABELS = listOf(
        "每日一句", "提示", "建议", "回答", "辨析", "助记", "答案", "一句话辨析", "小提示",
    )

    /**
     * 把模型输出清洗成一行可直接上屏的文案。
     *
     * 去掉思考块、代码围栏、Markdown 标记、项目符号与多余空行，
     * 再截到 [maxChars]：优先在句末标点处截断，避免半句话。
     */
    fun sanitize(raw: String, maxChars: Int): String {
        var text = THINKING_BLOCK.replace(raw, " ")
        text = text.replace("```", " ")
        text = text.replace(Regex("[*_`#>]+"), "")
        text = text.replace(Regex("^\\s*[-•·]\\s*", RegexOption.MULTILINE), "")
        text = text.replace(Regex("\\s+"), " ").trim()
        text = text.trim('"', '\'', '“', '”', '‘', '’', '「', '」')
        text = stripLeadingLabel(text)
        text = text.trim()
        if (text.isEmpty()) return ""
        if (text.length <= maxChars) return text
        return cutAtSentence(text, maxChars)
    }

    /** 单词提示是「助记 + 易混」两行，清洗后补回换行，卡片里更好读 */
    fun splitWordTip(text: String): String =
        text.replace("易混：", "\n易混：").replace(Regex("\n{2,}"), "\n").trim()

    /** 回答清洗后按种类决定是否保留换行 */
    fun sanitizeFor(kind: EmbeddedTipKind, raw: String): String {
        val cleaned = sanitize(raw, maxChars(kind))
        return if (kind == EmbeddedTipKind.WORD_DETAIL) splitWordTip(cleaned) else cleaned
    }

    /** 去掉开头的「提示：」「每日一句：」这类标签，卡片自己已经有标题 */
    private fun stripLeadingLabel(text: String): String {
        for (label in LEADING_LABELS) {
            val prefixes = listOf("$label：", "$label:")
            for (prefix in prefixes) {
                if (text.startsWith(prefix)) {
                    val rest = text.removePrefix(prefix).trim()
                    if (rest.length >= MIN_USABLE_CHARS) return rest
                }
            }
        }
        return text
    }

    /** 在 maxChars 内找最后一个句末标点；找不到就硬截 */
    private fun cutAtSentence(text: String, maxChars: Int): String {
        val window = text.substring(0, maxChars)
        val lastStop = window.indexOfLast { it in "。！？!?；;" }
        val cut = if (lastStop >= MIN_USABLE_CHARS) window.substring(0, lastStop + 1) else window
        return cut.trim().trimEnd('，', ',', '、', '：', ':', ' ')
    }

    /** 清洗后的文本是否值得展示与缓存 */
    fun isUsable(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < MIN_USABLE_CHARS) return false
        // 全是标点或分隔符的输出没有信息量
        return trimmed.any { it.isLetterOrDigit() }
    }

    /**
     * 缓存淘汰：按生成时间保留最新的 [maxEntries] 条。
     *
     * 输入输出都用不可变列表，调用方（含单元测试）不必关心内部容器实现。
     */
    fun prune(entries: List<EmbeddedTipEntry>, maxEntries: Int = MAX_CACHE_ENTRIES): List<EmbeddedTipEntry> {
        if (maxEntries <= 0) return emptyList()
        if (entries.size <= maxEntries) return entries
        return entries.sortedByDescending { it.createdAt }.take(maxEntries)
    }
}
