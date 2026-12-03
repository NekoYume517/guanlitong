package com.sdmu.guanlitong.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** 更新源：源码和 Release 都放在 GitHub 上的公开仓库。 */
object UpdateSource {
    const val OWNER = "NekoYume517"
    const val REPO = "guanlitong"
    val latestUrl: String get() = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    val listUrl: String get() = "https://api.github.com/repos/$OWNER/$REPO/releases?per_page=10"
    val releasesPage: String get() = "https://github.com/$OWNER/$REPO/releases"
}

/** 一次检查拿到的版本信息。 */
data class UpdateInfo(
    val version: String,
    val tag: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long,
)

/** 检查失败的原因，供界面给出不同文案。 */
enum class UpdateCheckError {
    /** 连不上 GitHub：DNS、拒绝连接、断网等。 */
    NETWORK,

    /** 连接或读取超时。 */
    TIMEOUT,

    /** 匿名接口被限流（403 + X-RateLimit-Remaining: 0，或 429）。 */
    RATE_LIMIT,

    /** GitHub 返回了其它非 2xx 状态或不可解析的响应。 */
    HTTP,

    /** 请求成功，但仓库里没有可安装的正式 Release。 */
    NO_RELEASE;

    /** 网络类失败值得再试一次，限流和「没有新版本」重试没有意义。 */
    val isRetryable: Boolean get() = this == NETWORK || this == TIMEOUT

    /** 两个端点都失败时，优先把更有信息量的原因交给用户。 */
    internal val priority: Int
        get() = when (this) {
            RATE_LIMIT -> 0
            TIMEOUT -> 1
            NETWORK -> 2
            HTTP -> 3
            NO_RELEASE -> 4
        }
}

/** 一次检查的结果：要么拿到版本（可能为 null），要么明确失败原因。 */
sealed interface UpdateCheckResult {
    data class Success(val info: UpdateInfo?) : UpdateCheckResult
    data class Failure(val kind: UpdateCheckError) : UpdateCheckResult
}

/**
 * 从 GitHub Release 检查并下载更新。
 *
 * 检查链路对国内网络做过针对性处理：
 * 1. `releases/latest` 与 `releases?per_page=10` 两个接口在独立线程上并发请求，
 *    任一端点拿到可用版本即可，单接口 404 或超时时另一个还能兜底。
 * 2. 整次检查有 12 秒总预算，连接 5 秒、读取 8 秒；网络类失败只重试一次（600ms 后），
 *    重试同样消耗总预算，不会无限重试。
 * 3. 失败原因不再被吞成 null，而是归类为 NETWORK / TIMEOUT / RATE_LIMIT / HTTP / NO_RELEASE。
 * 4. APK 下载全程在 IO 线程，边读边写并回调进度；失败或取消时删除半成品文件。
 */
object UpdateClient {

    private const val USER_AGENT = "GuanLiTong-Android"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val TOTAL_TIMEOUT_MS = 12_000L
    private const val RETRY_DELAY_MS = 600L
    private const val CHUNK = 64 * 1024

    /** 检查线程池：阻塞的 HttpURLConnection 调用不占用协程调度器。 */
    private val executor: ExecutorService by lazy {
        Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "guanlitong-update-check").apply { isDaemon = true }
        }
    }

    /** 检查是否有新版本；失败时保留具体原因。 */
    suspend fun fetchLatest(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val deadline = System.nanoTime() + TOTAL_TIMEOUT_MS * 1_000_000L
        val first = attemptFetch(remainingMs(deadline))
        if (first is UpdateCheckResult.Failure &&
            first.kind.isRetryable &&
            remainingMs(deadline) > RETRY_DELAY_MS
        ) {
            delay(RETRY_DELAY_MS)
            attemptFetch(remainingMs(deadline))
        } else {
            first
        }
    }

    /** 候选版本是否比当前版本新。 */
    fun isNewer(candidate: String, current: String): Boolean = compareVersions(candidate, current) > 0

    /** 版本段逐位比较：1.2.10 比 1.2.9 新，1.3 比 1.2.99 新；可带 v/V 前缀。 */
    fun compareVersions(a: String, b: String): Int {
        val left = versionParts(a)
        val right = versionParts(b)
        for (index in 0 until maxOf(left.size, right.size)) {
            val x = left.getOrElse(index) { 0 }
            val y = right.getOrElse(index) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    /** 把 HTTP 状态码归类；2xx 返回 null。 */
    fun errorKindForHttp(code: Int, rateLimitRemaining: String?): UpdateCheckError? {
        if (code in 200..299) return null
        if (code == 429) return UpdateCheckError.RATE_LIMIT
        if (code == 403 && rateLimitRemaining?.trim() == "0") return UpdateCheckError.RATE_LIMIT
        if (code == 404) return UpdateCheckError.NO_RELEASE
        return UpdateCheckError.HTTP
    }

    /** 把底层异常归类为可展示的失败原因。 */
    fun classifyFailure(error: Throwable): UpdateCheckError = when (error) {
        is UpdateCheckException -> error.kind
        is TimeoutException, is SocketTimeoutException, is InterruptedIOException -> UpdateCheckError.TIMEOUT
        is IOException -> UpdateCheckError.NETWORK
        else -> UpdateCheckError.HTTP
    }

    /** 下载 APK 到 cache/updates，返回落盘文件；失败或取消时抛异常并删除半成品。 */
    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(directory, info.apkName.ifBlank { "guanlitong-${info.version}.apk" })
        if (target.exists()) target.delete()

        val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            try {
                val code = connection.responseCode
                if (code !in 200..299) error("下载失败：HTTP $code")
                val total = info.apkSize.takeIf { it > 0 }
                    ?: connection.contentLengthLong.coerceAtLeast(0L)
                var downloaded = 0L
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(CHUNK)
                        while (true) {
                            // 取消后最多再等一次读取就退出，并由外层 catch 删除半成品。
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            downloaded += count
                            onProgress(downloaded, total)
                        }
                    }
                }
                if (info.apkSize > 0 && target.length() != info.apkSize) {
                    error("下载不完整：${target.length()} / ${info.apkSize}")
                }
            } catch (t: Throwable) {
                // 网络失败、校验失败或协程取消都不能把半截 APK 留在缓存里。
                target.delete()
                throw t
            }
        } finally {
            connection.disconnect()
        }
        target
    }

    /** 用系统浏览器打开 Release 页，作为无法自动更新时的兜底入口。 */
    fun openReleasesPage(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(UpdateSource.releasesPage))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** 安装未知来源应用的权限是否已经打开。 */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** 跳到系统的「安装未知应用」总开关页面。 */
    fun openInstallPermissionSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** 用系统安装器打开下载好的 APK。 */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    // ── 检查实现 ────────────────────────────────────────────

    private fun remainingMs(deadlineNanos: Long): Long =
        ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)

    private fun attemptFetch(totalTimeoutMs: Long): UpdateCheckResult {
        val deadline = System.nanoTime() + totalTimeoutMs * 1_000_000L
        val latestFuture = CompletableFuture.supplyAsync({ requestRelease(UpdateSource.latestUrl) }, executor)
        val listFuture = CompletableFuture.supplyAsync({ requestReleases(UpdateSource.listUrl) }, executor)
        val latest = awaitEndpoint(latestFuture, deadline)
        val list = awaitEndpoint(listFuture, deadline)
        return combine(latest, list)
    }

    private fun <T> awaitEndpoint(
        future: CompletableFuture<Endpoint<T>>,
        deadlineNanos: Long,
    ): Endpoint<T> = try {
        future.get(remainingMs(deadlineNanos), TimeUnit.MILLISECONDS)
    } catch (timeout: TimeoutException) {
        future.cancel(true)
        Endpoint.Err(UpdateCheckError.TIMEOUT)
    } catch (failure: ExecutionException) {
        Endpoint.Err(classifyFailure(failure.cause ?: failure))
    } catch (interrupted: InterruptedException) {
        Thread.currentThread().interrupt()
        Endpoint.Err(UpdateCheckError.TIMEOUT)
    }

    private fun combine(
        latest: Endpoint<JSONObject>,
        list: Endpoint<JSONArray>,
    ): UpdateCheckResult {
        val candidates = buildList {
            (latest as? Endpoint.Ok)?.value?.let { add(it) }
            (list as? Endpoint.Ok)?.value?.let { array ->
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.let { add(it) }
                }
            }
        }
        val best = candidates.asSequence()
            .mapNotNull { parseRelease(it) }
            .reduceOrNull { best, next ->
                if (compareVersions(next.version, best.version) > 0) next else best
            }
        if (best != null) return UpdateCheckResult.Success(best)

        val errors = listOfNotNull(
            (latest as? Endpoint.Err)?.error,
            (list as? Endpoint.Err)?.error,
        )
        // 至少有一个端点正常响应、只是没有 APK 资产时，按「没有可安装版本」处理。
        if (errors.isEmpty()) return UpdateCheckResult.Failure(UpdateCheckError.NO_RELEASE)
        return UpdateCheckResult.Failure(errors.minByOrNull { it.priority } ?: UpdateCheckError.HTTP)
    }

    private fun requestRelease(url: String): Endpoint<JSONObject> = try {
        Endpoint.Ok(JSONObject(requestText(url)))
    } catch (t: Throwable) {
        Endpoint.Err(classifyFailure(t))
    }

    private fun requestReleases(url: String): Endpoint<JSONArray> = try {
        Endpoint.Ok(JSONArray(requestText(url)))
    } catch (t: Throwable) {
        Endpoint.Err(classifyFailure(t))
    }

    private sealed interface Endpoint<out T> {
        data class Ok<T>(val value: T) : Endpoint<T>
        data class Err(val error: UpdateCheckError) : Endpoint<Nothing>
    }

    private class UpdateCheckException(val kind: UpdateCheckError) : Exception("update check failed: $kind")

    // ── JSON / 网络 ─────────────────────────────────────────

    private fun parseRelease(json: JSONObject): UpdateInfo? {
        if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) return null
        val tag = json.optString("tag_name").trim()
        val version = tag.removePrefix("v").removePrefix("V")
        // 只认形如 1.2.3 的正式版本，避免把 nightly / beta 之类的 tag 当成更新。
        if (!version.matches(Regex("\\d+(\\.\\d+)*"))) return null

        val assets = json.optJSONArray("assets") ?: JSONArray()
        var apk: JSONObject? = null
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                apk = asset
                break
            }
        }
        val asset = apk ?: return null
        val url = asset.optString("browser_download_url").takeIf { it.isNotBlank() } ?: return null
        return UpdateInfo(
            version = version,
            tag = tag,
            title = json.optString("name").ifBlank { tag },
            notes = json.optString("body").trim(),
            apkUrl = url,
            apkName = asset.optString("name"),
            apkSize = asset.optLong("size"),
        )
    }

    private fun versionParts(version: String): List<Int> =
        version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .split('.')
            .map { segment -> segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    private fun requestText(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            val code = connection.responseCode
            errorKindForHttp(code, connection.getHeaderField("X-RateLimit-Remaining"))
                ?.let { throw UpdateCheckException(it) }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

/** 自动检查的节流：启动时最多每 12 小时查一次，手动检查不受限制。 */
object UpdatePrefs {
    private const val FILE = "guanlitong_update"
    private const val KEY_LAST_CHECK = "last_check"
    const val INTERVAL_MS = 12 * 60 * 60 * 1000L

    /** 纯时间判断，便于单测；缺少记录（0）视为已到期。 */
    fun isDue(lastCheckMs: Long, nowMs: Long, intervalMs: Long = INTERVAL_MS): Boolean =
        lastCheckMs <= 0L || nowMs - lastCheckMs > intervalMs

    fun shouldAutoCheck(context: Context): Boolean {
        val last = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CHECK, 0L)
        return isDue(last, System.currentTimeMillis())
    }

    fun markChecked(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
            .apply()
    }
}
