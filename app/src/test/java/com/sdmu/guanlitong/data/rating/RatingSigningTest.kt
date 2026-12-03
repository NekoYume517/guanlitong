package com.sdmu.guanlitong.data.rating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 签名原文必须逐字节符合服务端契约，否则开启验签后所有写请求都会被拒。 */
class RatingSigningTest {

    @Test
    fun sha256HexMatchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad".uppercase(),
            RatingSigning.sha256Hex("abc".toByteArray()).uppercase(),
        )
    }

    @Test
    fun messageIsMethodPathBodyHashTimestampNonce() {
        val body = """{"a":1}""".toByteArray()
        val message = RatingSigning.signatureMessage(
            method = "post",
            path = "/v1/ratings",
            rawBody = body,
            timestamp = 1_700_000_000L,
            nonce = "abcd1234",
        )
        assertEquals(
            listOf(
                "POST",
                "/v1/ratings",
                RatingSigning.sha256Hex(body),
                "1700000000",
                "abcd1234",
            ).joinToString("\n"),
            message,
        )
    }

    @Test
    fun emptyBodyUsesSha256OfEmptyBytes() {
        val message = RatingSigning.signatureMessage(
            "DELETE",
            "/v1/ratings/abc",
            ByteArray(0),
            1,
            "nonce123",
        )
        assertTrue(message.contains(RatingSigning.sha256Hex(ByteArray(0))))
    }

    @Test
    fun nonceMatchesServerPattern() {
        repeat(20) {
            val nonce = RatingSigning.newNonce()
            assertTrue(Regex("""^[A-Za-z0-9._:-]{8,128}$""").matches(nonce))
        }
    }
}