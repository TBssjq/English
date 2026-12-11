package com.ssjq.english.quiz

import com.ssjq.english.ai.embed.EmbeddedTipPolicy
import com.ssjq.english.data.SentenceItem
import com.ssjq.english.data.WordDetail

/**
 * 例句的筛选与清洗，全部是纯函数。
 *
 * 例句题考的是「听到的句子讲的是哪个词」，因此例句必须真的包含目标单词：
 * 词库里不含目标词的句子对这道题没有意义，直接排除，改由本地模型补一条。
 * 判定与清洗都不碰 Android API，单元测试可以固定行为。
 */
object SentenceProvider {

    /** 一条例句至少要有这么多字符，过短的片段读出来听不出完整意思 */
    private const val MIN_SENTENCE_CHARS = 8

    /** 词库例句：取第一条包含目标单词的句子 */
    fun librarySentence(word: WordDetail): SentenceItem? {
        val head = word.headWord.trim()
        if (head.isEmpty()) return null
        return word.sentences.firstOrNull { item ->
            val content = item.content?.trim().orEmpty()
            content.length >= MIN_SENTENCE_CHARS && containsWord(content, head)
        }
    }

    /**
     * 文本里是否以「独立单词」的形式出现目标词。
     *
     * 只用 contains 会把 concert 里的 cert 当成命中，题面与朗读内容对不上；
     * 这里要求命中位置两侧都不是字母。
     */
    fun containsWord(text: String, word: String): Boolean {
        val target = word.trim()
        if (target.isEmpty() || text.isEmpty()) return false
        val haystack = text.lowercase()
        val needle = target.lowercase()
        var index = haystack.indexOf(needle)
        while (index >= 0) {
            val before = index - 1
            val after = index + needle.length
            val headFree = before < 0 || !haystack[before].isLetter()
            val tailFree = after >= haystack.length || !haystack[after].isLetter()
            if (headFree && tailFree) return true
            index = haystack.indexOf(needle, index + 1)
        }
        return false
    }

    /** 候选文本能否当作例句：长度在范围内、含目标词、且不含中文 */
    fun isUsableSentence(text: String, headWord: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < MIN_SENTENCE_CHARS) return false
        // 超长句子读不完，会撞上朗读超时；截断又会留下半句话，直接判为不可用
        if (trimmed.length > EmbeddedTipPolicy.SENTENCE_MAX_CHARS) return false
        if (hasCjk(trimmed)) return false
        return containsWord(trimmed, headWord)
    }

    /**
     * 把模型输出清洗成一条可直接朗读的英文例句。
     *
     * 模型常把提示词解释一遍再给句子，所以按行挑选：取第一条满足例句条件的行，
     * 没有任何一行满足时返回空串，由调用方按「生成失败」处理。
     */
    fun sanitizeGenerated(raw: String, headWord: String): String {
        val withoutThinking = THINKING_BLOCK.replace(raw, " ")
        return withoutThinking
            .replace("```", " ")
            .lineSequence()
            .map { line -> line.trim().trimStart('-', '—', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '.', ')', ' ') }
            .map { line -> line.trim().trim('"', '\'', '“', '”', '‘', '’', '`', '*', '·', ' ') }
            .firstOrNull { line -> isUsableSentence(line, headWord) }
            .orEmpty()
    }

    /** 是否含中日韩字符：例句必须全英文，带中文的行是模型的解释而不是句子 */
    private fun hasCjk(text: String): Boolean = text.any { ch ->
        ch.code in 0x3000..0x303F ||
            ch.code in 0x3400..0x4DBF ||
            ch.code in 0x4E00..0x9FFF ||
            ch.code in 0xF900..0xFAFF ||
            ch.code in 0xFF00..0xFFEF
    }

    private val THINKING_BLOCK = Regex(
        "<\\s*(think|redacted_thinking)\\s*>.*?<\\s*/\\s*\\1\\s*>",
        RegexOption.DOT_MATCHES_ALL,
    )
}
