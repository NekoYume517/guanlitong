package com.sdmu.guanlitong.data.llm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.math.roundToInt

/**
 * OpenCode Go 套餐的一个额度窗口。
 *
 * [status] 原样透传服务端字符串（常见 `ok`，也可能为 `rate-limited` 等）；
 * [percent] 已夹在 0..100；[resetsAt] 保留 ISO8601 原文，界面负责转本地时间。
 */
data class OpenCodeUsageMeter(
    val label: String,
    val status: String,
    val percent: Int,
    val resetsAt: String?,
)

/** Go 套餐的三个嵌套窗口：5 小时（月额度 20%）、每周（50%）、每月（100%）。 */
data class OpenCodeUsage(
    val rolling: OpenCodeUsageMeter?,
    val weekly: OpenCodeUsageMeter?,
    val monthly: OpenCodeUsageMeter?,
) {
    /** 任一窗口达到限制（status 非 ok）时，列表卡片用错误色提示。 */
    val hasLimitedMeter: Boolean
        get() = listOfNotNull(rolling, weekly, monthly).any {
            it.status.isNotBlank() && !it.status.equals("ok", ignoreCase = true)
        }
}

sealed interface OpenCodeUsageResult {
    data class Success(val usage: OpenCodeUsage) : OpenCodeUsageResult

    /** 只包含可读说明或 HTTP 状态码，绝不包含 Key。 */
    data class Failure(val message: String) : OpenCodeUsageResult
}

/**
 * OpenCode Go 限额接口：GET `https://opencode.ai/inference/go/v1/usage`。
 *
 * 端点不在 baseUrl 的 `/openai/v1` 下，而是同级主干路径，所以查询时只取
 * scheme://host[:port] 再拼 `/inference/go/v1/usage`。host 不是 opencode.ai
 * 时直接失败，避免把 Key 发给其它厂商。
 */
object OpenCodeUsageApi {

    private const val TIMEOUT_MS = 20_000
    private const val USAGE_PATH = "/inference/go/v1/usage"

    private const val ROLLING_LABEL = "5 小时"
    private const val WEEKLY_LABEL = "本周"
    private const val MONTHLY_LABEL = "本月"

    /** 判断地址是否属于 OpenCode（含子域）；配置页据此切换余额/限额入口。 */
    fun isOpenCodeBaseUrl(baseUrl: String): Boolean {
        val host = hostOf(baseUrl) ?: return false
        return host == "opencode.ai" || host.endsWith(".opencode.ai")
    }

    /**
     * 纯解析：`usage` 必须是对象；任一窗口缺字段就跳过该项，三项全缺才失败。
     * percent 兼容整数、浮点与数字字符串，并夹在 0..100；resetsAt 原样保留。
     */
    fun parseUsage(json: JSONObject): OpenCodeUsageResult {
        val usage = json.optJSONObject("usage")
            ?: return OpenCodeUsageResult.Failure("返回内容缺少限额信息")

        val rolling = parseMeter(usage, "rolling", ROLLING_LABEL)
        val weekly = parseMeter(usage, "weekly", WEEKLY_LABEL)
        val monthly = parseMeter(usage, "monthly", MONTHLY_LABEL)
        if (rolling == null && weekly == null && monthly == null) {
            return OpenCodeUsageResult.Failure("没有返回限额信息")
        }
        return OpenCodeUsageResult.Success(
            OpenCodeUsage(rolling = rolling, weekly = weekly, monthly = monthly),
        )
    }

    suspend fun query(baseUrl: String, apiKey: String): OpenCodeUsageResult =
        withContext(Dispatchers.IO) {
            val endpoint = usageEndpoint(baseUrl)
                ?: return@withContext OpenCodeUsageResult.Failure("当前配置不是 OpenCode Go")
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    // 读掉错误体以复用连接，但不把响应正文带回界面。
                    runCatching {
                        conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }
                    return@withContext OpenCodeUsageResult.Failure("请求失败（HTTP $code）")
                }
                val text = conn.inputStream
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                    ?: return@withContext OpenCodeUsageResult.Failure("返回内容无法解析")
                parseUsage(json)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                OpenCodeUsageResult.Failure("无法连接")
            } finally {
                conn?.disconnect()
            }
        }

    /** 取 scheme://host[:port] 再拼限额路径；host 非 opencode.ai 时返回 null。 */
    internal fun usageEndpoint(baseUrl: String): String? {
        val uri = parseUri(baseUrl) ?: return null
        val scheme = uri.scheme?.lowercase()
            ?.takeIf { it == "http" || it == "https" }
            ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host != "opencode.ai" && !host.endsWith(".opencode.ai")) return null
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "$scheme://$host$port$USAGE_PATH"
    }

    private fun parseMeter(usage: JSONObject, key: String, label: String): OpenCodeUsageMeter? {
        val item = usage.optJSONObject(key) ?: return null
        val percent = readPercent(item) ?: return null
        return OpenCodeUsageMeter(
            label = label,
            status = item.optString("status").trim(),
            percent = percent,
            resetsAt = item.optString("resetsAt").trim().takeIf { it.isNotEmpty() },
        )
    }

    /** percent 可能是 Int/Double/字符串；缺失、非数字或非有限值视为缺字段。 */
    private fun readPercent(item: JSONObject): Int? {
        val raw = item.opt("percent")
        if (raw == null || raw === JSONObject.NULL) return null
        val value = when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().toDoubleOrNull()
            else -> null
        } ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return value.roundToInt().coerceIn(0, 100)
    }

    private fun hostOf(baseUrl: String): String? =
        parseUri(baseUrl)?.host?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun parseUri(baseUrl: String): URI? =
        runCatching { URI(baseUrl.trim()) }.getOrNull()
}
