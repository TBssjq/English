package com.ssjq.english.ai.embed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** 嵌入式提示的纯规则测试：缓存键稳定、跨天失效、文案清洗与上限 */
class EmbeddedTipPolicyTest {

    @Test
    fun homeKeyChangesAcrossDays() {
        val day1 = EmbeddedTipPolicy.dayStamp(0L, ZoneId.of("Asia/Shanghai"))
        val day2 = EmbeddedTipPolicy.dayStamp(86_400_000L, ZoneId.of("Asia/Shanghai"))
        assertNotEquals(day1, day2)
        assertNotEquals(
            EmbeddedTipPolicy.homeKey("cet4", day1, 3, 2, 10),
            EmbeddedTipPolicy.homeKey("cet4", day2, 3, 2, 10),
        )
    }

    @Test
    fun homeKeyReusesCacheInsideSameBucket() {
        val day = EmbeddedTipPolicy.dayStamp(0L, ZoneId.of("Asia/Shanghai"))
        // 同一档位内的数量变化不重新生成，避免每答一个词都触发推理
        assertEquals(
            EmbeddedTipPolicy.homeKey("cet4", day, 1, 1, 1),
            EmbeddedTipPolicy.homeKey("cet4", day, 5, 5, 5),
        )
        assertEquals(
            EmbeddedTipPolicy.homeKey("cet4", day, 6, 6, 6),
            EmbeddedTipPolicy.homeKey("cet4", day, 20, 20, 50),
        )
        // 词库不同仍是不同键
        assertNotEquals(
            EmbeddedTipPolicy.homeKey("cet4", day, 3, 3, 3),
            EmbeddedTipPolicy.homeKey("cet6", day, 3, 3, 3),
        )
    }

    @Test
    fun homeKeyChangesWhenAnyMetricCrossesBucket() {
        val day = EmbeddedTipPolicy.dayStamp(0L, ZoneId.of("Asia/Shanghai"))
        val base = EmbeddedTipPolicy.homeKey("cet4", day, 0, 0, 0)
        // 待复习跨档
        assertNotEquals(base, EmbeddedTipPolicy.homeKey("cet4", day, 1, 0, 0))
        assertNotEquals(
            EmbeddedTipPolicy.homeKey("cet4", day, 5, 0, 0),
            EmbeddedTipPolicy.homeKey("cet4", day, 6, 0, 0),
        )
        assertNotEquals(
            EmbeddedTipPolicy.homeKey("cet4", day, 20, 0, 0),
            EmbeddedTipPolicy.homeKey("cet4", day, 21, 0, 0),
        )
        // 错题跨档
        assertNotEquals(base, EmbeddedTipPolicy.homeKey("cet4", day, 0, 1, 0))
        assertNotEquals(
            EmbeddedTipPolicy.homeKey("cet4", day, 0, 5, 0),
            EmbeddedTipPolicy.homeKey("cet4", day, 0, 6, 0),
        )
        // 剩余目标跨档
        assertNotEquals(base, EmbeddedTipPolicy.homeKey("cet4", day, 0, 0, 1))
        assertNotEquals(
            EmbeddedTipPolicy.homeKey("cet4", day, 0, 0, 5),
            EmbeddedTipPolicy.homeKey("cet4", day, 0, 0, 6),
        )
    }

    @Test
    fun bucketsSplitAtDocumentedBoundaries() {
        assertEquals("0", EmbeddedTipPolicy.countBucket(0))
        assertEquals("0", EmbeddedTipPolicy.countBucket(-3))
        assertEquals("1-5", EmbeddedTipPolicy.countBucket(1))
        assertEquals("1-5", EmbeddedTipPolicy.countBucket(5))
        assertEquals("6-20", EmbeddedTipPolicy.countBucket(6))
        assertEquals("6-20", EmbeddedTipPolicy.countBucket(20))
        assertEquals("20+", EmbeddedTipPolicy.countBucket(21))

        assertEquals("0", EmbeddedTipPolicy.goalBucket(0))
        assertEquals("1-5", EmbeddedTipPolicy.goalBucket(1))
        assertEquals("1-5", EmbeddedTipPolicy.goalBucket(5))
        assertEquals("5+", EmbeddedTipPolicy.goalBucket(6))
    }

    @Test
    fun wordKeyIsStableAndSplitsBooks() {
        assertEquals(
            EmbeddedTipPolicy.wordKey("cet4", "w1"),
            EmbeddedTipPolicy.wordKey("cet4", "w1"),
        )
        assertNotEquals(
            EmbeddedTipPolicy.wordKey("cet4", "w1"),
            EmbeddedTipPolicy.wordKey("cet6", "w1"),
        )
        // 键里的分隔符被替换，避免不同词库拼出同一个键
        assertNotEquals(
            EmbeddedTipPolicy.wordKey("a|b", "c"),
            EmbeddedTipPolicy.wordKey("a", "b|c"),
        )
    }

    @Test
    fun wrongKeyIgnoresUserAnswerButKeepsCorrectAnswer() {
        assertEquals(
            EmbeddedTipPolicy.wrongKey("cet4", "w1", "apple"),
            EmbeddedTipPolicy.wrongKey("cet4", "w1", "apple"),
        )
        assertNotEquals(
            EmbeddedTipPolicy.wrongKey("cet4", "w1", "apple"),
            EmbeddedTipPolicy.wrongKey("cet4", "w1", "apply"),
        )
    }

    @Test
    fun sanitizeRemovesThinkingAndMarkdown() {
        val raw = "<think>先想想</think>**提示：** 先记词根 -spect-，表示看。"
        val cleaned = EmbeddedTipPolicy.sanitize(raw, EmbeddedTipPolicy.HOME_MAX_CHARS)
        assertFalse(cleaned.contains("think"))
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.startsWith("提示："))
        assertTrue(cleaned.contains("spect"))
    }

    @Test
    fun sanitizeTrimsLongTextAtSentence() {
        val raw = "先记住词根再看例句。剩下的部分会被截掉。"
        // 上限落在第一句之后、第二句中间，应当在句末标点处收尾
        val cleaned = EmbeddedTipPolicy.sanitize(raw, 12)
        assertTrue(cleaned.length <= 12)
        assertTrue(cleaned.endsWith("。"))
        assertFalse(cleaned.contains("截掉"))
    }

    @Test
    fun wordTipKeepsLineBreakBeforeConfusablePart() {
        val cleaned = EmbeddedTipPolicy.sanitizeFor(
            EmbeddedTipKind.WORD_DETAIL,
            "助记：把它拆成 ad + apt。易混：adapt 是适应。",
        )
        assertTrue(cleaned.contains("\n易混："))
    }

    @Test
    fun isUsableRejectsBlankAndPunctuationOnly() {
        assertFalse(EmbeddedTipPolicy.isUsable("   "))
        assertFalse(EmbeddedTipPolicy.isUsable("。。。，"))
        assertTrue(EmbeddedTipPolicy.isUsable("多读例句"))
    }

    @Test
    fun pruneKeepsNewestEntries() {
        val entries = (1..5).map {
            EmbeddedTipEntry(
                key = "k$it",
                kind = EmbeddedTipKind.HOME_DAILY.name,
                text = "文本内容 $it",
                day = "2026-12-05",
                createdAt = it.toLong(),
            )
        }
        val kept = EmbeddedTipPolicy.prune(entries, maxEntries = 2)
        assertEquals(2, kept.size)
        assertEquals("k5", kept[0].key)
        assertEquals("k4", kept[1].key)
    }

    @Test
    fun limitsGrowFromHomeToAsk() {
        assertTrue(EmbeddedTipPolicy.WRONG_MAX_CHARS < EmbeddedTipPolicy.WORD_MAX_CHARS)
        assertTrue(EmbeddedTipPolicy.HOME_MAX_CHARS < EmbeddedTipPolicy.WORD_MAX_CHARS)
        assertTrue(EmbeddedTipPolicy.WORD_MAX_CHARS < EmbeddedTipPolicy.ANSWER_MAX_CHARS)
    }

    @Test
    fun phraseKeySeparatesWordAndBook() {
        assertEquals(
            EmbeddedTipPolicy.phraseKey("cet4", "w1"),
            EmbeddedTipPolicy.phraseKey("cet4", "w1"),
        )
        assertNotEquals(
            EmbeddedTipPolicy.phraseKey("cet4", "w1"),
            EmbeddedTipPolicy.phraseKey("cet6", "w1"),
        )
        // 短语提示与单词助记分开缓存，避免互相覆盖
        assertNotEquals(
            EmbeddedTipPolicy.phraseKey("cet4", "w1"),
            EmbeddedTipPolicy.wordKey("cet4", "w1"),
        )
    }

    @Test
    fun quizPlanKeyRefreshesAcrossDays() {
        assertNotEquals(
            EmbeddedTipPolicy.quizPlanKey("cet4", "2026-12-05"),
            EmbeddedTipPolicy.quizPlanKey("cet4", "2026-12-06"),
        )
        assertNotEquals(
            EmbeddedTipPolicy.quizPlanKey("cet4", "2026-12-05"),
            EmbeddedTipPolicy.quizPlanKey("cet6", "2026-12-05"),
        )
    }

    @Test
    fun sessionKeySplitsByQuestionCount() {
        assertEquals(
            EmbeddedTipPolicy.sessionKey("cet4", "2026-12-05", 20),
            EmbeddedTipPolicy.sessionKey("cet4", "2026-12-05", 20),
        )
        // 题量不同视为不同一次测验，复盘内容不能复用
        assertNotEquals(
            EmbeddedTipPolicy.sessionKey("cet4", "2026-12-05", 20),
            EmbeddedTipPolicy.sessionKey("cet4", "2026-12-05", 50),
        )
    }

    @Test
    fun phraseTipIsTruncatedToSingleSentence() {
        val raw = "give up 表示放弃，常用于放弃某个计划。后面这句是多余的解释，不应保留。"
        val cleaned = EmbeddedTipPolicy.sanitizeFor(EmbeddedTipKind.PHRASE_DETAIL, raw)
        assertTrue(cleaned.length <= EmbeddedTipPolicy.PHRASE_MAX_CHARS)
        assertTrue(cleaned.endsWith("。"))
    }

    @Test
    fun planAndSummaryTipsKeepOneLine() {
        val plan = EmbeddedTipPolicy.sanitizeFor(
            EmbeddedTipKind.QUIZ_PLAN,
            "建议今天先练拼写测试。\n再练听音辨意。",
        )
        assertEquals(1, plan.lines().count { it.isNotBlank() })
        assertTrue(plan.length <= EmbeddedTipPolicy.PLAN_MAX_CHARS)

        val summary = EmbeddedTipPolicy.sanitizeFor(
            EmbeddedTipKind.SESSION_SUMMARY,
            "先复述错题里的三个词，再开启新一轮听音辨意。",
        )
        assertTrue(summary.length <= EmbeddedTipPolicy.SUMMARY_MAX_CHARS)
    }

    @Test
    fun perKindLimitsCoverNewKinds() {
        assertEquals(EmbeddedTipPolicy.PHRASE_MAX_CHARS, EmbeddedTipPolicy.maxChars(EmbeddedTipKind.PHRASE_DETAIL))
        assertEquals(EmbeddedTipPolicy.PLAN_MAX_CHARS, EmbeddedTipPolicy.maxChars(EmbeddedTipKind.QUIZ_PLAN))
        assertEquals(EmbeddedTipPolicy.SUMMARY_MAX_CHARS, EmbeddedTipPolicy.maxChars(EmbeddedTipKind.SESSION_SUMMARY))
        assertEquals(EmbeddedTipPolicy.PLAN_TIMEOUT_MILLIS, EmbeddedTipPolicy.timeoutMillis(EmbeddedTipKind.QUIZ_PLAN))
        assertEquals(
            EmbeddedTipPolicy.SUMMARY_TIMEOUT_MILLIS,
            EmbeddedTipPolicy.timeoutMillis(EmbeddedTipKind.SESSION_SUMMARY),
        )
        // 例句听力题的三个上限必须接进按种类分发的分支，否则会退回默认值，长例句读不完
        assertEquals(EmbeddedTipPolicy.SENTENCE_MAX_CHARS, EmbeddedTipPolicy.maxChars(EmbeddedTipKind.SENTENCE_GEN))
        assertEquals(EmbeddedTipPolicy.SENTENCE_MAX_TOKENS, EmbeddedTipPolicy.maxTokens(EmbeddedTipKind.SENTENCE_GEN))
        assertEquals(
            EmbeddedTipPolicy.SENTENCE_TIMEOUT_MILLIS,
            EmbeddedTipPolicy.timeoutMillis(EmbeddedTipKind.SENTENCE_GEN),
        )
        // 一句话的例句用不到长文的字数额度，但超时必须落在出题节奏能接受的范围
        assertTrue(EmbeddedTipPolicy.SENTENCE_MAX_CHARS < EmbeddedTipPolicy.WORD_MAX_CHARS)
        assertTrue(EmbeddedTipPolicy.SENTENCE_MAX_TOKENS < EmbeddedTipPolicy.WORD_MAX_TOKENS)
        assertTrue(EmbeddedTipPolicy.SENTENCE_TIMEOUT_MILLIS > EmbeddedTipPolicy.WRONG_TIMEOUT_MILLIS)
        assertTrue(EmbeddedTipPolicy.SENTENCE_TIMEOUT_MILLIS < EmbeddedTipPolicy.PHRASE_TIMEOUT_MILLIS)
        // 更长的提示必须有更长的超时时间，否则小模型来不及产出
        assertTrue(
            EmbeddedTipPolicy.timeoutMillis(EmbeddedTipKind.PHRASE_DETAIL) >
                EmbeddedTipPolicy.timeoutMillis(EmbeddedTipKind.QUIZ_PLAN),
        )
    }

    @Test
    fun sentenceKeyIsStableAndSplitsBooks() {
        assertEquals(
            EmbeddedTipPolicy.sentenceKey("cet4", "w1"),
            EmbeddedTipPolicy.sentenceKey("cet4", "w1"),
        )
        assertNotEquals(
            EmbeddedTipPolicy.sentenceKey("cet4", "w1"),
            EmbeddedTipPolicy.sentenceKey("cet6", "w1"),
        )
        assertNotEquals(
            EmbeddedTipPolicy.sentenceKey("cet4", "w1"),
            EmbeddedTipPolicy.sentenceKey("cet4", "w2"),
        )
        // 例句缓存与单词助记/短语提示分开，避免互相覆盖
        assertNotEquals(
            EmbeddedTipPolicy.sentenceKey("cet4", "w1"),
            EmbeddedTipPolicy.wordKey("cet4", "w1"),
        )
        assertNotEquals(
            EmbeddedTipPolicy.sentenceKey("cet4", "w1"),
            EmbeddedTipPolicy.phraseKey("cet4", "w1"),
        )
    }
}
