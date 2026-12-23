package com.sdmu.guanlitong.data.express.pickup

import com.sdmu.guanlitong.data.express.pickup.platform.taobao.MtH5Signer
import com.sdmu.guanlitong.data.express.pickup.platform.taobao.TaobaoCookieStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 淘宝 Cookie 存储与 MTOP 签名纯逻辑单测，使用虚构串。 */
class TaobaoProtocolTest {

    @Test
    fun cookieStoreStoresAndDeletesCookies() {
        val store = TaobaoCookieStore()
        store.store(
            listOf(
                "cookie2=FAKE_COOKIE2; Path=/; Domain=.taobao.com",
                "unb=FAKE_UNB; Path=/",
                "skt=deleted; Path=/",
                "_m_h5_tk=FAKEH5TOKEN_1700000000000; Path=/",
            )
        )
        assertEquals("FAKE_COOKIE2", store["cookie2"])
        assertNull(store["skt"])
        assertEquals("FAKEH5TOKEN", MtH5Signer.extractToken(store["_m_h5_tk"]))
        val header = store.header()
        assertEquals("cookie2=FAKE_COOKIE2; unb=FAKE_UNB; _m_h5_tk=FAKEH5TOKEN_1700000000000", header)
    }

    @Test
    fun cookieStoreRoundTripsHeader() {
        val parsed = TaobaoCookieStore.parse("cookie2=a; unb=b; _m_h5_tk=FAKETOKEN_1")
        assertEquals("a", parsed["cookie2"])
        assertEquals("b", parsed["unb"])
        assertEquals("FAKETOKEN", MtH5Signer.extractToken(parsed["_m_h5_tk"]))
    }

    @Test
    fun mtH5SignerUsesStandardMd5() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", MtH5Signer.md5Hex("abc"))
        val sign = MtH5Signer.sign("token123", "1700000000000", MtH5Signer.APP_KEY, """{"k":"v"}""")
        assertEquals(
            MtH5Signer.md5Hex("token123&1700000000000&12574478&{\"k\":\"v\"}"),
            sign,
        )
    }
}
