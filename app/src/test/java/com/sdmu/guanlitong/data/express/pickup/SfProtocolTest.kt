package com.sdmu.guanlitong.data.express.pickup

import com.sdmu.guanlitong.data.express.pickup.platform.sf.SfAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.sf.SfSigner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 顺丰签名与身份码公式的纯逻辑单测，不触网。 */
class SfProtocolTest {

    @Test
    fun buildsIdentityCodeFromTimeAndStaticSeg() {
        assertEquals("100ACS2853414300", SfAdapter.build(SfAdapter.EPOCH_OFFSET + 100, "2853414300"))
        assertEquals("0ACS0123456789", SfAdapter.build(SfAdapter.EPOCH_OFFSET, "0123456789"))
    }

    @Test
    fun signatureHeadersHaveExpectedShape() {
        val headers = SfSigner.signedHeaders(
            method = "post",
            token = "FAKE_JWT",
            body = """{"pageNum":1,"pageSize":10,"scanFlag":false}""",
        )
        assertEquals("MD5", headers[SfSigner.HEADER_SIGN_TYPE])
        assertEquals("FAKE_JWT", headers[SfSigner.HEADER_AUTH])
        assertEquals(32, headers[SfSigner.HEADER_SIGNATURE]?.length)
        assertTrue(headers[SfSigner.HEADER_SIGNATURE]!!.all { it in '0'..'9' || it in 'a'..'f' })
        assertTrue(Regex("[0-9a-f-]{36}").matches(headers[SfSigner.HEADER_NONCE].orEmpty()))
    }

    @Test
    fun md5HexMatchesKnownVector() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", SfSigner.md5Hex("abc"))
    }
}
