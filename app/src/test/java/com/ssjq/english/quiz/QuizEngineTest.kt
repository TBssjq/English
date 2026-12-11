package com.ssjq.english.quiz

import com.ssjq.english.data.PhraseItem
import com.ssjq.english.data.SentenceItem
import com.ssjq.english.data.TransItem
import com.ssjq.english.data.WordDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizEngineTest {

    private fun word(id: String, head: String, cn: String) = WordDetail(
        wordId = id,
        headWord = head,
        usPhone = null,
        ukPhone = null,
        star = 0,
        remMethod = null,
        trans = listOf(TransItem(null, cn)),
        phrases = emptyList(),
        sentences = emptyList(),
        relWords = emptyList(),
        synos = emptyList(),
        antos = emptyList(),
    )

    @Test
    fun 拼写完全一致返回正确() {
        assertTrue(QuizEngine.checkSpelling("abandon", "abandon") is AnswerResult.Correct)
    }

    @Test
    fun 单字母差异返回接近正确() {
        assertTrue(QuizEngine.checkSpelling("abandone", "abandon") is AnswerResult.AlmostCorrect)
    }

    @Test
    fun 差异过大返回错误并带字母差异() {
        val result = QuizEngine.checkSpelling("xyz", "abandon")
        assertTrue(result is AnswerResult.Wrong)
        assertTrue((result as AnswerResult.Wrong).diffInfo.isNotEmpty())
    }

    @Test
    fun 多写一个字母只标出多写的那个() {
        val result = QuizEngine.checkSpelling("dissipatte", "dissipate")
        assertTrue(result is AnswerResult.AlmostCorrect)
        val wrongChars = (result as AnswerResult.AlmostCorrect).diffInfo.filter { !it.isCorrect }
        assertEquals(1, wrongChars.size)
    }

    @Test
    fun 写错一个字母只标出该字母() {
        val result = QuizEngine.checkSpelling("dissipata", "dissipate")
        assertTrue(result is AnswerResult.AlmostCorrect)
        val wrongChars = (result as AnswerResult.AlmostCorrect).diffInfo.filter { !it.isCorrect }
        assertEquals(1, wrongChars.size)
        assertEquals('a', wrongChars[0].char)
    }

    @Test
    fun 空词库不生成题目() {
        assertTrue(QuizEngine.generateQuestions(emptyList(), 20).isEmpty())
    }

    @Test
    fun 固定模式生成指定题数() {
        val words = (1..10).map { word("w$it", "word$it", "释义$it") }
        val questions = QuizEngine.generateQuestions(words, 5, QuizMode.Spelling, seed = 42)
        assertEquals(5, questions.size)
        assertTrue(questions.all { it.mode == QuizMode.Spelling })
    }

    @Test
    fun 词数不足时按实际词数截断且不出重复题() {
        val words = listOf(word("w1", "word1", "释义1"))
        val questions = QuizEngine.generateQuestions(words, 6, null, seed = 7)
        // 只有 1 个词就只能出 1 题：旧实现循环填充成 6 题，同一轮里重复同一单词
        assertEquals(1, questions.size)
        assertEquals(1, questions.map { it.word.headWord }.distinct().size)
    }

    @Test
    fun 候选池含重复单词时同轮不出重复题() {
        // 跨词库合并/错题本去重前的典型形态：同一单词两条不同 wordId
        val commerceA = word("cet4#101", "commerce", "商业")
        val commerceB = word("cet6#205", "commerce", "商业")
        val stakeA = word("cet4#102", "stake", "股份")
        val stakeB = word("cet4#103", " Stake ", "赌注")
        val onion = word("cet4#104", "onion", "洋葱")
        val words = listOf(commerceA, commerceB, stakeA, stakeB, onion)

        val questions = QuizEngine.generateQuestions(words, 20, QuizMode.Spelling, seed = 11)
        val heads = questions.map { it.word.headWord.trim().lowercase() }
        assertEquals("同轮出现重复单词：$heads", heads.distinct().size, heads.size)
        assertEquals(3, questions.size)
    }

    @Test
    fun 去重保留首次出现且忽略大小写与空格() {
        val first = word("a#1", "Commerce", "商业")
        val dup = word("b#2", " commerce ", "商业")
        val other = word("c#3", "stake", "股份")
        val deduped = QuizEngine.dedupeWords(listOf(first, dup, other))
        assertEquals(2, deduped.size)
        assertEquals("a#1", deduped[0].wordId)
        assertEquals("c#3", deduped[1].wordId)
    }

    @Test
    fun 空词头按词库加编号区分不会误合并() {
        val a = word("w1", "  ", "释义1")
        val b = word("w2", "", "释义2")
        assertEquals(2, QuizEngine.dedupeWords(listOf(a, b)).size)
    }

    @Test
    fun 实际题量按去重后可用词数截断() {
        val words = listOf(
            word("a#1", "commerce", "商业"),
            word("b#2", "commerce", "商业"),
            word("c#3", "stake", "股份"),
        )
        assertEquals(2, QuizEngine.effectiveQuestionCount(words, 20))
        assertEquals(1, QuizEngine.effectiveQuestionCount(words, 1))
        assertEquals(0, QuizEngine.effectiveQuestionCount(emptyList(), 20))
        assertEquals(0, QuizEngine.effectiveQuestionCount(words, 0))
    }

    @Test
    fun 数量口径的实际题量与列表口径完全一致() {
        // 设置弹窗手上只有条目数（错题本条数 / 收藏数 / 词库词数），
        // 按钮文案必须与真实出题数同源，避免出现「开始刷题 · 20 题」只出 1 题
        assertEquals(1, QuizEngine.effectiveQuestionCount(1, 20))
        assertEquals(20, QuizEngine.effectiveQuestionCount(238, 20))
        assertEquals(10, QuizEngine.effectiveQuestionCount(10, 10))
        assertEquals(0, QuizEngine.effectiveQuestionCount(0, 20))
        assertEquals(0, QuizEngine.effectiveQuestionCount(5, 0))
        assertEquals(0, QuizEngine.effectiveQuestionCount(-3, 20))

        val words = listOf(
            word("a#1", "commerce", "商业"),
            word("b#2", "commerce", "商业"),
            word("c#3", "stake", "股份"),
        )
        val available = QuizEngine.dedupeWords(words).size
        listOf(0, 1, 2, 3, 5, 20, 100).forEach { count ->
            assertEquals(
                "题量 $count 时两种口径应一致",
                QuizEngine.effectiveQuestionCount(words, count),
                QuizEngine.effectiveQuestionCount(available, count),
            )
        }
    }

    @Test
    fun 题量超可用词数时给出截断提示() {
        assertEquals("可用单词仅 5 个，本轮已按 5 题出题", QuizEngine.countNoticeFor(5, 20))
    }

    @Test
    fun 题量不超可用词数或无可用词时不提示() {
        assertEquals(null, QuizEngine.countNoticeFor(20, 20))
        assertEquals(null, QuizEngine.countNoticeFor(50, 20))
        assertEquals(null, QuizEngine.countNoticeFor(0, 20))
    }

    @Test
    fun 去重后同seed题序与题数可完全复现() {
        val words = listOf(
            word("a#1", "commerce", "商业"),
            word("a#1-dup", "compact", "紧凑的"),
            word("b#2", "commerce", "商业"),
            word("c#3", "stake", "股份"),
            word("d#4", "onion", "洋葱"),
        )
        val first = QuizEngine.generateQuestions(words, 20, QuizMode.EnSelectCn, seed = 2024)
        val second = QuizEngine.generateQuestions(words, 20, QuizMode.EnSelectCn, seed = 2024)
        assertEquals(4, first.size)
        assertEquals(first.map { it.id to it.word.wordId }, second.map { it.id to it.word.wordId })
        assertEquals(first.map { it.mode }, second.map { it.mode })
    }

    private fun wordWithPhone(id: String, head: String, cn: String, phone: String) = WordDetail(
        wordId = id,
        headWord = head,
        usPhone = phone,
        ukPhone = phone,
        star = 0,
        remMethod = null,
        trans = listOf(TransItem(null, cn)),
        phrases = emptyList(),
        sentences = emptyList(),
        relWords = emptyList(),
        synos = emptyList(),
        antos = emptyList(),
    )

    @Test
    fun 同一seed重出题题序题型选项完全一致() {
        val words = (1..40).map { wordWithPhone("w$it", "word$it", "释义$it", "fon$it") }
        val a = QuizEngine.generateQuestions(words, 12, null, emptySet(), 20261202L)
        val b = QuizEngine.generateQuestions(words, 12, null, emptySet(), 20261202L)
        assertEquals(a.map { it.word.wordId }, b.map { it.word.wordId })
        assertEquals(a.map { it.mode }, b.map { it.mode })
        assertEquals(a.map { it.options }, b.map { it.options })
        assertEquals(a.map { it.correctAnswer }, b.map { it.correctAnswer })
    }

    @Test
    fun 不同seed抽到不同题序() {
        val words = (1..60).map { wordWithPhone("w$it", "word$it", "释义$it", "fon$it") }
        val a = QuizEngine.generateQuestions(words, 15, null, emptySet(), 1L).map { it.word.wordId }
        val b = QuizEngine.generateQuestions(words, 15, null, emptySet(), 2L).map { it.word.wordId }
        assertNotEquals("不同种子应得到不同题序", a, b)
    }

    @Test
    fun 每道题选项不重复且包含正确答案() {
        val words = (1..30).map { wordWithPhone("w$it", "word$it", "释义$it", "fon$it") }
        val questions = QuizEngine.generateQuestions(words, 20, null, emptySet(), 555L)
        // 拼写 / 听音拼写是键盘输入题，options 本来就为空，只校验选择题
        val choiceQuestions = questions.filter { it.options.isNotEmpty() }
        assertTrue("随机出题应包含选择题型", choiceQuestions.isNotEmpty())
        choiceQuestions.forEach { q ->
            assertEquals("第 ${q.id} 题选项重复：${q.options}", q.options.size, q.options.distinct().size)
            assertTrue("第 ${q.id} 题缺少正确答案", q.options.contains(q.correctAnswer))
            assertEquals("第 ${q.id} 题选项数不是 4：${q.options}", 4, q.options.size)
            // 占位符 "—" 只能出现一次，否则同一题会有多个无效选项
            assertTrue("第 ${q.id} 题占位符重复", q.options.count { it == "—" } <= 1)
        }
    }

    @Test
    fun 抽样词池同seed稳定且不重复() {
        val ids = (1..100).map { "w$it" }
        val a = QuizEngine.sampleWordIds(ids, 80, 999L)
        val b = QuizEngine.sampleWordIds(ids, 80, 999L)
        assertEquals(80, a.size)
        assertEquals(a, b)
        assertEquals(a.size, a.distinct().size)
        // 抽的是全库而非固定前 80 个词
        assertNotEquals(ids.take(80), a)
    }

    @Test
    fun 抽样词池尺寸受词库大小限制() {
        assertEquals(5, QuizEngine.sampleWordIds(listOf("a", "b", "c", "d", "e"), 80, 1L).size)
        assertTrue(QuizEngine.sampleWordIds(emptyList(), 80, 1L).isEmpty())
        assertTrue(QuizEngine.sampleWordIds(listOf("a"), 0, 1L).isEmpty())
    }

    @Test
    fun 只有英选中与拼写题型保留音标() {
        val w = wordWithPhone("w1", "abandon", "放弃", "əˈbændən")
        assertTrue(QuizEngine.phoneticFor(QuizMode.EnSelectCn, w).isNotBlank())
        assertTrue(QuizEngine.phoneticFor(QuizMode.Spelling, w).isNotBlank())
        assertEquals("", QuizEngine.phoneticFor(QuizMode.CnSelectEn, w))
        assertEquals("", QuizEngine.phoneticFor(QuizMode.AudioSelect, w))
        assertEquals("", QuizEngine.phoneticFor(QuizMode.AudioSpelling, w))
    }

    @Test
    fun 题目音标随题型生成中选英与听音题不出音标() {
        val words = (1..10).map { wordWithPhone("w$it", "word$it", "释义$it", "fəˈnetɪk") }
        val modes = listOf(
            QuizMode.EnSelectCn,
            QuizMode.CnSelectEn,
            QuizMode.AudioSelect,
            QuizMode.Spelling,
            QuizMode.AudioSpelling,
        )
        modes.forEach { mode ->
            val qs = QuizEngine.generateQuestions(words, 3, mode, emptySet(), 11L)
            assertEquals(3, qs.size)
            qs.forEach { question ->
                assertEquals(mode, question.mode)
                if (mode == QuizMode.EnSelectCn || mode == QuizMode.Spelling) {
                    assertTrue("${mode.label} 应带音标", question.phonetic.isNotBlank())
                } else {
                    assertEquals("${mode.label} 不应带音标", "", question.phonetic)
                }
            }
        }
    }

    @Test
    fun 词库无音标时英选中题也不造音标() {
        val words = (1..5).map { word("w$it", "word$it", "释义$it") }
        val qs = QuizEngine.generateQuestions(words, 3, QuizMode.EnSelectCn, emptySet(), 3L)
        assertTrue(qs.all { it.phonetic.isEmpty() })
    }

    private fun wordWithPhrase(
        id: String,
        head: String,
        cn: String,
        phrase: String?,
        phraseCn: String?,
    ) = WordDetail(
        wordId = id,
        headWord = head,
        usPhone = null,
        ukPhone = null,
        star = 0,
        remMethod = null,
        trans = listOf(TransItem(null, cn)),
        phrases = listOf(PhraseItem(phrase, phraseCn)),
        sentences = emptyList(),
        relWords = emptyList(),
        synos = emptyList(),
        antos = emptyList(),
    )

    private fun phraseWords(count: Int) = (1..count).map {
        wordWithPhrase("w$it", "word$it", "释义$it", "phrase $it", "词组释义$it")
    }

    @Test
    fun 词组英选中题面取词库词组且选项是四个中文释义() {
        val words = phraseWords(10)
        val qs = QuizEngine.generateQuestions(words, 5, QuizMode.PhraseEnSelectCn, seed = 21)
        assertEquals(5, qs.size)
        qs.forEach { q ->
            assertEquals(QuizMode.PhraseEnSelectCn, q.mode)
            val index = q.word.wordId.removePrefix("w").toInt()
            // 题面必须是词库里的词组，不能退化成主词
            assertEquals("phrase $index", q.promptText)
            assertEquals("phrase $index", q.phrase)
            assertEquals("词组释义$index", q.correctAnswer)
            assertEquals(4, q.options.size)
            assertEquals(q.options.size, q.options.distinct().size)
            assertTrue(q.options.contains(q.correctAnswer))
            // 答题后要显示全部选项含义，必须四个选项都有释义
            assertEquals(4, q.optionMeanings.size)
            q.options.forEach { option ->
                assertTrue("选项缺少含义：$option", q.optionMeanings.containsKey(option))
            }
            assertEquals("词组没有音标，词组题不应带音标", "", q.phonetic)
        }
    }

    @Test
    fun 词组中选英题面是中文释义且选项是四个英文词组() {
        val words = phraseWords(10)
        val qs = QuizEngine.generateQuestions(words, 5, QuizMode.PhraseCnSelectEn, seed = 22)
        assertEquals(5, qs.size)
        qs.forEach { q ->
            assertEquals(QuizMode.PhraseCnSelectEn, q.mode)
            val index = q.word.wordId.removePrefix("w").toInt()
            assertEquals("词组释义$index", q.promptText)
            assertEquals("phrase $index", q.correctAnswer)
            assertEquals(4, q.options.size)
            assertTrue(q.options.contains(q.correctAnswer))
            assertEquals(4, q.optionMeanings.size)
            q.options.forEach { option ->
                assertTrue("选项缺少含义：$option", q.optionMeanings.containsKey(option))
            }
        }
    }

    @Test
    fun 词组题跳过占位符与空词组不再退回单词题() {
        // 词库里 p_content/p_cn 为 "—" 或空串的占位行不能当题面，否则会出没有内容的题；
        // 固定词组模式下这些词条直接跳过出题，既不填占位符，也不用单词题顶替
        val words = listOf(
            wordWithPhrase("w1", "word1", "释义1", "—", "—"),
            wordWithPhrase("w2", "word2", "释义2", null, null),
            wordWithPhrase("w3", "word3", "释义3", "  ", "  "),
        )
        val qs = QuizEngine.generateQuestions(words, 3, QuizMode.PhraseEnSelectCn, seed = 23)
        assertTrue("一个有效词组都没有时不出题", qs.isEmpty())
        // 只勾了词组题的随机轮次同样跳过这些词条：不能拿用户没勾的单词题顶替
        val phraseOnlyQs = QuizEngine.generateQuestions(words, 3, null, setOf(QuizMode.PhraseEnSelectCn), seed = 23)
        assertTrue("只勾词组题时无词组的词条直接跳过", phraseOnlyQs.isEmpty())
        // 混抽轮次里按权重抽到的词组题降级成单词题，题量不缩水，也不会出「—」这种占位题
        val mixedQs = QuizEngine.generateQuestions(
            words,
            3,
            null,
            setOf(QuizMode.PhraseEnSelectCn, QuizMode.EnSelectCn),
            seed = 23,
        )
        assertEquals(3, mixedQs.size)
        mixedQs.forEach { q ->
            assertEquals(QuizMode.EnSelectCn, q.mode)
            assertEquals("", q.phrase)
            assertNotEquals("—", q.correctAnswer)
            assertTrue(q.options.none { it == "—" && q.mode.isPhraseMode })
        }
    }

    @Test
    fun 固定词组模式只从有词组的词条出题() {
        val words = listOf(
            word("w1", "word1", "释义1"),
            wordWithPhrase("w2", "word2", "释义2", "phrase 2", "词组释义2"),
            word("w3", "word3", "释义3"),
            wordWithPhrase("w4", "word4", "释义4", "phrase 4", "词组释义4"),
        )
        val qs = QuizEngine.generateQuestions(words, 10, QuizMode.PhraseCnSelectEn, seed = 24)
        assertEquals("只有 2 个词条有词组，就只能出 2 题", 2, qs.size)
        assertTrue(qs.all { it.mode == QuizMode.PhraseCnSelectEn })
        assertEquals(setOf("w2", "w4"), qs.map { it.word.wordId }.toSet())
    }

    @Test
    fun 词组题选项不足时也不补占位符且含义覆盖全部选项() {
        // 只有两个词条带词组：干扰项最多 1 个，绝不能拿「—」凑到 4 个选项
        val words = listOf(
            wordWithPhrase("w1", "word1", "释义1", "phrase 1", "词组释义1"),
            wordWithPhrase("w2", "word2", "释义2", "phrase 2", "词组释义2"),
        )
        val qs = QuizEngine.generateQuestions(words, 2, QuizMode.PhraseEnSelectCn, seed = 26)
        assertEquals(2, qs.size)
        qs.forEach { q ->
            assertTrue("选项里不能出现占位符：${q.options}", q.options.none { it == "—" })
            assertFalse("选项不能为空串：${q.options}", q.options.any { it.isBlank() })
            assertTrue(q.options.contains(q.correctAnswer))
            // 答题后要逐个展示选项含义，含义表必须覆盖全部选项
            assertEquals(q.options.size, q.optionMeanings.size)
            q.options.forEach { option ->
                assertTrue("选项缺少含义：$option", q.optionMeanings.containsKey(option))
            }
            // 英选中题的含义是中文，中文释义不能与正确释义相同
            assertEquals(q.optionMeanings[q.correctAnswer], q.word.phrases.first().content)
        }
    }

    @Test
    fun 词组模式题量提示按可出词组的词条数计算() {
        val words = listOf(
            word("w1", "word1", "释义1"),
            wordWithPhrase("w2", "word2", "释义2", "phrase 2", "词组释义2"),
            wordWithPhrase("w3", "word3", "释义3", "phrase 3", "词组释义3"),
        )
        assertEquals(2, QuizEngine.phraseReadyWordCount(words, QuizMode.PhraseEnSelectCn))
        // 非词组模式退回按词条数计
        assertEquals(3, QuizEngine.phraseReadyWordCount(words, QuizMode.EnSelectCn))
        assertEquals(
            "可用词组仅 2 个，本轮已按 2 题出题",
            QuizEngine.countNoticeFor(2, 20, unit = "词组"),
        )
    }

    @Test
    fun 随机模式下无词组词条降级成单词题不缩水题量() {
        val words = listOf(
            word("w1", "word1", "释义1"),
            word("w2", "word2", "释义2"),
            word("w3", "word3", "释义3"),
        )
        // 混抽时词组题降级为语义相同的英选中，题量不缩水
        val qs = QuizEngine.generateQuestions(
            words,
            3,
            null,
            setOf(QuizMode.PhraseEnSelectCn, QuizMode.EnSelectCn),
            seed = 25,
        )
        assertEquals(3, qs.size)
        assertTrue(qs.all { it.mode == QuizMode.EnSelectCn })
    }

    @Test
    fun 随机模式只勾词组题时无词组词条跳过且不缩成单词题() {
        val words = listOf(
            word("w1", "word1", "释义1"),
            wordWithPhrase("w2", "word2", "释义2", "phrase 2", "词组释义2"),
            wordWithPhrase("w3", "word3", "释义3", "phrase 3", "词组释义3"),
        )
        val qs = QuizEngine.generateQuestions(words, 3, null, setOf(QuizMode.PhraseEnSelectCn), seed = 27)
        assertEquals("w1 没有词组被跳过，只有 w2/w3 出题", 2, qs.size)
        assertTrue(qs.all { it.mode == QuizMode.PhraseEnSelectCn })
        assertEquals(setOf("phrase 2", "phrase 3"), qs.map { it.promptText }.toSet())
    }

    private fun wordWithSentence(
        id: String,
        head: String,
        cn: String,
        sentences: List<SentenceItem>,
    ) = WordDetail(
        wordId = id,
        headWord = head,
        usPhone = "fəˈnetɪk",
        ukPhone = "fəˈnetɪk",
        star = 0,
        remMethod = null,
        trans = listOf(TransItem(null, cn)),
        phrases = emptyList(),
        sentences = sentences,
        relWords = emptyList(),
        synos = emptyList(),
        antos = emptyList(),
    )

    @Test
    fun 例句题优先使用含目标单词的词库例句() {
        val words = (1..6).map { index ->
            wordWithSentence(
                id = "w$index",
                head = "word$index",
                cn = "释义$index",
                sentences = listOf(
                    SentenceItem("Nothing to do with it.", "与它无关。"),
                    SentenceItem("This word$index matters a lot.", "这个 word$index 很重要。"),
                ),
            )
        }
        val qs = QuizEngine.generateQuestions(words, 4, QuizMode.SentenceSelect, seed = 31)
        assertEquals(4, qs.size)
        qs.forEach { q ->
            assertEquals(QuizMode.SentenceSelect, q.mode)
            assertEquals("请听例句，选择正确释义", q.promptText)
            assertEquals(SentenceSource.LIBRARY, q.sentenceSource)
            assertFalse("词库已有例句时不应再等模型", q.sentenceLoading)
            assertEquals("This ${q.word.headWord} matters a lot.", q.sentence)
            assertEquals("这个 ${q.word.headWord} 很重要。", q.sentenceCn)
            // 选项与听音辨意一致：四个中文释义，且不含音标
            assertEquals(4, q.options.size)
            assertTrue(q.options.contains(q.correctAnswer))
            assertEquals("", q.phonetic)
        }
    }

    @Test
    fun 词库没有含目标词的例句时标记为待生成() {
        val words = listOf(
            wordWithSentence(
                id = "w1",
                head = "abandon",
                cn = "放弃",
                sentences = listOf(SentenceItem("Nothing here at all.", "这里什么都没有。")),
            ),
            word("w2", "stake", "股份"),
            word("w3", "onion", "洋葱"),
        )
        val qs = QuizEngine.generateQuestions(words, 3, QuizMode.SentenceSelect, seed = 32)
        assertEquals(3, qs.size)
        qs.forEach { q ->
            // 不含目标词的例句对这道题没有意义，必须交给本地模型重新生成
            assertEquals(SentenceSource.NONE, q.sentenceSource)
            assertTrue("缺少可用例句时应标记为待生成", q.sentenceLoading)
            assertEquals(null, q.sentence)
            assertEquals(null, q.sentenceCn)
            assertFalse(q.sentenceFailed)
        }
    }

    @Test
    fun 例句题不参与词组题判定且不被降级() {
        val words = (1..5).map { word("w$it", "word$it", "释义$it") }
        val qs = QuizEngine.generateQuestions(words, 5, null, setOf(QuizMode.SentenceSelect), seed = 33)
        assertEquals(5, qs.size)
        assertTrue(qs.all { it.mode == QuizMode.SentenceSelect })
    }
}
