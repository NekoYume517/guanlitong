package com.sdmu.guanlitong.data.express.pickup

import com.sdmu.guanlitong.data.express.pickup.model.ExpressStatus
import com.sdmu.guanlitong.data.express.pickup.platform.pdd.PddParsing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 拼多多解析规则单测：假字符串，不触网。 */
class PddParsingTest {

    @Test
    fun extractsPickupCodeWithPrefix() {
        assertEquals("152-2-6010", PddParsing.extractPickCode("取件码 152-2-6010"))
        assertEquals("A12-3456", PddParsing.extractPickCode("A12-3456"))
        assertNull(PddParsing.extractPickCode("  "))
        assertNull(PddParsing.extractPickCode(null))
    }

    @Test
    fun extractsPickupCodeFromTrackDesc() {
        assertEquals("12-3-4567", PddParsing.extractPickupCodeFromDesc("您的包裹已到驿站，取件码：12-3-4567"))
        assertNull(PddParsing.extractPickupCodeFromDesc("包裹运输中"))
    }

    @Test
    fun extractsStationOnlyFromDeliveryContext() {
        assertEquals("妈妈驿站(测试店)", PddParsing.extractStation("已到达[妈妈驿站](测试店)"))
        assertEquals("测试驿站", PddParsing.extractStation("已投递，请到【测试驿站】取件"))
        // 揽收/中转语境里的【xx营业部】不是驿站
        assertNull(PddParsing.extractStation("快件已由【测试营业部】揽收"))
        assertNull(PddParsing.extractStation(null))
    }

    @Test
    fun resolvesAssistantStatusFromFakeDescriptors() {
        assertEquals(
            ExpressStatus.PICKED,
            PddParsing.resolveAssistantStatus(500, "已签收", null, null),
        )
        assertEquals(
            ExpressStatus.WAIT_PICKUP,
            PddParsing.resolveAssistantStatus(200, "运输中", "快件已到驿站", "1-2-3456"),
        )
        assertEquals(
            ExpressStatus.WAIT_PICKUP,
            PddParsing.resolveAssistantStatus(400, "待取件", null, null),
        )
        assertEquals(
            ExpressStatus.IN_TRANSIT,
            PddParsing.resolveAssistantStatus(20, "运输中", "车辆运输中", null),
        )
        assertEquals(
            ExpressStatus.UNKNOWN,
            PddParsing.resolveAssistantStatus(999, "未知", "未知", null),
        )
    }

    @Test
    fun parsesSetCookieHeaders() {
        val map = PddParsing.parseCookieMap(
            listOf(
                "PDDAccessToken=FAKE_TOKEN; Path=/; Domain=.yangkeduo.com",
                "pdd_user_id=FAKE_UID; Max-Age=3600",
                "invalid-cookie",
            )
        )
        assertEquals("FAKE_TOKEN", map["PDDAccessToken"])
        assertEquals("FAKE_UID", map["pdd_user_id"])
        assertEquals(2, map.size)
    }

    @Test
    fun parsesQrResponseFields() {
        val info = PddParsing.qrInfoFromResponse("FAKE_SECRET", "https://example.invalid/qr")
        assertNotNull(info)
        assertEquals("FAKE_SECRET", info!!.first)
        assertEquals("https://example.invalid/qr", info.second)
        assertNull(PddParsing.qrInfoFromResponse("", "https://example.invalid/qr"))
        assertNull(PddParsing.qrInfoFromResponse("FAKE_SECRET", null))
    }
}
