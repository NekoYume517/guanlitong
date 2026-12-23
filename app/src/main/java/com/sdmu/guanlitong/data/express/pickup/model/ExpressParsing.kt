package com.sdmu.guanlitong.data.express.pickup.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 快递协议里可脱离 Android / 网络单独验证的纯解析规则，便于 JVM 单测用假 JSON 覆盖。
 */
object ExpressParsing {

    private val prefixedWaybill = Regex("(SF|YT|JT|JD[A-Z]{0,2}|ZTO|STO|YD|EMS|DB|KK)\\d{8,18}")
    private val genericWaybill = Regex("[A-Z0-9]{8,22}")
    private val phone11 = Regex("1\\d{10}")

    /** 从用户输入或整段短信里提取干净运单号，避开 11 位手机号。 */
    fun extractTrackingNo(raw: String): String {
        val upper = raw.trim().uppercase()
        if (upper.isEmpty()) return ""
        prefixedWaybill.find(upper)?.let { return it.value }
        val candidate = genericWaybill.findAll(upper)
            .map { it.value }
            .firstOrNull { !phone11.matches(it) }
        val stripped = upper.replace(Regex("[^A-Z0-9]"), "")
        return candidate ?: stripped.takeIf { it.isNotEmpty() && !phone11.matches(it) }.orEmpty()
    }

    /** 京东 generateIdentityCode 响应里取 identityCode（JDM 前缀）。 */
    fun jdIdentityCode(body: String): String? =
        Regex("\"identityCode\"\\s*:\\s*\"([^\"]+)\"")
            .find(body)
            ?.groupValues
            ?.get(1)
            ?.takeIf { it.isNotBlank() }

    /**
     * 顺丰 MIMP createIdentityCode 响应里取静态段：
     * 响应可能是「时间段+ACS+静态段」字符串，也可能嵌在 obj 对象里；
     * 递归收集所有字符串，优先取含 ACS 的，其次取纯字母数字串。
     */
    fun sfStaticSeg(envJson: String): String? {
        val root = runCatching { Json.parseToJsonElement(envJson) }.getOrNull() ?: return null
        val strings = mutableListOf<String>()
        fun collect(el: JsonElement?) {
            when (el) {
                is JsonPrimitive -> el.contentOrNull?.let(strings::add)
                is JsonArray -> el.forEach(::collect)
                is JsonObject -> el.values.forEach(::collect)
                else -> Unit
            }
        }
        val obj = (root as? JsonObject)?.get("obj") ?: root
        collect(obj)
        collect(root)
        val raw = strings.firstOrNull { it.contains("ACS", ignoreCase = true) }
            ?: strings.firstOrNull { Regex("^[A-Za-z0-9]{8,}$").matches(it) }
            ?: return null
        return raw.substringAfter("ACS", "").ifBlank { raw }.take(16).takeIf { it.isNotBlank() }
    }
}
