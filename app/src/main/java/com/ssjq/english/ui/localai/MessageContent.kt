package com.ssjq.english.ui.localai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ssjq.english.ai.MarkdownBlock
import com.ssjq.english.ai.MarkdownParser
import com.ssjq.english.ai.MessageParts

/**
 * 助手消息正文：可折叠的思考过程 + Markdown 排版后的回答。
 *
 * 思考区参考 llama.cpp `reasoning_content` 的分离思路：思考内容不再混进正文，
 * 而是单独一块可折叠区域，生成中自动展开并提示「思考中」，生成结束后自动收起，
 * 用户随时可以手动展开回看。
 */
@Composable
fun AssistantMessageBody(
    parts: MessageParts,
    textColor: Color,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
) {
    // 思考区是否仍在输出：既要求文本里没有闭合标签，也要求这一轮生成还没结束
    val thinkingRunning = streaming && parts.thinkingOpen
    var manualExpanded by remember(parts.thinking) { mutableStateOf<Boolean?>(null) }
    // 思考进行中默认展开让用户看到进度，生成结束自动收起把视线还给回答
    val expanded = manualExpanded ?: thinkingRunning

    Column(modifier = modifier) {
        val thinking = parts.thinking
        if (thinking != null) {
            ThinkingSection(
                text = thinking,
                running = thinkingRunning,
                expanded = expanded,
                onToggle = { manualExpanded = !expanded },
            )
            if (parts.answer.isNotBlank()) Spacer(Modifier.height(8.dp))
        }
        if (parts.answer.isNotBlank()) {
            MarkdownContent(text = parts.answer, textColor = textColor)
        } else if (thinking == null) {
            Text(
                text = if (streaming) "正在生成…" else "（没有返回内容）",
                style = MaterialTheme.typography.bodyMedium,
                color = textColor.copy(alpha = 0.7f),
            )
        } else if (!streaming) {
            // 思考占满长度上限、正文被截断是最常见的空正文原因，给一句可操作提示
            Text(
                text = "本轮只输出了思考内容，回答被长度上限截断。可展开上方查看思路，或把问题问得更具体后重试。",
                style = MaterialTheme.typography.bodySmall,
                color = textColor.copy(alpha = 0.7f),
                lineHeight = 18.sp,
            )
        }
    }
}

/** 折叠条：左侧「思考过程 · 字数」，右侧箭头，点击切换展开 */
@Composable
private fun ThinkingSection(
    text: String,
    running: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "thinking-arrow",
    )
    val accent = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(
                        color = if (running) MaterialTheme.colorScheme.primary else accent.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(3.dp),
                    ),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = buildString {
                    append(if (running) "思考中" else "思考过程")
                    append(" · ")
                    append(text.length)
                    append(" 字")
                },
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "收起思考过程" else "展开思考过程",
                tint = accent,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(rotation),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp)
                    .background(accent.copy(alpha = 0.06f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    text = text.trim(),
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

/** Markdown 正文渲染：标题、列表、引用、分隔线、代码块与行内样式 */
@Composable
fun MarkdownContent(
    text: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text) { MarkdownParser.parse(text) }
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val linkColor = MaterialTheme.colorScheme.primary

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> Text(
                    text = inline(block.text, textColor, linkColor, codeBackground),
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium
                        2 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.bodyMedium
                    },
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                )

                is MarkdownBlock.Paragraph -> Text(
                    text = inline(block.text, textColor, linkColor, codeBackground),
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor,
                    lineHeight = 21.sp,
                )

                is MarkdownBlock.BulletList -> Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    block.items.forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor.copy(alpha = 0.7f),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = inline(item, textColor, linkColor, codeBackground),
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                lineHeight = 21.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MarkdownBlock.OrderedList -> Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    block.items.forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "${item.number}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor.copy(alpha = 0.7f),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = inline(item.text, textColor, linkColor, codeBackground),
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                lineHeight = 21.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MarkdownBlock.Quote -> Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(2.dp)),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = inline(block.text, textColor.copy(alpha = 0.85f), linkColor, codeBackground),
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor.copy(alpha = 0.85f),
                        lineHeight = 21.sp,
                        modifier = Modifier.weight(1f),
                    )
                }

                MarkdownBlock.Divider -> HorizontalDivider(
                    color = textColor.copy(alpha = 0.15f),
                    thickness = 1.dp,
                )

                is MarkdownBlock.CodeBlock -> CodeBlockCard(
                    language = block.language,
                    code = block.code,
                    background = codeBackground,
                    textColor = textColor,
                )
            }
        }
    }
}

/** 代码块：语言标签 + 一键复制，超宽时横向滚动，不破坏气泡宽度 */
@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    background: Color,
    textColor: Color,
) {
    val context = LocalContext.current
    var copied by remember(code) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(background, RoundedCornerShape(8.dp))
            .padding(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = language.ifBlank { "code" },
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.6f),
                fontFamily = FontFamily.Monospace,
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clickable {
                        copyToClipboard(context, code)
                        copied = true
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "复制代码",
                    tint = textColor.copy(alpha = 0.6f),
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (copied) "已复制" else "复制",
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.6f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = code,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = textColor,
            softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("AI 代码", text))
    }
}

/** 行内 Markdown：`code`、**粗体**、*斜体*、~~删除线~~、[文字](链接) */
private fun inline(
    text: String,
    color: Color,
    linkColor: Color,
    codeBackground: Color,
): AnnotatedString = buildAnnotatedString {
    var index = 0
    fun appendStyled(style: SpanStyle, raw: String) {
        pushStyle(style)
        append(raw)
        pop()
    }

    while (index < text.length) {
        val rest = text.substring(index)
        when {
            rest.startsWith("`") -> {
                val end = rest.indexOf('`', startIndex = 1)
                if (end > 1) {
                    appendStyled(
                        SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground),
                        rest.substring(1, end),
                    )
                    index += end + 1
                } else {
                    append('`')
                    index++
                }
            }

            rest.startsWith("**") -> {
                val end = rest.indexOf("**", startIndex = 2)
                if (end > 2) {
                    appendStyled(SpanStyle(fontWeight = FontWeight.Bold), rest.substring(2, end))
                    index += end + 2
                } else {
                    append("**")
                    index += 2
                }
            }

            rest.startsWith("~~") -> {
                val end = rest.indexOf("~~", startIndex = 2)
                if (end > 2) {
                    appendStyled(
                        SpanStyle(textDecoration = TextDecoration.LineThrough),
                        rest.substring(2, end),
                    )
                    index += end + 2
                } else {
                    append("~~")
                    index += 2
                }
            }

            rest.startsWith("[") -> {
                val labelEnd = rest.indexOf(']')
                val urlStart = if (labelEnd > 0) rest.indexOf('(', labelEnd) else -1
                val urlEnd = if (urlStart > 0) rest.indexOf(')', urlStart) else -1
                if (labelEnd > 0 && urlStart == labelEnd + 1 && urlEnd > urlStart) {
                    val label = rest.substring(1, labelEnd)
                    appendStyled(
                        SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                        label,
                    )
                    index += urlEnd + 1
                } else {
                    append('[')
                    index++
                }
            }

            rest.startsWith("*") || rest.startsWith("_") -> {
                val marker = rest[0]
                val end = rest.indexOf(marker, startIndex = 1)
                if (end > 1) {
                    appendStyled(SpanStyle(fontStyle = FontStyle.Italic), rest.substring(1, end))
                    index += end + 1
                } else {
                    append(marker)
                    index++
                }
            }

            else -> {
                append(rest[0])
                index++
            }
        }
    }
    addStyle(SpanStyle(color = color), 0, length)
}
