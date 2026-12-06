package com.sdmu.guanlitong.ui.components

import androidx.compose.ui.text.style.TextAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTableTest {

    @Test
    fun parsesTableWithHeaderAndRows() {
        val md = """
            ## 效果

            | 项目 | 处理前 | 处理后 |
            | --- | --- | --- |
            | 文字提取 | 准考证考试 | 每个字符之间多一个 U+200B |
            | 页面显示 | 原样 | 不变 |
        """.trimIndent()

        val table = parseMarkdown(md).filterIsInstance<MdBlock.Table>().single()
        assertEquals(listOf("项目", "处理前", "处理后"), table.header)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("文字提取", "准考证考试", "每个字符之间多一个 U+200B"), table.rows[0])
        assertEquals(listOf("页面显示", "原样", "不变"), table.rows[1])
        assertEquals(listOf(TextAlign.Start, TextAlign.Start, TextAlign.Start), table.aligns)
    }

    @Test
    fun parsesAlignmentAndMissingCells() {
        val md = """
            | 左 | 中 | 右 |
            | :--- | :---: | ---: |
            | a | b |
        """.trimIndent()

        val table = parseMarkdown(md).filterIsInstance<MdBlock.Table>().single()
        assertEquals(listOf(TextAlign.Start, TextAlign.Center, TextAlign.End), table.aligns)
        // 缺的第三列补空串，避免渲染时错位。
        assertEquals(listOf("a", "b", ""), table.rows.single())
    }

    @Test
    fun plainPipeTextWithoutSeparatorStaysParagraph() {
        val md = "a | b\nc | d"
        val blocks = parseMarkdown(md)
        assertTrue(blocks.none { it is MdBlock.Table })
        assertTrue(blocks.single() is MdBlock.Paragraph)
    }
}