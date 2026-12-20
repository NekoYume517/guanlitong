package com.sdmu.guanlitong.data.express.pickup

import com.sdmu.guanlitong.data.express.pickup.platform.ryll.RyllParsing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 如意邻里（圆通）orderDetailByWayBillNo 假 JSON 解析单测，不触网。 */
class RyllParsingTest {

    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun parsesDetailWithTracksAndStationCode() {
        val env = obj(
            """
            {
              "baseOrderInfo": {
                "mailNo": "YT0000000000001",
                "status": "STATION",
                "statusName": "已到代收点",
                "senderName": "寄件人A",
                "receiverName": "收件人B",
                "senderProvinceName": "测试省",
                "senderCityName": "测试市",
                "recipientProvinceName": "样例省",
                "recipientCityName": "样例市"
              },
              "waybillInfoResultResponses": [
                {
                  "waybillProcessInfo": [
                    {"opTime": "2026-01-02 10:00:00", "opName": "入柜", "description": "已到达【样例妈妈驿站】", "opOrgName": "测试网点"},
                    {"opTime": "2026-01-01 09:00:00", "opName": "揽收", "description": "已揽收", "opOrgName": "测试网点"}
                  ]
                }
              ],
              "recieveOrderDetailResponse": {
                "value": {"stationCode": "439-1-495", "stationName": "样例妈妈驿站"}
              }
            }
            """.trimIndent()
        )
        val detail = RyllParsing.parseOrderDetail("YT0000000000001", env)
        assertNotNull(detail)
        detail!!
        assertEquals("YT0000000000001", detail.mailNo)
        assertEquals("STATION", detail.status)
        assertEquals("已到代收点", detail.statusName)
        assertEquals("439-1-495", detail.pickupCode)
        assertEquals("样例妈妈驿站", detail.stationName)
        assertEquals("测试省 测试市", detail.fromCity)
        assertEquals("样例省 样例市", detail.toCity)
        assertEquals(2, detail.tracks.size)
        assertEquals("入柜", detail.tracks[0].opName)
        assertEquals("测试网点", detail.tracks[0].orgName)
        assertTrue(detail.atStation)
    }

    @Test
    fun supportsOwnerPickCodeAndTrackStationFallback() {
        val env = obj(
            """
            {
              "baseOrderInfo": {"mailNo": "YT0000000000002", "status": "SIGNED", "statusName": "已签收", "pickCode": "1-2-3456"},
              "waybillInfoResultResponses": [
                {"waybillProcessInfo": {"waybillProcessInfo": [
                  {"opTime": "2026-01-01 10:00:00", "orderInfo": "快件已到达 样例驿站"}
                ]}}
              ]
            }
            """.trimIndent()
        )
        val detail = RyllParsing.parseOrderDetail("YT0000000000002", env)!!
        assertEquals("1-2-3456", detail.pickupCode)
        assertEquals("样例驿站", detail.stationName)
        assertEquals("快件已到达 样例驿站", detail.tracks.single().description)
    }

    @Test
    fun missingWaybillReturnsNull() {
        assertNull(RyllParsing.parseOrderDetail("YT0000000000003", obj("""{"status":"-57029"}""")))
        assertNull(RyllParsing.parseOrderDetail("YT0000000000004", obj("""{"status":"0"}""")))
    }
}
