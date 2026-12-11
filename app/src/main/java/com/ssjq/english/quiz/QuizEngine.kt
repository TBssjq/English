package com.ssjq.english.quiz

import com.ssjq.english.data.WordDetail
import kotlin.random.Random

/**
 * 测验引擎：
 * - 加权随机模式（连续 3 题不重复模式）
 * - 干扰项生成（4选1，优先相似词）
 * - 拼写容错校验（编辑距离 ≤ 1 → AlmostCorrect）
 */
object QuizEngine {

    private const val OPTION_COUNT = 4
    private const val MAX_SAME_MODE_STREAK = 2 // 连续相同模式最多 2 题（第 3 题必须切换）

    /**
     * 从词库生成一组测验题。
     * @param words 全部候选单词（用于抽取题目 + 生成干扰项）
     * @param count 题目数量
     * @param fixedMode 非 null 时所有题目使用此模式；null 时按权重随机
     * @param allowedModes 随机模式下的题型白名单（空集合 = 全部题型参与），
     *        用于疯狂刷题里用户自选题型后按勾选结果出题
     * @param seed 随机种子（可传 null 用默认）
     */
    fun generateQuestions(
        words: List<WordDetail>,
        count: Int = 20,
        fixedMode: QuizMode? = null,
        allowedModes: Set<QuizMode> = emptySet(),
        seed: Long? = null,
    ): List<QuizQuestion> {
        if (words.isEmpty()) return emptyList()
        val random = if (seed != null) Random(seed) else Random
        // 同一轮内绝不出重复题：先按单词本身去重，再抽题。
        // 候选池里的重复来源很多（错题/收藏跨词库合并、同一词条在多个词库出现），
        // 只靠 sampleWordIds 按 id 去重挡不住「同一单词两条 id」的情况
        val uniqueWords = dedupeWords(words)
        // 题型白名单：用户勾掉的题型不再参与随机，保证题目池与所选一致；
        // 传空集合时回退到全部题型，避免上游漏传导致无题可出
        val modePool = if (allowedModes.isEmpty()) QuizMode.all else QuizMode.all.filter { it in allowedModes }
        // 本轮是否「只会出词组题」：固定词组模式、或疯狂刷题里只勾了词组题型时成立。
        // 这种情况下没有可用词组的词条必须跳过出题，不能降级成单词题——
        // 降级出来的单词题是用户没勾的题型，等于偷偷换掉了他选的范围。
        val phraseOnlyRound = fixedMode?.isPhraseMode == true ||
            (fixedMode == null && modePool.isNotEmpty() && modePool.all { it.isPhraseMode })
        // 词组题只能以「有可用词组、且凑得出干扰词组」的词条出题：没有词组的词条既当不了题干，
        // 也进不了选项池。词组轮次把这些词条直接挡在题池外（跳过出题），
        // 也不会给缺词组的词条补占位符，题面对不上词库内容反而更难理解。
        val questionPool = if (phraseOnlyRound) {
            val phraseModes = if (fixedMode != null) listOf(fixedMode) else modePool
            uniqueWords.filter { w -> phraseModes.any { phraseQuestionReady(w, uniqueWords, it) } }
        } else {
            uniqueWords
        }
        // 整批词条都没有可用词组时词池为空，本轮返回空题目列表，
        // 由 QuizState 给出「没有可用词组」的说明，而不是硬塞几道无解题
        val questionWords = pickWordsForQuestions(questionPool, count, random)
        val result = mutableListOf<QuizQuestion>()
        var lastMode1: QuizMode? = null
        var lastMode2: QuizMode? = null

        for ((index, word) in questionWords.withIndex()) {
            // 固定模式时直接用 fixedMode；否则在所选题型里按权重随机（连续 3 题不重复）
            val pickedMode = fixedMode ?: pickMode(modePool, lastMode1, lastMode2, random)
            // 随机模式抽到词组题但该词条没有可用词组（或凑不出干扰词组）时：
            // 普通混抽轮次降级成对应的单词题，保证按权重抽出来的词组题不会让整轮题量缩水；
            // 只出词组的轮次则直接跳过该词条，宁可少一题也不换成用户没选的题型
            val ready = !pickedMode.isPhraseMode ||
                phraseQuestionReady(word, uniqueWords, pickedMode)
            if (!ready && phraseOnlyRound) continue
            val mode = if (ready) pickedMode else fallbackWordMode(pickedMode)
            val question = buildQuestion(
                id = index,
                word = word,
                mode = mode,
                // 干扰项仍用全量候选词：去重只作用于「出哪些题」，不缩小干扰项池
                allWords = words,
                random = random,
            )
            result.add(question)
            lastMode2 = lastMode1
            lastMode1 = mode
        }
        return result
    }

    /**
     * 同一轮内不允许出现同一个单词：按题面单词归一化去重，保留首次出现的条目。
     *
     * 去重键只取 headWord（忽略大小写与首尾空格），因为题面显示的只有单词本身：
     * 同一单词即使来自不同词库（wordId/dbName 不同），对用户也是重复题。
     * 空词头兜底用 wordId + dbName，避免把所有空词头条目并成一条。
     */
    fun dedupeWords(words: List<WordDetail>): List<WordDetail> {
        if (words.size <= 1) return words
        val seen = HashSet<String>(words.size)
        val result = ArrayList<WordDetail>(words.size)
        for (word in words) {
            if (seen.add(uniqueKeyOf(word))) result.add(word)
        }
        return result
    }

    private fun uniqueKeyOf(word: WordDetail): String {
        val head = word.headWord.trim().lowercase()
        return if (head.isNotEmpty()) head else "${word.dbName.orEmpty()}#${word.wordId}".lowercase()
    }

    /**
     * 实际可出的题量：题量大于可用词数时按实际词数截断（不再循环填充重复题）。
     * 上游据此给出提示，保证「题目数 = 实际题数」而不是弹一个用户拿不到的数值。
     */
    fun effectiveQuestionCount(words: List<WordDetail>, count: Int): Int {
        if (words.isEmpty()) return 0
        return effectiveQuestionCount(dedupeWords(words).size, count)
    }

    /**
     * 同上，但入参只有「可用条目数」。
     *
     * 设置弹窗这类调用方手上只有错题本条数 / 收藏数 / 词库词数，没有词对象，
     * 不能自己写一份 `min(count, available)` 判定：否则一旦截断规则再调整，
     * 按钮文案与真实出题数会再次分叉。统一收敛到这一个数量口径上。
     */
    fun effectiveQuestionCount(availableCount: Int, count: Int): Int {
        if (availableCount <= 0 || count <= 0) return 0
        return count.coerceAtMost(availableCount)
    }

    /**
     * 题量截断提示文案：仅在「请求题量 > 可用词数」时返回提示，否则返回 null 不打扰用户。
     * 抽成纯函数便于单测，避免提示口径与截断口径不一致。
     *
     * @param unit 可用条目单位：单词题按词条计，词组题按「可出词组题的词条」计，
     *        文案必须跟着口径走，否则用户会拿词库总词数去对，觉得题数被偷偷砍了
     */
    fun countNoticeFor(availableCount: Int, requestedCount: Int, unit: String = "单词"): String? {
        if (availableCount <= 0 || requestedCount <= availableCount) return null
        return "可用${unit}仅 $availableCount 个，本轮已按 $availableCount 题出题"
    }

    /**
     * 可出词组题的词条数：题量提示与实际出题共用同一判定。
     * 非词组模式退回普通词条数，避免调用方各写一份口径。
     */
    fun phraseReadyWordCount(words: List<WordDetail>, mode: QuizMode): Int {
        val unique = dedupeWords(words)
        if (!mode.isPhraseMode) return unique.size
        return unique.count { phraseQuestionReady(it, unique, mode) }
    }

    /** 在所选题型内加权随机选择模式，保证连续 3 题不重复 */
    private fun pickMode(
        modePool: List<QuizMode>,
        last1: QuizMode?,
        last2: QuizMode?,
        random: Random,
    ): QuizMode {
        val candidates = modePool.filterNotNull().toMutableList()
        // 兜底：候选池异常为空时退回英选中，避免随机抽题型抛 NoSuchElementException 把整轮测验打挂
        if (candidates.isEmpty()) return QuizMode.EnSelectCn
        // 连续 2 题相同则第 3 题必须切换（只勾了 1 种题型时无从切换，保持原样）
        if (last1 != null && last2 != null && last1 == last2 && candidates.size > 1) {
            candidates.remove(last1)
        }
        val totalWeight = candidates.sumOf { it.weight.toDouble() }
        var r = random.nextDouble() * totalWeight
        for (mode in candidates) {
            r -= mode.weight.toDouble()
            if (r <= 0) return mode
        }
        return candidates.last()
    }

    /**
     * 候选词池抽样：从全库词 id 里按 seed 随机抽出 size 个（不重复）。
     *
     * 旧实现固定取词库前 80 个词当候选池，等于每轮快速测验只在词库开头那一段里打转，
     * 排除了「顺序随机」的实际效果：排列在变，考的词永远同一小撮。
     * 用 seed 抽池才能保证同一轮恢复时抽到同一批词（sourceIds 才落得回池里）。
     */
    fun sampleWordIds(wordIds: List<String>, size: Int, seed: Long): List<String> {
        if (wordIds.isEmpty()) return emptyList()
        if (size <= 0) return emptyList()
        val distinct = wordIds.distinct()
        val target = size.coerceAtMost(distinct.size)
        return distinct.shuffled(Random(seed)).take(target)
    }

    /**
     * 为题目抽取单词：不足时按实际词数截断，绝不循环填充。
     *
     * 旧实现在 words.size <= count 时用 `List(count) { shuffled[it % size] }` 循环填充，
     * 词库小或错题本只剩几条时会直接出重复题（commerce×2、stake×2）。
     * 现在题目数统一由 [effectiveQuestionCount] 截断，这里只做不重复抽取。
     */
    private fun pickWordsForQuestions(
        words: List<WordDetail>,
        count: Int,
        random: Random,
    ): List<WordDetail> {
        val target = count.coerceAtMost(words.size)
        if (target <= 0) return emptyList()
        return words.shuffled(random).take(target)
    }

    /**
     * 取词条第一个可用词组：词库 phrases 表里 p_content 与 p_cn 都要非空且不是占位符。
     * 词库存在大量内容为 "—" 或空串的占位行，直接拿它当题面等于出一道没有内容的题。
     */
    private fun firstUsablePhrase(word: WordDetail): PhrasePair? {
        for (phrase in word.phrases) {
            val content = phrase.content?.trim().orEmpty()
            val cn = phrase.cn?.trim().orEmpty()
            if (isUsablePhraseText(content) && isUsablePhraseText(cn)) {
                return PhrasePair(content, cn)
            }
        }
        return null
    }

    private fun isUsablePhraseText(text: String): Boolean =
        text.isNotEmpty() && text != "—" && text != "-" && text != "--"

    /** 词组题降级方向：英文词组题落回英选中，中文词组题落回中选英，题型语义保持不变 */
    private fun fallbackWordMode(mode: QuizMode): QuizMode = when (mode) {
        is QuizMode.PhraseEnSelectCn -> QuizMode.EnSelectCn
        is QuizMode.PhraseCnSelectEn -> QuizMode.CnSelectEn
        else -> mode
    }

    private data class PhrasePair(val content: String, val cn: String)

    private data class PhraseCandidate(val option: String, val meaning: String, val starGap: Int)

    /**
     * 该词条能否出成一道词组题。
     *
     * 两道门槛：题面要有一个可用词组（内容与释义都不为空、也不是占位符），
     * 选项池里还得至少有一个其它词组的干扰项，否则会出现「只有 1 个选项」的无解题。
     * 判定必须与实际抽干扰项共用一套数据来源，避免过滤时放行、出题时又凑不齐。
     */
    private fun phraseQuestionReady(
        word: WordDetail,
        allWords: List<WordDetail>,
        mode: QuizMode,
    ): Boolean {
        if (firstUsablePhrase(word) == null) return false
        val optionIsChinese = mode is QuizMode.PhraseEnSelectCn
        return phraseDistractorCandidates(word, allWords, optionIsChinese).isNotEmpty()
    }

    /**
     * 词组干扰项：从其它词条的首个可用词组里取，返回「选项文本 → 选项含义」。
     * 选项文本与含义都要排掉正确答案，否则选项里会出现两份正确答案，
     * 用户选中「正确答案的副本」会被判错，题目事实上无解。
     */
    private fun pickPhraseDistractors(
        correct: WordDetail,
        allWords: List<WordDetail>,
        random: Random,
        optionIsChinese: Boolean,
    ): Map<String, String> {
        // 难度接近的词组优先，前半区再随机，避免每轮都抽到同一批干扰项
        val candidates = phraseDistractorCandidates(correct, allWords, optionIsChinese)
            .take(20)
            .shuffled(random)
        val result = LinkedHashMap<String, String>()
        for (candidate in candidates) {
            if (result.size >= OPTION_COUNT - 1) break
            result[candidate.option] = candidate.meaning
        }
        return result
    }

    /**
     * 词组干扰项候选池（已按难度差排序、已按选项文本与含义双重去重）。
     *
     * 抽成独立函数，是为了让「这道题能不能出」与「实际抽哪几个干扰项」共用同一份候选判定：
     * 两处各写一遍过滤条件，最容易出现的 bug 是过滤时放行、出题时又凑不齐选项。
     */
    private fun phraseDistractorCandidates(
        correct: WordDetail,
        allWords: List<WordDetail>,
        optionIsChinese: Boolean,
    ): List<PhraseCandidate> {
        val correctPair = firstUsablePhrase(correct)
        // 正确选项的文本与含义是两条不同的信息：词组英选中时选项是中文释义、含义是英文词组，
        // 词组中选英时反过来。干扰项必须同时避开这两者，否则选项里会出现与正确答案同文或
        // 与正确答案含义同文的副本，答后展示含义时用户看到两行一样的内容。
        val correctText = if (optionIsChinese) {
            correctPair?.cn ?: correct.chineseText()
        } else {
            correctPair?.content ?: correct.headWord
        }
        val correctMeaning = if (optionIsChinese) {
            correctPair?.content.orEmpty()
        } else {
            correctPair?.cn ?: correct.chineseText()
        }
        val raw = allWords
            .asSequence()
            .filter { it.wordId != correct.wordId }
            .mapNotNull { candidate ->
                val pair = firstUsablePhrase(candidate) ?: return@mapNotNull null
                val option = if (optionIsChinese) pair.cn else pair.content
                val meaning = if (optionIsChinese) pair.content else pair.cn
                if (!isUsablePhraseText(option) || !isUsablePhraseText(meaning)) return@mapNotNull null
                if (option == correctText || meaning == correctMeaning) return@mapNotNull null
                PhraseCandidate(option, meaning, Math.abs(candidate.star - correct.star))
            }
            .sortedBy { it.starGap }
            .toList()
        val seenOptions = HashSet<String>(raw.size)
        val seenMeanings = HashSet<String>(raw.size)
        val result = ArrayList<PhraseCandidate>(raw.size)
        for (candidate in raw) {
            if (!seenOptions.add(candidate.option)) continue
            // 含义同样不能重复：两个英文词组共享一个中文释义时，选项无法对应到唯一含义
            if (!seenMeanings.add(candidate.meaning)) continue
            result.add(candidate)
        }
        return result
    }

    /**
     * 按题型决定是否给出音标。
     *
     * 音标本身就是读音提示，出现在不需要它的题型上等于漏答案：
     * - 英选中 / 拼写测试：题面是英文或需要拼写，音标是必要的辅助，保留；
     * - 中选英：看着中文选英文，给了音标等于把正确读音摆出来，隐藏；
     * - 听音辨意 / 听音拼写：考的就是「听」，露音标会绕开听音，隐藏。
     */
    internal fun phoneticFor(mode: QuizMode, word: WordDetail): String = when (mode) {
        is QuizMode.EnSelectCn, is QuizMode.Spelling -> word.usPhone ?: word.ukPhone ?: ""
        else -> ""
    }

    /** 根据模式构建题目 */
    private fun buildQuestion(
        id: Int,
        word: WordDetail,
        mode: QuizMode,
        allWords: List<WordDetail>,
        random: Random,
    ): QuizQuestion {
        return when (mode) {
            is QuizMode.EnSelectCn -> {
                val correctCn = word.chineseText()
                val distractors = pickDistractorsCn(word, allWords, random)
                val options = (distractors + correctCn).shuffled(random)
                QuizQuestion(
                    id = id,
                    word = word,
                    mode = mode,
                    options = options,
                    correctAnswer = correctCn,
                    promptText = word.headWord,
                    phonetic = phoneticFor(mode, word),
                )
            }
            is QuizMode.CnSelectEn -> {
                val correctEn = word.headWord
                val distractors = pickDistractorsEn(word, allWords, random)
                val options = (distractors + correctEn).shuffled(random)
                QuizQuestion(
                    id = id,
                    word = word,
                    mode = mode,
                    options = options,
                    correctAnswer = correctEn,
                    promptText = word.chineseText(),
                    phonetic = phoneticFor(mode, word),
                )
            }
            is QuizMode.AudioSelect -> {
                val correctCn = word.chineseText()
                val distractors = pickDistractorsCn(word, allWords, random)
                val options = (distractors + correctCn).shuffled(random)
                QuizQuestion(
                    id = id,
                    word = word,
                    mode = mode,
                    options = options,
                    correctAnswer = correctCn,
                    promptText = "请听发音选择释义",
                    phonetic = phoneticFor(mode, word),
                )
            }
            is QuizMode.Spelling -> {
                QuizQuestion(
                    id = id,
                    word = word,
                    mode = mode,
                    options = emptyList(),
                    correctAnswer = word.headWord,
                    promptText = word.chineseText(),
                    phonetic = phoneticFor(mode, word),
                )
            }
            is QuizMode.AudioSpelling -> {
                QuizQuestion(
                    id = id,
                    word = word,
                    mode = mode,
                    options = emptyList(),
                    correctAnswer = word.headWord,
                    promptText = "请听发音拼写单词",
                    phonetic = phoneticFor(mode, word),
                )
            }
            is QuizMode.PhraseEnSelectCn -> {
                // 防御性分支：generateQuestions 已按 phraseQuestionReady 过滤过，正常到这里必有词组。
                // 万一没有，降级成同语义的单词题，绝不用 headWord / 空串去顶替词组当题面
                val pair = firstUsablePhrase(word)
                    ?: return buildQuestion(id, word, fallbackWordMode(mode), allWords, random)
                // 题面是词库里的英文词组，选项是四个词组的中文释义；
                // optionMeanings 记下每个中文释义对应的英文词组，答题后一次看全
                val correctCn = pair.cn
                val distractors = pickPhraseDistractors(word, allWords, random, optionIsChinese = true)
                val meanings = LinkedHashMap<String, String>(distractors)
                meanings[correctCn] = pair.content
                QuizQuestion(
                    id = id,
                    word = word,
                    mode = mode,
                    options = (distractors.keys + correctCn).shuffled(random),
                    correctAnswer = correctCn,
                    promptText = pair.content,
                    // 词组没有音标数据，且给了音标等于替用户把英文读出来，词组题一律不显示
                    phonetic = "",
                    phrase = pair.content,
                    optionMeanings = meanings,
                )
            }
            is QuizMode.PhraseCnSelectEn -> {
                // 防御性分支同英文词组题：没有可用词组时降级为单词题，不填占位符
                val pair = firstUsablePhrase(word)
                    ?: return buildQuestion(id, word, fallbackWordMode(mode), allWords, random)
                // 题面是中文释义，选项是四个英文词组；optionMeanings 记下每个词组的释义
                val correctEn = pair.content
                val distractors = pickPhraseDistractors(word, allWords, random, optionIsChinese = false)
                val meanings = LinkedHashMap<String, String>(distractors)
                meanings[correctEn] = pair.cn
                QuizQuestion(
                    id = id,
                    word = word,
                    mode = mode,
                    options = (distractors.keys + correctEn).shuffled(random),
                    correctAnswer = correctEn,
                    promptText = pair.cn,
                    phonetic = "",
                    phrase = pair.content,
                    optionMeanings = meanings,
                )
            }
            is QuizMode.SentenceSelect -> {
                // 例句题考的是「听到的句子讲的是哪个词」，选项与听音辨意一致用中文释义
                val correctCn = word.chineseText()
                val distractors = pickDistractorsCn(word, allWords, random)
                // 词库例句直接填好；没有可用例句时标记为待生成，由 QuizState 走本地模型补一条。
                // 出题保持纯函数：不读缓存、不调模型、不碰 Android API。
                val library = SentenceProvider.librarySentence(word)
                QuizQuestion(
                    id = id,
                    word = word,
                    mode = mode,
                    options = (distractors + correctCn).shuffled(random),
                    correctAnswer = correctCn,
                    promptText = "请听例句，选择正确释义",
                    // 音标等于把答案的读音摆在题面上，例句题一律不显示
                    phonetic = "",
                    sentence = library?.content?.trim(),
                    sentenceCn = library?.cn?.trim()?.takeIf { it.isNotEmpty() },
                    sentenceLoading = library == null,
                    sentenceSource = if (library != null) SentenceSource.LIBRARY else SentenceSource.NONE,
                )
            }
        }
    }

    /** 中文干扰项：优先选词性/难度相近的词，不足 3 个用 "—" 占位 */
    private fun pickDistractorsCn(
        correct: WordDetail,
        allWords: List<WordDetail>,
        random: Random,
    ): List<String> {
        // 必须按「释义文本」排除正确答案：不同单词可能有完全相同的中文释义，
        // 只按 wordId 去重会让选项里出现两份正确答案 —— 用户选中"正确答案的副本"
        // 会被判错，且判定后两处同时高亮，题目事实上无解。
        val correctCn = correct.chineseText()
        val pool = allWords.filter {
            it.wordId != correct.wordId &&
                it.chineseText().isNotBlank() &&
                it.chineseText() != correctCn
        }
        // 按难度差排序，越近越优先
        val sorted = pool.sortedBy { Math.abs((it.star - correct.star)) }
        // 从前半区随机抽
        val candidates = sorted.take(minOf(sorted.size, 20)).shuffled(random)
        val result = candidates
            .map { it.chineseText() }
            .filter { it.isNotBlank() && it != correctCn }
            .distinct()
            .take(OPTION_COUNT - 1)
            .toMutableList()
        while (result.size < OPTION_COUNT - 1) {
            result.add("—")
        }
        return result
    }

    /** 英文干扰项：优先选长度/难度相近的词 */
    private fun pickDistractorsEn(
        correct: WordDetail,
        allWords: List<WordDetail>,
        random: Random,
    ): List<String> {
        // 同样按文本排除正确答案（大小写不敏感），避免选项重复
        val correctEn = correct.headWord.trim()
        val pool = allWords.filter {
            it.wordId != correct.wordId &&
                it.headWord.isNotBlank() &&
                !it.headWord.trim().equals(correctEn, ignoreCase = true)
        }
        val targetLen = correct.headWord.length
        val sorted = pool.sortedBy { Math.abs(it.headWord.length - targetLen) }
        val candidates = sorted.take(minOf(sorted.size, 20)).shuffled(random)
        val result = candidates
            .map { it.headWord }
            .filter { it.isNotBlank() && !it.trim().equals(correctEn, ignoreCase = true) }
            .distinct()
            .take(OPTION_COUNT - 1)
            .toMutableList()
        while (result.size < OPTION_COUNT - 1) {
            result.add("—")
        }
        return result
    }

    /** 提取单词中文释义（多个释义用 "；" 拼接） */
    fun WordDetail.chineseText(): String {
        return trans.mapNotNull { t ->
            listOfNotNull(t.pos, t.tranCn).joinToString(" ")
                .takeIf { it.isNotBlank() }
        }.joinToString("；")
            .ifBlank { this.headWord }
    }

    /**
     * 拼写模式校验答案：
     * - 忽略大小写、首尾空格
     * - 忽略连字符差异
     * - 完全一致 → Correct
     * - 编辑距离 ≤ 1 → AlmostCorrect
     * - 否则 → Wrong（包含字母级差异信息）
     */
    fun checkSpelling(userInput: String, correct: String): AnswerResult {
        val normalizedUser = normalizeForCompare(userInput)
        val normalizedCorrect = normalizeForCompare(correct)
        if (normalizedUser == normalizedCorrect) return AnswerResult.Correct
        val dist = editDistance(normalizedUser, normalizedCorrect)
        val diffInfo = computeCharDiff(userInput, correct)
        return if (dist <= 1) {
            AnswerResult.AlmostCorrect("差一点就对了！正确拼写：$correct", diffInfo)
        } else {
            AnswerResult.Wrong(userAnswer = userInput, correct = correct, diffInfo = diffInfo)
        }
    }

    /**
     * 计算字母级差异：按最长公共子序列匹配。
     *
     * 逐位比较在多写或少写一个字母时会把插入点之后的字母全部判错
     * （`dissipatte` 对 `dissipate` 会标出一长串红字），
     * 按公共子序列匹配后只标出真正多写、写错的那个字母。
     */
    private fun computeCharDiff(user: String, correct: String): List<CharDiff> {
        val n = user.length
        val m = correct.length
        // dp[i][j] = user[i..] 与 correct[j..] 的最长公共子序列长度
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (user[i].equals(correct[j], ignoreCase = true)) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }
        val result = ArrayList<CharDiff>(n)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                user[i].equals(correct[j], ignoreCase = true) -> {
                    result.add(CharDiff(user[i], true))
                    i++
                    j++
                }
                // 用户多写（或写错）一个字母：标红，继续用同一个正确字母比对
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result.add(CharDiff(user[i], false))
                    i++
                }
                // 用户漏写一个字母：跳过正确词中的该字母
                else -> j++
            }
        }
        while (i < n) {
            result.add(CharDiff(user[i], false))
            i++
        }
        return result
    }

    /** 标准化：去首尾空格、转小写、去连字符 */
    private fun normalizeForCompare(s: String): String =
        s.trim().lowercase().replace("-", "").replace(" ", "")

    /** 最小编辑距离（Levenshtein） */
    private fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost,
                )
            }
        }
        return dp[a.length][b.length]
    }
}
