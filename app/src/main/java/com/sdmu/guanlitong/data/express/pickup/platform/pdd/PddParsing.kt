package com.sdmu.guanlitong.data.express.pickup.platform.pdd

import com.sdmu.guanlitong.data.express.pickup.model.ExpressStatus

/**
 * 拼多多 / 多多驿站响应里的纯解析规则（无 Android / 网络依赖，便于 JVM 假 JSON 单测）。
 */
internal object PddParsing {

    private const val PICK_CODE_PREFIX = "取件码"
    private val STATION_BRACKET_REGEX = Regex("【([^】]+)】")
    private val STATION_ARRIVE_REGEX = Regex("到达\\[([^\\]]+)\\]([^，。\\s]{2,25})")
    private val STATION_DELIVERY_CONTEXT = Regex("投递|派送|代收|驿站|放至|存放")
    private val DESC_PICK_CODE_REGEX = Regex("(?:取件码|取货码|提货码|取件凭据)[:：\\s]*([A-Za-z0-9-]{3,16})")

    /** 列表字段 pick_code/pickup_code/verify_code → 去掉「取件码」前缀后的纯码 */
    fun extractPickCode(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        return s.removePrefix(PICK_CODE_PREFIX).trimStart(':', '：', ' ').trim().takeIf { it.isNotBlank() }
    }

    /** 从 track_desc 文案里兜底提取取件码 */
    fun extractPickupCodeFromDesc(desc: String?): String? {
        val s = desc ?: return null
        return DESC_PICK_CODE_REGEX.find(s)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    /**
     * 从 track_desc 提取驿站/代收点名：「已到达[妈妈驿站]xxx」「已投递...在【xxx】」「已派送至【xxx】」。
     * 只有投递/派送语境才采信【】内容，避免把「已揽收【xx营业部】」当驿站。
     */
    fun extractStation(desc: String?): String? {
        val s = desc ?: return null
        STATION_ARRIVE_REGEX.find(s)?.let { return (it.groupValues[1] + it.groupValues[2]).trim() }
        if (STATION_DELIVERY_CONTEXT.containsMatchIn(s)) {
            STATION_BRACKET_REGEX.find(s)?.let { return it.groupValues[1].trim() }
        }
        return null
    }

    /** 快递助手列表的 status_type / status_type_desc / track_desc / 取件码 → 统一包裹状态 */
    fun resolveAssistantStatus(
        statusType: Long?,
        statusDesc: String?,
        trackDesc: String?,
        pickupCode: String?,
    ): ExpressStatus {
        val desc = trackDesc.orEmpty()
        val sDesc = statusDesc.orEmpty()
        return when {
            statusType == 500L || statusType == 50L || sDesc.contains("签收") || sDesc.contains("已取") -> ExpressStatus.PICKED
            !pickupCode.isNullOrBlank() ||
                statusType == 400L || statusType == 40L ||
                sDesc.contains("待取") ||
                desc.contains("待取") || desc.contains("代收") || desc.contains("驿站") ||
                STATION_ARRIVE_REGEX.containsMatchIn(desc) -> ExpressStatus.WAIT_PICKUP
            statusType == 200L || statusType == 20L || statusType == 300L || statusType == 30L -> ExpressStatus.IN_TRANSIT
            else -> ExpressStatus.UNKNOWN
        }
    }

    /** 从 Set-Cookie 头列表取首段键值对（拼多多扫码登录换取 PDDAccessToken 用） */
    fun parseCookieMap(setCookies: List<String>): Map<String, String> =
        setCookies.mapNotNull { raw ->
            val first = raw.substringBefore(';').trim()
            val idx = first.indexOf('=')
            if (idx <= 0) null else first.substring(0, idx).trim() to first.substring(idx + 1).trim()
        }.toMap()

    /** query_qr_code 响应取 secret_key 与二维码内容；缺任一返回 null */
    fun qrInfoFromResponse(secretKey: String?, data: String?): Pair<String, String>? {
        val key = secretKey?.trim().orEmpty()
        val content = data?.trim().orEmpty()
        if (key.isEmpty() || content.isEmpty()) return null
        return key to content
    }
}
