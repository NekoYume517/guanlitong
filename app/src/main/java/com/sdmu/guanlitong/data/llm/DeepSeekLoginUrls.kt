package com.sdmu.guanlitong.data.llm

import java.net.URI
import java.net.URLDecoder

/** WebView 导航分类：本地回调、平台内继续、或交给系统浏览器。 */
sealed interface DeepSeekLoginUrl {
    data class Callback(val code: String?, val state: String?) : DeepSeekLoginUrl
    data class InApp(val url: String) : DeepSeekLoginUrl
    data class External(val url: String) : DeepSeekLoginUrl
}

/**
 * 纯 URL 分类逻辑：
 * - 精确命中本次 `redirect_uri`（可带 query）→ Callback；
 * - 仅 `platform.deepseek.com` 原域留在 WebView；
 * - 其余一律 External。
 */
object DeepSeekLoginUrls {

    private const val PLATFORM_HOST = "platform.deepseek.com"

    fun classify(url: String?, redirectUri: String): DeepSeekLoginUrl {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return DeepSeekLoginUrl.External(raw)

        if (redirectUri.isNotBlank() &&
            (raw == redirectUri || raw.startsWith("$redirectUri?"))
        ) {
            val params = queryParams(raw.substringAfter('?', ""))
            return DeepSeekLoginUrl.Callback(
                code = params["code"],
                state = params["state"],
            )
        }

        val uri = runCatching { URI(raw) }.getOrNull()
            ?: return DeepSeekLoginUrl.External(raw)
        val scheme = uri.scheme?.lowercase()
        if ((scheme == "http" || scheme == "https") &&
            uri.host.equals(PLATFORM_HOST, ignoreCase = true)
        ) {
            return DeepSeekLoginUrl.InApp(raw)
        }
        return DeepSeekLoginUrl.External(raw)
    }

    private fun queryParams(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        return query.split('&')
            .mapNotNull { part ->
                val index = part.indexOf('=')
                if (index <= 0) return@mapNotNull null
                val name = decode(part.substring(0, index))
                val value = decode(part.substring(index + 1))
                name to value
            }
            .toMap()
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
