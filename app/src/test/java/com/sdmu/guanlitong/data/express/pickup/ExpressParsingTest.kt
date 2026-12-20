package com.sdmu.guanlitong.data.express.pickup

import com.sdmu.guanlitong.data.express.pickup.model.ExpressParsing
import com.sdmu.guanlitong.data.express.pickup.platform.jd.JcapCodec
import com.sdmu.guanlitong.data.express.pickup.platform.taobao.MtH5Signer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯解析规则单测：全部使用虚构字符串，不触网、不含真实单号或账号。 */
class ExpressParsingTest {

    @Test
    fun extractsPrefixedWaybillFromText() {
        assertEquals("SF1234567890123", ExpressParsing.extractTrackingNo("您的顺丰包裹 SF1234567890123 已签收"))
        assertEquals("YT9876543210", ExpressParsing.extractTrackingNo("yt9876543210"))
        assertEquals("JDVA00000000001", ExpressParsing.extractTrackingNo("JDVA00000000001"))
    }

    @Test
    fun skipsElevenDigitPhoneWhenExtractingWaybill() {
        assertEquals("", ExpressParsing.extractTrackingNo("联系电话 13800138000"))
        assertEquals("123456789012", ExpressParsing.extractTrackingNo("13800138000 123456789012"))
    }

    @Test
    fun blankInputReturnsEmptyWaybill() {
        assertEquals("", ExpressParsing.extractTrackingNo("   "))
    }

    @Test
    fun parsesJdIdentityCodeFromFakeJson() {
        val body = """{"code":"0","result":{"identityCode":"JDM0000000000000001"}}"""
        assertEquals("JDM0000000000000001", ExpressParsing.jdIdentityCode(body))
        assertNull(ExpressParsing.jdIdentityCode("""{"result":{}}"""))
    }

    @Test
    fun parsesSfStaticSegFromStringOrNestedObject() {
        assertEquals(
            "2853414300",
            ExpressParsing.sfStaticSeg("""{"success":true,"obj":"150610521ACS2853414300"}"""),
        )
        assertEquals(
            "ABCDEFGH12",
            ExpressParsing.sfStaticSeg("""{"success":true,"obj":{"identityCode":"0001ACSABCDEFGH12"}}"""),
        )
        assertNull(ExpressParsing.sfStaticSeg("""{"success":true,"obj":{}}"""))
    }

    @Test
    fun mtH5SignerFollowsFixedFormula() {
        val sign = MtH5Signer.sign("0123456789abcdef0123456789abcdef", "1700000000000", MtH5Signer.APP_KEY, "{}")
        assertEquals(32, sign.length)
        assertTrue(sign.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals("0123456789abcdef0123456789abcdef", MtH5Signer.extractToken("0123456789abcdef0123456789abcdef_1700000000000"))
        assertEquals("", MtH5Signer.extractToken(null))
    }

    @Test
    fun jcapEncryptProducesDeterministicUrlSafeToken() {
        assertEquals("", JcapCodec.encrypt(""))
        val first = JcapCodec.encrypt("""{"fake":"payload"}""")
        val second = JcapCodec.encrypt("""{"fake":"payload"}""")
        assertNotNull(first)
        assertTrue(first.isNotEmpty())
        assertEquals(first, second)
        assertTrue(first.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertEquals("00042", JcapCodec.pad("42", 5))
    }
}
