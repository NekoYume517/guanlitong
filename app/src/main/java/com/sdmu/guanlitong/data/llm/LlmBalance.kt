package com.sdmu.guanlitong.data.llm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * 统一的金额展示：四舍五入保留两位小数；非法金额返回 null（调用方不显示）。
 * CNY 用 ¥、USD 用 $，其它币种保留代码。
 */
fun formatMoney(currency: String, amount: String): String? {
    val value = runCatching { BigDecimal(amount.trim()) }.getOrNull() ?: return null
    val rounded = value.setScale(2, RoundingMode.HALF_UP).toPlainString()
    return when (currency.uppercase()) {
        "CNY" -> "¥$rounded"
        "USD" -> "\$$rounded"
        else -> "$currency $rounded"
    }
}

/** 余额信息；金额保留服务端字符串，不转 Double 以免丢失精度。 */
data class LlmBalance(
    val currency: String,
    val total: String,
    val granted: String,
    val toppedUp: String,
    val isAvailable: Boolean,
)

sealed interface LlmBalanceResult {
    data class Success(val balance: LlmBalance) : LlmBalanceResult

    /** 只包含状态码、可读缺字段说明或「无法连接」，绝不包含 Key。 */
    data class Failure(val message: String) : LlmBalanceResult
}

/**
 * DeepSeek 官方余额接口：GET `https://api.deepseek.com/user/balance`。
 *
 * 余额地址在主机根路径而不在 `/v1` 下，所以查询时只取 baseUrl 的
 * scheme://host[:port] 再拼 `/user/balance`。
 */
object LlmBalanceApi {

    private const val TIMEOUT_MS = 20_000

    /**
     * 纯解析：`balance_infos` 必须是非空数组；优先 CNY，其次第一条。
     * 金额原样保留字符串，缺币种或总余额时给出可读失败。
     */
    fun parseBalance(json: JSONObject): LlmBalanceResult {
        val infos = json.optJSONArray("balance_infos")
            ?: return LlmBalanceResult.Failure("返回内容缺少余额信息")
        if (infos.length() == 0) return LlmBalanceResult.Failure("没有返回余额信息")

        val items = (0 until infos.length()).mapNotNull { infos.optJSONObject(it) }
        if (items.isEmpty()) return LlmBalanceResult.Failure("余额信息格式不正确")

        val chosen = items.firstOrNull {
            it.optString("currency").equals("CNY", ignoreCase = true)
        } ?: items.first()

        val currency = chosen.optString("currency").trim()
        val total = chosen.optString("total_balance").trim()
        if (currency.isEmpty()) return LlmBalanceResult.Failure("余额信息缺少币种")
        if (total.isEmpty()) return LlmBalanceResult.Failure("余额信息缺少总余额")

        return LlmBalanceResult.Success(
            LlmBalance(
                currency = currency,
                total = total,
                granted = chosen.optString("granted_balance").trim(),
                toppedUp = chosen.optString("topped_up_balance").trim(),
                isAvailable = json.optBoolean("is_available", false),
            ),
        )
    }

    suspend fun query(baseUrl: String, apiKey: String): LlmBalanceResult =
        withContext(Dispatchers.IO) {
            val endpoint = balanceEndpoint(baseUrl)
                ?: return@withContext LlmBalanceResult.Failure("无法连接")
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
                    runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }
                    return@withContext LlmBalanceResult.Failure("请求失败（HTTP $code）")
                }
                val text = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                    ?: return@withContext LlmBalanceResult.Failure("返回内容无法解析")
                parseBalance(json)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                LlmBalanceResult.Failure("无法连接")
            } finally {
                conn?.disconnect()
            }
        }

    /** 取 scheme://host[:port]，丢掉 baseUrl 里的 `/v1` 等路径。 */
    private fun balanceEndpoint(baseUrl: String): String? {
        return try {
            val uri = URI(baseUrl.trim())
            val scheme = uri.scheme?.lowercase()
                ?.takeIf { it == "http" || it == "https" }
                ?: return null
            val host = uri.host ?: return null
            val port = if (uri.port > 0) ":${uri.port}" else ""
            "$scheme://$host$port/user/balance"
        } catch (t: Throwable) {
            null
        }
    }
}
