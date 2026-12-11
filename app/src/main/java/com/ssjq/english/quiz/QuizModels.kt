package com.ssjq.english.quiz

import com.ssjq.english.data.WordDetail

/** 8 种随机考察模式，weight 为加权随机权重（概率） */
sealed class QuizMode(val label: String, val weight: Float) {
    data object EnSelectCn : QuizMode("英选中", 0.35f)
    data object CnSelectEn : QuizMode("中选英", 0.25f)
    data object AudioSelect : QuizMode("听音辨意", 0.25f)
    data object Spelling : QuizMode("拼写测试", 0.15f)
    data object AudioSpelling : QuizMode("听音拼写", 0.10f)
    /** 词组题：题面取自词库 phrases 表的英文词组，选项是其它词组的中文释义 */
    data object PhraseEnSelectCn : QuizMode("词组英选中", 0.10f)
    /** 词组题：题面是中文释义，选项是英文词组 */
    data object PhraseCnSelectEn : QuizMode("词组中选英", 0.10f)
    /** 例句听力：朗读一条包含目标单词的英语例句，从 4 个中文释义里选 */
    data object SentenceSelect : QuizMode("例句听力", 0.12f)

    /** 是否为词组题型：词组题只从有词组的词条出题，且答题后要展示全部选项含义 */
    val isPhraseMode: Boolean
        get() = this is PhraseEnSelectCn || this is PhraseCnSelectEn

    /** 是否为例句听力题型：例句要等本地生成，并且朗读结束才开始计时 */
    val isSentenceMode: Boolean
        get() = this is SentenceSelect

    /**
     * 题型说明：疯狂刷题选题型时展示给用户，
     * 避免只看「英选中 / 中选英」两个缩写分不清题目长什么样。
     */
    val description: String
        get() = when (this) {
            is EnSelectCn -> "看英文单词，从 4 个中文释义里选"
            is CnSelectEn -> "看中文释义，从 4 个英文单词里选"
            is AudioSelect -> "听发音，从 4 个中文释义里选"
            is Spelling -> "看中文释义，手动拼写英文单词"
            is AudioSpelling -> "听发音，手动拼写英文单词"
            is PhraseEnSelectCn -> "看英文词组，从 4 个中文释义里选"
            is PhraseCnSelectEn -> "看中文释义，从 4 个英文词组里选"
            is SentenceSelect -> "听英文例句朗读，从 4 个中文释义里选"
        }

    companion object {
        /**
         * 全部题型。刻意用 getter 现算而不是一次性 val：
         * 每个题型的单例由各自子类初始化赋值，父类初始化期间构建列表存在拿不到实例的可能，
         * 一旦列表里混入 null，随机抽题型就会在 [QuizEngine.pickMode] 里 NPE。
         * 每次访问时各子类必然已初始化完成，取值稳定。
         */
        val all: List<QuizMode>
            get() = listOf(
                EnSelectCn, CnSelectEn, AudioSelect, Spelling, AudioSpelling,
                PhraseEnSelectCn, PhraseCnSelectEn, SentenceSelect,
            )

        /** 按 label 反查模式，用于把路由里传的字串还原成模式集合 */
        fun fromLabel(label: String): QuizMode? = all.firstOrNull { it.label == label }
    }
}

/** 例句来源：词库自带例句 / 本地模型生成 / 两者都没有 */
enum class SentenceSource {
    /** 词库 sentences 表里含目标单词的例句 */
    LIBRARY,

    /** 词库没有可用例句，由本地模型生成并缓存 */
    LOCAL_AI,

    /** 还没有例句：正在生成，或生成失败 */
    NONE,
}

/** 一道题：单词 + 模式 + 选项 + 正确答案 */
data class QuizQuestion(
    val id: Int,
    val word: WordDetail,
    val mode: QuizMode,
    /** 选项内容（英选中时是中文，中选英/听音时是英文，拼写模式无选项用空列表） */
    val options: List<String>,
    /** 正确答案（EnSelectCn 是中文释义拼接；CnSelectEn/Audio 是英文；Spelling 是英文） */
    val correctAnswer: String,
    /** 题目展示文本：EnSelectCn 是英文，CnSelectEn 是中文，Audio 是提示语，Spelling 是中文+音标 */
    val promptText: String,
    /** 音标（用于拼写模式和音频模式的补充提示） */
    val phonetic: String,
    /**
     * 词组英文原文：词组题的题面取自词库 phrases 表，非词组题为空串。
     * 单独留一个字段，答题反馈与 AI 提示要能取到词组本身而不是主词。
     */
    val phrase: String = "",
    /**
     * 选项 → 选项含义映射（词组题专用）。
     * 词组题答完后要一次性看清四个选项分别是什么意思，故此处保存全部选项的解释，
     * 非词组题型为空 Map，不影响既有反馈卡片布局。
     */
    val optionMeanings: Map<String, String> = emptyMap(),
    /**
     * 例句英文原文（例句听力题专用）。
     * 词库有可用例句时由出题时直接填好；没有时留空，由 [QuizState] 走本地模型补一条。
     */
    val sentence: String? = null,
    /** 例句的中文释义：只有词库例句自带，模型生成的例句没有译文 */
    val sentenceCn: String? = null,
    /** 例句是否正在生成：词库没有可用例句、正在等本地模型出句子 */
    val sentenceLoading: Boolean = false,
    /** 例句生成失败：界面给出重试与跳过，不让用户卡在一道无解题上 */
    val sentenceFailed: Boolean = false,
    /** 例句来源，答题反馈与统计都要能区分「词库例句」与「模型生成」 */
    val sentenceSource: SentenceSource = SentenceSource.NONE,
)

/** 答题结果：Idle / Correct / AlmostCorrect / Wrong */
sealed class AnswerResult {
    data object Idle : AnswerResult()
    data object Correct : AnswerResult()
    data class AlmostCorrect(
        val tip: String,
        /** 字母级差异：仅有一处拼写偏差时也要标出是哪几个字母 */
        val diffInfo: List<CharDiff> = emptyList(),
    ) : AnswerResult()
    data class Wrong(val userAnswer: String, val correct: String, val diffInfo: List<CharDiff> = emptyList()) : AnswerResult()
    /** 主动跳过；markedWrong 表示同时把当前单词记入错题本 */
    data class Skipped(val markedWrong: Boolean) : AnswerResult()
}

data class CharDiff(
    val char: Char,
    val isCorrect: Boolean,
)

/** UI 状态 */
data class QuizUiState(
    val isLoading: Boolean = true,
    val currentIndex: Int = 0,
    val totalQuestions: Int = 0,
    val currentQuestion: QuizQuestion? = null,
    val answerResult: AnswerResult = AnswerResult.Idle,
    val spellingInput: String = "",
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    /** 本轮连续答对数，用于即时正反馈；答错或跳过归零 */
    val streak: Int = 0,
    val isFinished: Boolean = false,
    val selectedOption: String? = null,
    /** null = 随机模式；非 null = 固定模式 */
    val selectedMode: QuizMode? = null,
    /** 错题集合（收集给回顾用） */
    val wrongWords: List<WordDetail> = emptyList(),
    /** 各模式分布统计（结果页用） */
    val modeStats: Map<QuizMode, Pair<Int, Int>> = emptyMap(),
    /**
     * 当前这次作答是否需要上报（FSRS 复习调度、错题本、统计）。
     * 断点恢复后重答已上报过的题时为 false，避免同一道题被重复计入。
     */
    val reportAnswered: Boolean = true,
    /**
     * 当前题的朗读是否已经结束。
     *
     * 例句听力题必须听完句子再作答，听清句子之前的停留不属于思考时间，
     * 因此朗读期间保持 false，朗读结束或失败才置 true，计时器据此开始累计。
     * 其它题型恒为 true，计时从题目出现那一刻开始。
     */
    val speechReady: Boolean = true,
    /** 朗读失败：有道音频取流失败或解码出错，界面必须明确告知 */
    val speechFailed: Boolean = false,
)

/** 意图 / 事件 */
sealed class QuizIntent {
    data class SelectOption(val option: String) : QuizIntent()
    data class UpdateSpelling(val input: String) : QuizIntent()
    data object SubmitSpelling : QuizIntent()
    data object NextQuestion : QuizIntent()
    data object ReplayAudio : QuizIntent()
    data class SkipQuestion(val markWrong: Boolean) : QuizIntent()
    data object Restart : QuizIntent()
    data object ReviewWrong : QuizIntent()

    /** 例句生成完成：把文本与来源写进当前题目并开始朗读 */
    data class UpdateSentence(val text: String, val source: SentenceSource) : QuizIntent()

    /** 例句生成失败或超时：把当前题标记为失败，界面给出重试与跳过 */
    data object SentenceFailed : QuizIntent()

    /** 重新生成当前题的例句 */
    data object RetrySentence : QuizIntent()

    /** 本地模型不可用或生成失败后，把当前例句题改为听音辨意 */
    data object FallbackToAudio : QuizIntent()
}
