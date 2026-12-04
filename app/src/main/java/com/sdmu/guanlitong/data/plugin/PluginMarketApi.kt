package com.sdmu.guanlitong.data.plugin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** 插件市场里的一个公开仓库（带 `guanlitong` topic）。 */
data class MarketRepo(
    val owner: String,
    val name: String,
    val description: String,
    val stars: Int,
    val defaultBranch: String,
    val htmlUrl: String,
) {
    val fullName: String get() = "$owner/$name"
}

/** 仓库最新 Release 里可安装的 .gyt 资产。 */
data class MarketRelease(
    val tag: String,
    val gytUrl: String,
    val assetName: String,
    val sizeBytes: Long,
    val htmlUrl: String,
)

class PluginMarketException(message: String) : Exception(message)

/**
 * GitHub 插件市场的最小只读客户端（无 token，走公开 API）。
 *
 * 只做四件事：按 topic 搜仓库、取最新 Release 的 .gyt 资产、取 README 原文、下载资产。
 * 网络与解析都在 IO 线程；错误统一抛 [PluginMarketException]，消息可直接展示给用户。
 */
object PluginMarketApi {

    private const val UA = "guanlitong-market"
    private const val MAX_DOWNLOAD_BYTES = 64L * 1024 * 1024

    suspend fun search(topic: String = "guanlitong"): List<MarketRepo> = withContext(Dispatchers.IO) {
        parseSearch(
            getRaw("https://api.github.com/search/repositories?q=topic:$topic&sort=updated&order=desc&per_page=50"),
        )
    }

    internal fun parseSearch(text: String): List<MarketRepo> {
        val json = JSONObject(text)
        val items = json.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { index ->
            val o = items.optJSONObject(index) ?: return@mapNotNull null
            val owner = o.optJSONObject("owner")?.optString("login").orEmpty()
            val name = o.optString("name")
            if (owner.isBlank() || name.isBlank()) return@mapNotNull null
            MarketRepo(
                owner = owner,
                name = name,
                description = o.optString("description"),
                stars = o.optInt("stargazers_count"),
                defaultBranch = o.optString("default_branch").ifBlank { "main" },
                htmlUrl = o.optString("html_url"),
            )
        }
    }

    suspend fun latestRelease(owner: String, repo: String): MarketRelease = withContext(Dispatchers.IO) {
        parseLatestRelease(getRaw("https://api.github.com/repos/$owner/$repo/releases/latest"))
    }

    internal fun parseLatestRelease(text: String): MarketRelease {
        val o = JSONObject(text)
        val assets = o.optJSONArray("assets") ?: throw PluginMarketException("这个仓库还没有发布 Release")
        var best: JSONObject? = null
        var bestSize = -1L
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            if (!asset.optString("name").lowercase().endsWith(".gyt")) continue
            val size = asset.optLong("size")
            if (size > bestSize) {
                best = asset
                bestSize = size
            }
        }
        val asset = best ?: throw PluginMarketException("Release 里没有 .gyt 插件包")
        return MarketRelease(
            tag = o.optString("tag_name"),
            gytUrl = asset.optString("browser_download_url"),
            assetName = asset.optString("name"),
            sizeBytes = asset.optLong("size"),
            htmlUrl = o.optString("html_url"),
        )
    }

    /** 仓库 README 原文（Markdown）；没有 README 时返回 null。 */
    suspend fun readme(owner: String, repo: String): String? = withContext(Dispatchers.IO) {
        try {
            getRaw(
                "https://api.github.com/repos/$owner/$repo/readme",
                accept = "application/vnd.github.raw",
            )
        } catch (e: PluginMarketException) {
            if (e.message?.contains("不存在") == true) null else throw e
        }
    }

    /** 下载 .gyt 到 dest，返回字节数。 */
    suspend fun download(url: String, dest: File): Long = withContext(Dispatchers.IO) {
        if (url.isBlank()) throw PluginMarketException("下载地址为空")
        val conn = open(url)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw PluginMarketException("下载失败（HTTP $code）")
            var total = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_DOWNLOAD_BYTES) {
                            throw PluginMarketException("插件包超过 64 MB")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            total
        } finally {
            conn.disconnect()
        }
    }

    private fun getRaw(url: String, accept: String = "application/vnd.github+json"): String {
        val conn = open(url, accept)
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = when (code) {
                    403, 429 -> "GitHub 接口限流，稍后再试"
                    404 -> "仓库或文件不存在"
                    else -> "GitHub 返回 HTTP $code"
                }
                throw PluginMarketException(message)
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String, accept: String = "application/vnd.github+json"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", UA)
        }
}
