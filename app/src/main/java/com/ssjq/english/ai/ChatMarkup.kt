package com.ssjq.english.ai

import kotlin.math.ceil

/**
 * 一条模型输出拆分出的思考与正文。
 *
 * [thinking] 为 null 表示这条消息没有思考内容；[thinkingOpen] 为 true 表示
 * 思考块还没有闭合，即模型此刻仍在思考，界面上要显示「思考中」。
 */
data class MessageParts(
    val thinking: String?,
    val answer: String,
    val thinkingOpen: Boolean,
)

/**
 * 思考标签解析。
 *
 * 参考 llama.cpp 的 `common_chat_msg.reasoning_content`：推理内容与正式回答在
 * 数据层就分开存放，界面拿到的不再是一段混着标签的纯文本。
 *
 * 兼容这几种写法：
 * - `思考过程答案`（Qwen3 默认格式）
 * - `<thinking>…</thinking>`、`<thought>…</thought>`
 * - 只有闭合标签 `思考内容<｜end▁of▁thinking｜>答案`：提示词里预填了 `thinking` 时，
 *   模型认为自己在思考块内，只会补一个闭合标记
 * - 生成中途只有开标签：视为思考进行中
 */
object ThinkBlockParser {

    /** 匹配成对的思考标签，允许标签内带属性与空白 */
    private val TAG = Regex(
        "<\\s*/?\\s*(?:think|thinking|thought|思考)\\s*[^<>]{0,32}>",
        RegexOption.IGNORE_CASE,
    )

    fun split(raw: String): MessageParts {
        if (raw.isEmpty()) return MessageParts(null, "", false)
        val matches = TAG.findAll(raw).toList()
        if (matches.isEmpty()) return MessageParts(null, raw, false)

        val thinking = StringBuilder()
        val answer = StringBuilder()
        var inThink = false
        var thinkingOpen = false
        var sawOpen = false
        var cursor = 0

        matches.forEach { match ->
            val chunk = raw.substring(cursor, match.range.first)
            if (inThink) thinking.append(chunk) else answer.append(chunk)
            cursor = match.range.last + 1

            val closing = match.value.trimStart('<').trimStart().startsWith("/")
            if (closing) {
                // 孤立的闭合标签：此前收到的文本其实整段都属于思考内容
                if (!sawOpen && !inThink) {
                    thinking.append(answer)
                    answer.clear()
                    sawOpen = true
                }
                inThink = false
                thinkingOpen = false
            } else {
                inThink = true
                thinkingOpen = true
                sawOpen = true
            }
        }

        val tail = raw.substring(cursor)
        if (inThink) thinking.append(tail) else answer.append(tail)

        if (!sawOpen) return MessageParts(null, raw, false)
        val thought = thinking.toString().trim()
        return MessageParts(
            thinking = thought.ifEmpty { null },
            answer = answer.toString().trim(),
            thinkingOpen = thinkingOpen,
        )
    }

    /** 正文与思考内容都能直接被界面使用，这里给出「是否还有可见内容」的判断 */
    fun hasVisibleContent(parts: MessageParts): Boolean =
        !parts.answer.isBlank() || !parts.thinking.isNullOrBlank()
}

/** Markdown 块级元素，界面按块的类型分别排版 */
sealed interface MarkdownBlock {

    data class Paragraph(val text: String) : MarkdownBlock

    data class Heading(val level: Int, val text: String) : MarkdownBlock

    data class BulletList(val items: List<String>) : MarkdownBlock

    data class OrderedList(val items: List<IndexedItem>) : MarkdownBlock

    data class IndexedItem(val number: Int, val text: String)

    data class CodeBlock(val language: String, val code: String) : MarkdownBlock

    data class Quote(val text: String) : MarkdownBlock

    /** 分隔线 `---` */
    data object Divider : MarkdownBlock
}

/**
 * 轻量 Markdown 解析。
 *
 * 本地小模型最常见的输出就是「标题 + 列表 + 代码块」，这里只覆盖这些块级语法，
 * 不做完整 CommonMark 兼容；未知语法一律按普通段落显示，不会丢内容。
 * 未闭合的代码围栏按代码块处理，这样流式输出过程中排版不会来回跳。
 */
object MarkdownParser {

    private val FENCE = Regex("^\\s*(`{3,}|~{3,})\\s*([A-Za-z0-9+#._-]*)\\s*$")
    private val HEADING = Regex("^\\s*(#{1,6})\\s+(.*)$")
    private val BULLET = Regex("^\\s*[-*+]\\s+(.*)$")
    private val ORDERED = Regex("^\\s*(\\d{1,3})[.)]\\s+(.*)$")
    private val DIVIDER = Regex("^\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*$")
    private val QUOTE = Regex("^\\s*>\\s?(.*)$")

    fun parse(text: String): List<MarkdownBlock> {
        if (text.isBlank()) return emptyList()
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        val paragraph = StringBuilder()
        var bullets = mutableListOf<String>()
        var ordered = mutableListOf<MarkdownBlock.IndexedItem>()
        var quote = StringBuilder()

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks += MarkdownBlock.Paragraph(paragraph.toString().trim())
                paragraph.setLength(0)
            }
        }

        fun flushBullets() {
            if (bullets.isNotEmpty()) {
                blocks += MarkdownBlock.BulletList(bullets.toList())
                bullets = mutableListOf()
            }
        }

        fun flushOrdered() {
            if (ordered.isNotEmpty()) {
                blocks += MarkdownBlock.OrderedList(ordered.toList())
                ordered = mutableListOf()
            }
        }

        fun flushQuote() {
            if (quote.isNotEmpty()) {
                blocks += MarkdownBlock.Quote(quote.toString().trim())
                quote.setLength(0)
            }
        }

        fun flushAll() {
            flushParagraph()
            flushBullets()
            flushOrdered()
            flushQuote()
        }

        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val fence = FENCE.find(line)
            if (fence != null) {
                flushAll()
                val marker = fence.groupValues[1]
                val language = fence.groupValues[2]
                val code = StringBuilder()
                index++
                while (index < lines.size) {
                    val current = lines[index]
                    val closing = FENCE.find(current)
                    if (closing != null && closing.groupValues[1].firstOrNull() == marker.firstOrNull()) {
                        break
                    }
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(current)
                    index++
                }
                blocks += MarkdownBlock.CodeBlock(language, code.toString().trimEnd())
                index++
                continue
            }

            val heading = HEADING.find(line)
            if (heading != null) {
                flushAll()
                blocks += MarkdownBlock.Heading(
                    level = heading.groupValues[1].length,
                    text = heading.groupValues[2].trim(),
                )
                index++
                continue
            }

            if (DIVIDER.matches(line)) {
                flushAll()
                blocks += MarkdownBlock.Divider
                index++
                continue
            }

            val bullet = BULLET.find(line)
            if (bullet != null) {
                flushParagraph()
                flushOrdered()
                flushQuote()
                bullets += bullet.groupValues[1].trim()
                index++
                continue
            }

            val orderedItem = ORDERED.find(line)
            if (orderedItem != null) {
                flushParagraph()
                flushBullets()
                flushQuote()
                ordered += MarkdownBlock.IndexedItem(
                    number = orderedItem.groupValues[1].toIntOrNull() ?: (ordered.size + 1),
                    text = orderedItem.groupValues[2].trim(),
                )
                index++
                continue
            }

            val quoted = QUOTE.find(line)
            if (quoted != null) {
                flushParagraph()
                flushBullets()
                flushOrdered()
                if (quote.isNotEmpty()) quote.append('\n')
                quote.append(quoted.groupValues[1].trim())
                index++
                continue
            }

            if (line.isBlank()) {
                flushAll()
                index++
                continue
            }

            flushBullets()
            flushOrdered()
            flushQuote()
            if (paragraph.isNotEmpty()) paragraph.append('\n')
            paragraph.append(line.trim())
            index++
        }

        flushAll()
        return blocks
    }

    /** 文本里是否含有需要按代码块展示的内容，界面据此决定是否启用等宽字号 */
    fun hasCodeBlock(text: String): Boolean = parse(text).any { it is MarkdownBlock.CodeBlock }
}

/**
 * 生成 token 数的近似估算。
 *
 * 原生层目前只回传文本片段，拿不到逐 token 计数；这里按「中日韩字符 1 字≈1 token、
 * 其余字符 3.6 个≈1 token」折算，对中文回答的偏差通常在 10% 以内，
 * 足以支撑界面上的速度与上下文占用提示。数值在界面上统一带 ≈ 前缀。
 */
object TokenEstimator {

    /** 非中日韩字符折算成一个 token 所需的平均字符数 */
    private const val CHARS_PER_TOKEN = 3.6

    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var wide = 0
        var narrow = 0
        text.forEach { ch ->
            if (isWide(ch)) wide++ else narrow++
        }
        return wide + ceil(narrow / CHARS_PER_TOKEN).toInt()
    }

    /** 中日韩统一表意文字与常见全角标点按一字一 token 计 */
    private fun isWide(ch: Char): Boolean {
        val code = ch.code
        return code in 0x3000..0x303F || // 中文标点
            code in 0x3040..0x30FF || // 日文假名
            code in 0x3400..0x4DBF || // 扩展 A
            code in 0x4E00..0x9FFF || // 基本汉字
            code in 0xF900..0xFAFF || // 兼容汉字
            code in 0xFF00..0xFFEF // 全角字符
    }
}
