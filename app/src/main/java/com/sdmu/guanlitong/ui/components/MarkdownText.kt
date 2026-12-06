package com.sdmu.guanlitong.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 够用的轻量 Markdown 渲染。
 *
 * 支持标题、段落、项目符号/有序列表、引用、围栏代码块、分割线、简单表格（含对齐），
 * 以及行内的粗体、斜体、`代码`、[链接]、图片（只显示 alt）。不做嵌套列表与 HTML；
 * 目标是插件 README 能读得下去，而不是完整 CommonMark。
 */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> Text(
                    text = inline(block.text, linkColor, codeBg),
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                is MdBlock.Paragraph -> Text(
                    text = inline(block.text, linkColor, codeBg),
                    style = MaterialTheme.typography.bodyMedium,
                )
                is MdBlock.Bullet -> Row(Modifier.fillMaxWidth()) {
                    Text("•", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = inline(block.text, linkColor, codeBg),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                is MdBlock.Ordered -> Row(Modifier.fillMaxWidth()) {
                    Text("${block.index}.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = inline(block.text, linkColor, codeBg),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                is MdBlock.Quote -> Box(
                    Modifier
                        .fillMaxWidth()
                        .background(codeBg.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = inline(block.text, linkColor, codeBg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is MdBlock.Code -> Box(
                    Modifier
                        .fillMaxWidth()
                        .background(codeBg, RoundedCornerShape(10.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    Text(
                        block.text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                MdBlock.Divider -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
                is MdBlock.Table -> MdTable(block, linkColor, codeBg)
            }
        }
    }
}

/** 表格整体横向滚动；列宽按内容长度估算，保证同一列上下对齐。 */
@Composable
private fun MdTable(table: MdBlock.Table, linkColor: Color, codeBg: Color) {
    val widths = remember(table) {
        (0 until table.header.size).map { column ->
            val longest = (table.header + table.rows.mapNotNull { it.getOrNull(column) })
                .maxOfOrNull { visualUnits(it) } ?: 0
            (longest * 7).coerceIn(64, 280).dp
        }
    }
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        MdTableRow(table.header, widths, table.aligns, header = true, linkColor = linkColor, codeBg = codeBg)
        HorizontalDivider()
        table.rows.forEachIndexed { index, row ->
            MdTableRow(row, widths, table.aligns, header = false, linkColor = linkColor, codeBg = codeBg)
            if (index != table.rows.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun MdTableRow(
    cells: List<String>,
    widths: List<Dp>,
    aligns: List<TextAlign>,
    header: Boolean,
    linkColor: Color,
    codeBg: Color,
) {
    Row(
        Modifier.background(
            if (header) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        ),
    ) {
        cells.forEachIndexed { index, cell ->
            Text(
                text = inline(cell, linkColor, codeBg),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = aligns.getOrElse(index) { TextAlign.Start },
                modifier = Modifier
                    .width(widths.getOrElse(index) { 64.dp })
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

/** 估算显示宽度：CJK 字符按 2 个西文字符算，用来给列定宽。 */
private fun visualUnits(text: String): Int = text.sumOf { ch -> if (ch.code >= 0x2E80) 2 else 1 }

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Ordered(val index: Int, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
    data class Table(
        val header: List<String>,
        val rows: List<List<String>>,
        val aligns: List<TextAlign>,
    ) : MdBlock
    data object Divider : MdBlock
}

private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val ORDERED = Regex("^(\\d{1,3})\\.\\s+(.*)$")
private val TABLE_CELL = Regex("^:?-{3,}:?$")

/** 分隔行：必须带竖线，且每个单元格都是 `---` / `:---` / `---:` / `:---:`。 */
private fun isTableSeparator(line: String): Boolean {
    val trimmed = line.trim()
    if (!trimmed.contains('|')) return false
    val cells = splitRow(trimmed)
    return cells.isNotEmpty() && cells.all { TABLE_CELL.matches(it) }
}

private fun splitRow(line: String): List<String> {
    var cells = line.trim()
    if (cells.startsWith("|")) cells = cells.removePrefix("|")
    if (cells.endsWith("|")) cells = cells.removeSuffix("|")
    return cells.split('|').map { it.trim() }
}

/** 补齐/截断到表头列数，缺列按空串处理。 */
private fun fitRow(cells: List<String>, size: Int): List<String> =
    List(size) { cells.getOrElse(it) { "" } }

private fun cellAlign(cell: String): TextAlign = when {
    cell.startsWith(":") && cell.endsWith(":") -> TextAlign.Center
    cell.endsWith(":") -> TextAlign.End
    else -> TextAlign.Start
}

internal fun parseMarkdown(source: String): List<MdBlock> {
    val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val out = mutableListOf<MdBlock>()
    var i = 0
    val paragraph = StringBuilder()
    fun flush() {
        if (paragraph.isNotEmpty()) {
            out += MdBlock.Paragraph(paragraph.toString().trim())
            paragraph.setLength(0)
        }
    }
    while (i < lines.size) {
        val raw = lines[i]
        val line = raw.trimEnd()
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                flush()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                out += MdBlock.Code(code.toString().trimEnd('\n'))
            }
            trimmed.isEmpty() -> flush()
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                flush()
                out += MdBlock.Divider
            }
            // 表格：表头行 + 分隔行（|---|:---:|）才成立，避免把普通竖线当表格。
            trimmed.contains('|') && i + 1 < lines.size && isTableSeparator(lines[i + 1]) -> {
                flush()
                val header = splitRow(trimmed)
                val aligns = splitRow(lines[i + 1]).map(::cellAlign)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size) {
                    val row = lines[i].trim()
                    if (row.isEmpty() || !row.contains('|')) break
                    rows += fitRow(splitRow(row), header.size)
                    i++
                }
                out += MdBlock.Table(header, rows, aligns)
                continue
            }
            HEADING.matches(trimmed) -> {
                flush()
                val m = HEADING.find(trimmed)!!
                out += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim())
            }
            trimmed.startsWith("> ") || trimmed == ">" -> {
                flush()
                val quote = StringBuilder(trimmed.removePrefix(">").trim())
                while (i + 1 < lines.size && lines[i + 1].trim().startsWith(">")) {
                    i++
                    quote.append(' ').append(lines[i].trim().removePrefix(">").trim())
                }
                out += MdBlock.Quote(quote.toString().trim())
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") -> {
                flush()
                out += MdBlock.Bullet(trimmed.substring(2).trim())
            }
            ORDERED.matches(trimmed) -> {
                flush()
                val m = ORDERED.find(trimmed)!!
                out += MdBlock.Ordered(m.groupValues[1].toIntOrNull() ?: 1, m.groupValues[2].trim())
            }
            else -> {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(trimmed)
            }
        }
        i++
    }
    flush()
    return out
}

private fun inline(text: String, linkColor: Color, codeBg: Color): AnnotatedString =
    buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(text[i]); i++
                    }
                }
                text.startsWith("![", i) -> {
                    val close = text.indexOf(']', i)
                    val open = if (close > 0) text.indexOf('(', close) else -1
                    val end = if (open > 0) text.indexOf(')', open) else -1
                    if (close > 0 && open > 0 && end > 0) {
                        append(text.substring(i + 2, close))
                        i = end + 1
                    } else {
                        append(text[i]); i++
                    }
                }
                text[i] == '[' -> {
                    val close = text.indexOf(']', i)
                    val open = if (close > 0) text.indexOf('(', close) else -1
                    val end = if (open > 0) text.indexOf(')', open) else -1
                    if (close > 0 && open > 0 && end > 0) {
                        val label = text.substring(i + 1, close)
                        val url = text.substring(open + 1, end)
                        withLink(LinkAnnotation.Url(url)) {
                            withStyle(SpanStyle(color = linkColor)) { append(label) }
                        }
                        i = end + 1
                    } else {
                        append(text[i]); i++
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append(text[i]); i++
                    }
                }
                text[i] == '*' || text[i] == '_' -> {
                    val end = text.indexOf(text[i], i + 1)
                    if (end > i + 1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append(text[i]); i++
                    }
                }
                else -> {
                    append(text[i]); i++
                }
            }
        }
    }
