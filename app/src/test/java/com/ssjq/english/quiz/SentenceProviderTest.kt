package com.ssjq.english.quiz

import com.ssjq.english.ai.embed.EmbeddedTipPolicy
import com.ssjq.english.data.SentenceItem
import com.ssjq.english.data.TransItem
import com.ssjq.english.data.WordDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceProviderTest {

    private fun word(head: String, sentences: List<SentenceItem>) = WordDetail(
        wordId = "w1",
        headWord = head,
        usPhone = null,
        ukPhone = null,
        star = 0,
        remMethod = null,
        trans = listOf(TransItem(null, "释义")),
        phrases = emptyList(),
        sentences = sentences,
        relWords = emptyList(),
        synos = emptyList(),
        antos = emptyList(),
    )

    @Test
    fun 含目标词的独立单词才算命中() {
        assertTrue(SentenceProvider.containsWord("They abandon the plan.", "abandon"))
        assertTrue(SentenceProvider.containsWord("Abandon it now.", "ABANDON"))
        assertTrue(SentenceProvider.containsWord("Don't abandon, please.", "abandon"))
        // concert 里的 cert 不是独立单词
        assertFalse(SentenceProvider.containsWord("We went to the concert.", "cert"))
        // 词形变化不算命中，朗读出来对不上目标词
        assertFalse(SentenceProvider.containsWord("They abandoned the plan.", "abandon"))
    }

    @Test
    fun 空词头或空文本不命中() {
        assertFalse(SentenceProvider.containsWord("Anything", ""))
        assertFalse(SentenceProvider.containsWord("", "abandon"))
        assertFalse(SentenceProvider.containsWord("Anything", "   "))
    }

    @Test
    fun 词库例句只取含目标词的那一条() {
        val detail = word(
            "abandon",
            listOf(
                SentenceItem("Nothing relevant here.", "无关。"),
                SentenceItem("They had to abandon the car.", "他们不得不弃车。"),
                SentenceItem("They abandon everything.", "他们放弃一切。"),
            ),
        )
        val picked = SentenceProvider.librarySentence(detail)
        assertEquals("They had to abandon the car.", picked?.content)
        assertEquals("他们不得不弃车。", picked?.cn)
    }

    @Test
    fun 词库例句跳过空串占位符与过短片段() {
        val detail = word(
            "abandon",
            listOf(
                SentenceItem(null, null),
                SentenceItem("   ", "空"),
                SentenceItem("—", "占位"),
                SentenceItem("abandon", "太短"),
            ),
        )
        assertNull(SentenceProvider.librarySentence(detail))
    }

    @Test
    fun 词库没有含目标词的例句时返回空() {
        val detail = word("abandon", listOf(SentenceItem("Nothing relevant here.", "无关。")))
        assertNull(SentenceProvider.librarySentence(detail))
    }

    @Test
    fun 空词头不取任何例句() {
        val detail = word("  ", listOf(SentenceItem("Anything at all here.", "随便。")))
        assertNull(SentenceProvider.librarySentence(detail))
    }

    @Test
    fun 例句可用性要求长度含目标词且不含中文() {
        assertTrue(SentenceProvider.isUsableSentence("They abandon the plan.", "abandon"))
        assertFalse("过短的片段读不出完整意思", SentenceProvider.isUsableSentence("abandon", "abandon"))
        assertFalse("不含目标词", SentenceProvider.isUsableSentence("They leave the plan.", "abandon"))
        assertFalse("带中文的行是模型解释", SentenceProvider.isUsableSentence("They abandon 放弃 it.", "abandon"))
    }

    @Test
    fun 模型输出按行挑出第一条例句() {
        val raw = "好的，下面是例句：\nThey abandon the plan.\nAnother abandon line."
        assertEquals("They abandon the plan.", SentenceProvider.sanitizeGenerated(raw, "abandon"))
    }

    @Test
    fun 模型输出里的思考块与围栏被清掉() {
        val raw = "<think>先想一下</think>\n```\nThey abandon the plan.\n```"
        assertEquals("They abandon the plan.", SentenceProvider.sanitizeGenerated(raw, "abandon"))
    }

    @Test
    fun 模型输出带引号与编号时去掉前缀() {
        val raw = "1. \"They abandon the plan.\""
        assertEquals("They abandon the plan.", SentenceProvider.sanitizeGenerated(raw, "abandon"))
    }

    @Test
    fun 模型输出挑不出例句时返回空串() {
        assertEquals("", SentenceProvider.sanitizeGenerated("抱歉，我无法生成。", "abandon"))
        assertEquals("", SentenceProvider.sanitizeGenerated("They leave the plan.", "abandon"))
        assertEquals("", SentenceProvider.sanitizeGenerated("", "abandon"))
    }

    @Test
    fun 超长输出不当作例句() {
        val long = "They " + "really ".repeat(60) + "abandon it."
        assertTrue(long.length > EmbeddedTipPolicy.SENTENCE_MAX_CHARS)
        assertEquals("", SentenceProvider.sanitizeGenerated(long, "abandon"))
        assertFalse(SentenceProvider.isUsableSentence(long, "abandon"))
    }
}
