package com.sdmu.guanlitong.data.pu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 个人码本地复现的定标测试。
 *
 * 用一组由独立实现（OpenSSL 3 legacy provider，经 Python pycryptodome 交叉校验）生成并离线校验的
 * DES 向量做基准，证明「密钥 + 明文格式 + 填充」三要素已经完全掌握，本地可以逐字节复现，
 * 不需要服务端下发二维码内容。向量中的 uid / 账号 / 时间戳均为虚构样例，不是真实账号。
 *
 * 明文：xyhui://user/315859600000000/1795414044/253051600000
 */
class PuPersonalCodeVectorTest {

    private val reference =
        "JryPA/r/6rLP/1Y6yOm4ObwkUp1RawNtdWniX0ENldcvXmWw7Q0Ch4gaRA3PUZTvQ6yjvlD2ubI="

    @Test
    fun reproduces_reference_vector_byte_for_byte() {
        val code = PuPersonalCodec.encode("315859600000000", "253051600000", 1795414044L)
        assertEquals(reference, code)
    }

    @Test
    fun decodes_reference_vector() {
        assertEquals(
            "xyhui://user/315859600000000/1795414044/253051600000",
            PuPersonalCodec.decode(reference),
        )
    }

    /** 30 秒刷新只改时间戳：密文整体变化，但长度恒为 76 字符，uid 与账号不变。 */
    @Test
    fun refresh_changes_only_the_timestamp() {
        val first = PuPersonalCodec.encode("315859600000000", "253051600000", 1795414044L)
        val next = PuPersonalCodec.encode("315859600000000", "253051600000", 1795414074L)

        assertNotEquals(first, next)
        assertEquals(76, first.length)
        assertEquals(76, next.length)

        val plain = PuPersonalCodec.decode(next)
        assertTrue(plain.startsWith("xyhui://user/315859600000000/1795414074/"))
        assertTrue(plain.endsWith("/253051600000"))
    }
}
