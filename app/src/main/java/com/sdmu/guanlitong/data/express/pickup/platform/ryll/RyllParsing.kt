package com.sdmu.guanlitong.data.express.pickup.platform.ryll

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * 如意邻里（圆通驿站）orderDetailByWayBillNo 响应的纯解析（假 JSON JVM 单测覆盖）。
 */
internal object RyllParsing {

    fun parseOrderDetail(waybillNo: String, env: JsonObject): RyllOrderDetail? {
        if (env.optStr("status") == "-57029") return null // 单号不存在
        val base = env["baseOrderInfo"] as? JsonObject ?: return null
        val tracks = mutableListOf<RyllTrack>()
        val firstWaybill = (env["waybillInfoResultResponses"] as? JsonArray)?.firstOrNull() as? JsonObject
        val trackArr: JsonArray? = when (val inner = firstWaybill?.get("waybillProcessInfo")) {
            is JsonArray -> inner
            is JsonObject -> inner["waybillProcessInfo"] as? JsonArray
            else -> null
        }
        trackArr?.forEach { el ->
            (el as? JsonObject)?.let { o ->
                tracks += RyllTrack(
                    opTime = o.optStr("opTime"),
                    opName = o.optStr("opName"),
                    description = o.optStr("description") ?: o.optStr("orderInfo"),
                    orgName = o.optStr("opOrgName"),
                )
            }
        }
        val recieve = (env["recieveOrderDetailResponse"] as? JsonObject)?.get("value") as? JsonObject
        val ocDetail = env["ocOrderDetailResponse"] as? JsonObject
        val stationFromDetail = listOf(recieve, ocDetail, base).firstNotNullOfOrNull { src ->
            src?.let { s ->
                listOf("stationName", "siteName", "pointName", "networkName", "stationTitle")
                    .firstNotNullOfOrNull { k -> s.optStr(k)?.takeIf { it.isNotBlank() } }
            }
        }
        val stationFromTrack = tracks
            .mapNotNull { it.description }
            .lastOrNull { desc -> desc.contains("驿站") || desc.contains("代收点") || desc.contains("妈妈驿站") }
            ?.let { desc ->
                Regex("【(.+?)】").find(desc)?.groupValues?.get(1)
                    ?: desc.substringAfter("达 ").substringAfter("至 ").takeIf { it != desc }
                    ?: desc
            }
        return RyllOrderDetail(
            mailNo = base.optStr("mailNo") ?: waybillNo,
            status = base.optStr("status") ?: "",
            statusName = base.optStr("statusName") ?: "",
            senderName = base.optStr("senderName"),
            receiverName = base.optStr("receiverName") ?: base.optStr("recipientName"),
            fromCity = listOfNotNull(base.optStr("senderProvinceName"), base.optStr("senderCityName"))
                .joinToString(" ").ifBlank { null },
            toCity = listOfNotNull(base.optStr("recipientProvinceName"), base.optStr("recipientCityName"))
                .joinToString(" ").ifBlank { null },
            pickupCode = base.optStr("pickCode")
                ?: base.optStr("pickupCode")
                ?: recieve?.optStr("stationCode")
                ?: ocDetail?.optStr("stationCode"),
            stationName = stationFromDetail ?: stationFromTrack,
            tracks = tracks,
        )
    }
}
