package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/** 响应解码：UTF-8 / GBK / 声明 charset / 少量坏字节 / gb2312 扩展字。 */
class CxTextDecoderTest {

    @Test
    fun decodesPlainUtf8() {
        val bytes = "正常的学习通页面".toByteArray(Charsets.UTF_8)
        assertEquals("正常的学习通页面", CxTextDecoder.decode(bytes, null))
        assertEquals("正常的学习通页面", CxTextDecoder.decode(bytes, "text/html; charset=utf-8"))
    }

    @Test
    fun decodesGbkPageWithoutHeader() {
        val bytes = "456 待做 · 123 已完成".toByteArray(Charset.forName("GBK"))
        assertEquals("456 待做 · 123 已完成", CxTextDecoder.decode(bytes, null))
    }

    @Test
    fun declaredGbkUsesGb18030() {
        val text = "自测列表 · 待做"
        val bytes = text.toByteArray(Charset.forName("GBK"))
        assertEquals(text, CxTextDecoder.decode(bytes, "text/html;charset=gbk"))
    }

    @Test
    fun fewBadBytesInUtf8StillStayUtf8() {
        val text = "这是一个比较长的 UTF-8 页面内容".repeat(40)
        val bytes = text.toByteArray(Charsets.UTF_8) + byteArrayOf(0xFF.toByte())
        val decoded = CxTextDecoder.decode(bytes, null)
        assertTrue(decoded.startsWith("这是一个比较长的 UTF-8 页面内容"))
        assertTrue(decoded.contains('�'))
    }

    @Test
    fun declaredGb2312HandlesGbkExtensionChars() {
        // “镕”是 GBK 扩展字，gb2312 声明也必须用 GB18030 解出来。
        val text = "张镕"
        val bytes = text.toByteArray(Charset.forName("GB18030"))
        assertEquals(text, CxTextDecoder.decode(bytes, "text/html; charset=gb2312"))
    }
}