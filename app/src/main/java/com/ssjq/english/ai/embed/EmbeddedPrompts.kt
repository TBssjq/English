package com.ssjq.english.ai.embed

import com.ssjq.english.ai.ChatMessage
import com.ssjq.english.ai.ChatRole
import com.ssjq.english.data.WordDetail

/**
 * 嵌入式提示的提示词构造。
 *
 * 面向 1.7B 的小模型，指令必须短、限制必须硬：明确写「不超过多少字」「只输出一句话」，
 * 否则模型会把提示词解释一遍再给结果，既慢又占满界面上那一行位置。
 */
object EmbeddedPrompts {

    private const val MAX_CONTEXT_CHARS = 320

    /** 首页每日一句：结合当前词库与今天的学习数据 */
    fun homeDaily(
        bookName: String,
        dueCount: Int,
        wrongCount: Int,
        remainingWords: Int,
        goalWords: Int,
        streakDays: Int,
    ): List<ChatMessage> = listOf(
        ChatMessage(
            ChatRole.SYSTEM,
            "你是英语学习助手。只输出一句中文学习建议，不超过30个字，" +
                "不要解释、不要分点、不要引号、不要重复数据。",
        ),
        ChatMessage(
            ChatRole.USER,
            "词库：${bookName.ifBlank { "未选择" }}。" +
                "今天待复习 $dueCount 个词，错题 $wrongCount 个，" +
                "今日目标 $goalWords 个词还差 $remainingWords 个，连续学习 $streakDays 天。" +
                "请给一句今天的学习提醒。",
        ),
    )

    /** 单词详情：记忆助记 + 易混词辨析 */
    fun wordDetail(
        headWord: String,
        translation: String,
        remMethod: String,
        phrase: String,
    ): List<ChatMessage> = listOf(
        ChatMessage(
            ChatRole.SYSTEM,
            "你是英语学习助手。用中文输出两行：" +
                "第一行以“助记：”开头，给一个联想记忆，不超过40字；" +
                "第二行以“易混：”开头，指出最容易混的英文单词并说明区别，不超过40字。" +
                "不要重复词义，不要输出英文解释。",
        ),
        ChatMessage(
            ChatRole.USER,
            "单词：$headWord\n释义：${translation.limit()}" +
                (if (remMethod.isBlank()) "" else "\n已有记忆法：${remMethod.limit()}") +
                (if (phrase.isBlank()) "" else "\n常见搭配：${phrase.limit()}") +
                "\n请给出助记与易混词辨析。",
        ),
    )

    /** 答错辨析：一句话说清两者区别 */
    fun wrongAnswer(
        promptText: String,
        correctAnswer: String,
        userAnswer: String,
    ): List<ChatMessage> = listOf(
        ChatMessage(
            ChatRole.SYSTEM,
            "你是英语学习助手。只输出一句话中文辨析，不超过40个字，" +
                "说明正确答案与所选答案的区别，不要重复题目，不要分点，不要引号。",
        ),
        ChatMessage(
            ChatRole.USER,
            "题目：${promptText.limit()}\n正确答案：$correctAnswer\n我选了：$userAnswer\n" +
                "请一句话说明区别，帮我下次选对。",
        ),
    )

    /** 短语用法：从词条自带的短语里挑最常用的那个讲一句用法 */
    fun phraseDetail(headWord: String, phrases: String): List<ChatMessage> = listOf(
        ChatMessage(
            ChatRole.SYSTEM,
            "你是英语学习助手。只输出一句中文，讲下面短语里最常用的那个怎么用，" +
                "不超过40个字，不要解释、不要分点、不要引号、不要英文解释。",
        ),
        ChatMessage(
            ChatRole.USER,
            "单词：$headWord\n短语：${phrases.limit()}\n请给一句短语用法提示。",
        ),
    )

    /** 出题建议：必须从给定题型里点名一个，界面才能据此给出「套用建议」 */
    fun quizPlan(
        bookName: String,
        sourceLabel: String,
        availableCount: Int,
        wrongCount: Int,
        modes: List<String>,
    ): List<ChatMessage> = listOf(
        ChatMessage(
            ChatRole.SYSTEM,
            "你是英语学习助手。只输出一句中文出题建议，不超过30个字，" +
                "必须原样写出下面题型里的一个名称，不要解释、不要分点、不要引号。",
        ),
        ChatMessage(
            ChatRole.USER,
            "词库：${bookName.ifBlank { "未选择" }}。题源：$sourceLabel，可用词 $availableCount 个，" +
                "错题本 $wrongCount 个。可选题型：${modes.joinToString("、")}。" +
                "请建议今天重点练哪一种题型。",
        ),
    )

    /** 测验结果复盘：一句话讲清下一步怎么做 */
    fun sessionSummary(
        bookName: String,
        correct: Int,
        total: Int,
        wrongWords: Int,
    ): List<ChatMessage> = listOf(
        ChatMessage(
            ChatRole.SYSTEM,
            "你是英语学习助手。只输出一句中文复盘，不超过40个字，" +
                "给一个具体可执行的下一步，不要重复正确率、不要分点、不要引号。",
        ),
        ChatMessage(
            ChatRole.USER,
            "词库：${bookName.ifBlank { "未选择" }}。本轮共 $total 题，答对 $correct 题，" +
                "错题 $wrongWords 个。请给一句复盘建议。",
        ),
    )

    /** 就地提问：把当前单词或题目作为背景，再叠加用户的问题 */
    fun ask(context: EmbeddedAskContext, question: String): List<ChatMessage> = listOf(
        ChatMessage(
            ChatRole.SYSTEM,
            "你是英语学习助手。回答用中文，先给结论再给一句理由，总长度不超过150字。",
        ),
        ChatMessage(
            ChatRole.USER,
            "我正在学习：${context.background.limit(MAX_CONTEXT_CHARS)}\n我的问题：$question",
        ),
    )

    /**
     * 例句生成：只输出一条包含目标单词的英文句子。
     *
     * 这条提示词的结果要直接交给有道音频取流，中文解释、编号、引号都会变成噪音，
     * 因此把限制写死在系统提示里，输出仍由调用方按行清洗后再用。
     */
    fun sentenceGen(headWord: String, translation: String): List<ChatMessage> = listOf(
        ChatMessage(
            ChatRole.SYSTEM,
            "你是英语学习助手。只输出一句英文例句，必须包含给定单词，" +
                "用常见词汇，不超过15个单词，句末带句号。" +
                "不要中文、不要解释、不要引号、不要编号、不要分行。",
        ),
        ChatMessage(
            ChatRole.USER,
            "单词：$headWord\n释义：${translation.limit()}\n请写一句包含 $headWord 的英文例句。",
        ),
    )

    /** 单词详情提示的释义摘要，取前三个词性 */
    fun summarizeTranslation(word: WordDetail): String = word.trans
        .take(3)
        .mapNotNull { item ->
            val meaning = item.tranCn?.trim().orEmpty()
            if (meaning.isEmpty()) {
                null
            } else {
                val pos = item.pos?.trim().orEmpty()
                if (pos.isEmpty()) meaning else "$pos. $meaning"
            }
        }
        .joinToString("；")

    /** 单词的常见搭配摘要 */
    fun summarizePhrases(word: WordDetail): String = word.phrases
        .take(2)
        .mapNotNull { it.content?.trim()?.takeIf { content -> content.isNotEmpty() } }
        .joinToString("；")

    /** 短语提示用的更完整摘要：带上中文释义，最多三个，够模型挑一个讲用法 */
    fun phraseLines(word: WordDetail): String = word.phrases
        .take(3)
        .mapNotNull { item ->
            val content = item.content?.trim().orEmpty()
            if (content.isEmpty()) {
                null
            } else {
                val cn = item.cn?.trim().orEmpty()
                if (cn.isEmpty()) content else "$content（$cn）"
            }
        }
        .joinToString("；")

    /** 短语区块的提问上下文：围绕这个词的搭配提问 */
    fun phraseAskContext(word: WordDetail): EmbeddedAskContext {
        val lines = phraseLines(word)
        val background = buildString {
            append("单词 ${word.headWord}")
            if (lines.isNotBlank()) append("，常见短语 $lines")
        }.limit(MAX_CONTEXT_CHARS)
        return EmbeddedAskContext(
            title = "围绕 ${word.headWord} 的短语提问",
            presets = listOf(
                "这些短语怎么用？",
                "哪个搭配最常考？",
                "给我一个含短语的例句。",
            ),
            background = background,
        )
    }

    /** 单词详情的提问上下文 */
    fun wordAskContext(word: WordDetail): EmbeddedAskContext {
        val translation = summarizeTranslation(word)
        val background = buildString {
            append("单词 ${word.headWord}")
            if (translation.isNotBlank()) append("，释义 $translation")
            if (word.remMethod.isNullOrBlank().not()) append("，记忆法 ${word.remMethod!!.limit(80)}")
            word.sentences.firstOrNull()?.content?.takeIf { it.isNotBlank() }
                ?.let { append("，例句 ${it.limit(80)}") }
        }
        return EmbeddedAskContext(
            title = "围绕 ${word.headWord} 提问",
            presets = listOf(
                "这个单词怎么记最牢？",
                "它和近义词有什么区别？",
                "给我一个生活化的例句。",
            ),
            background = background,
        )
    }

    /** 测验题的提问上下文 */
    fun quizAskContext(promptText: String, correctAnswer: String, userAnswer: String?): EmbeddedAskContext {
        val background = buildString {
            append("题目 $promptText")
            append("，正确答案 $correctAnswer")
            if (!userAnswer.isNullOrBlank()) append("，我选了 $userAnswer")
        }
        return EmbeddedAskContext(
            title = "围绕当前题目提问",
            presets = listOf(
                "为什么答案是它？",
                "这两个选项怎么区分？",
                "这个知识点还会怎么考？",
            ),
            background = background,
        )
    }

    private fun String.limit(maxChars: Int = 160): String =
        if (length <= maxChars) this else substring(0, maxChars)
}
