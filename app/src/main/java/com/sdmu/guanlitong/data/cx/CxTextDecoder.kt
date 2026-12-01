package com.sdmu.guanlitong.data.cx

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 学习通响应体解码（纯函数，便于单测）。
 *
 * 规则：
 * 1. 响应头声明 `gb2312 / gbk / gb5 / gb18030` 一律用 **GB18030**（超星部分
 *    gb2312 实现不覆盖 GBK 扩展字）；
 * 2. 其它声明 charset 按声明解；
 * 3. 无声明时先严格 UTF-8，失败再看宽松 UTF-8 的替换字符占比：< 1% 仍按 UTF-8
 *    （一个 UTF-8 页面里混个别坏字节不应整页变乱码），否则按 GB18030。
 */
object CxTextDecoder {

    private const val MAX_REPLACEMENT_RATIO = 0.01
    private val CHARSET_RE = Regex("""charset=["']?([\w-]+)""", RegexOption.IGNORE_CASE)
    private val GB_FAMILY = setOf("gb2312", "gbk", "gb5", "gb18030", "gb_2312-80")

    fun decode(bytes: ByteArray, contentType: String?): String {
        if (bytes.isEmpty()) return ""
        val declared = CHARSET_RE.find(contentType.orEmpty())
            ?.groupValues?.get(1)
            ?.lowercase()
        if (declared != null) {
            val normalized = declared.replace("_", "").replace("-", "")
            if (normalized in GB_FAMILY || declared in GB_FAMILY) {
                return bytes.toString(Charset.forName("GB18030"))
            }
            runCatching { return bytes.toString(Charset.forName(declared)) }
        }

        strictUtf8(bytes)?.let { return it }

        val lenientUtf8 = bytes.toString(Charsets.UTF_8)
        if (lenientUtf8.isEmpty()) return lenientUtf8
        val replacements = lenientUtf8.count { it == '�' }
        val ratio = replacements.toDouble() / lenientUtf8.length
        return if (ratio < MAX_REPLACEMENT_RATIO) lenientUtf8
        else bytes.toString(Charset.forName("GB18030"))
    }

    private fun strictUtf8(bytes: ByteArray): String? = runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull()
}