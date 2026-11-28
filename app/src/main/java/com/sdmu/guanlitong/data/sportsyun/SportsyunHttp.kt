package com.sdmu.guanlitong.data.sportsyun

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 内存 Cookie 传输；只有登录成功后 Repository 才接管会话。 */
class SportsyunHttp(private val baseUrl: String = SPORTSYUN_BASE_URL) {
    private val cookies = linkedMapOf<String, String>()

    suspend fun login(username: String, password: String): SportsyunSession = withContext(Dispatchers.IO) {
        cookies.clear()
        val landing = request("index.jsp")
        val flag = JsoupLoginFlag.read(landing)
        if (flag != "0") {
            throw SportsyunException(
                SportsyunErrorKind.PARSE,
                "体测网站的登录方式有变化，暂时不能登录",
            )
        }
        val body = request(
            "servlet/adminservlet",
            method = "POST",
            form = linkedMapOf(
                "operType" to "911",
                "loginflag" to flag,
                "loginType" to "0",
                "userName" to username,
                "passwd" to password,
            ),
        )
        val isStudent = body.contains("/student/common/head.jsp") &&
            cookies["JSESSIONID"]?.isNotBlank() == true
        if (!isStudent) {
            val message = JsoupErrorMessage.read(body)
            throw SportsyunException(
                SportsyunErrorKind.AUTH,
                if (message.isBlank()) "账号或密码不正确" else message.take(100),
            )
        }
        session()
    }

    suspend fun current(): String = authenticatedGet("student/queryHealthInfo.jsp")
    suspend fun history(): String = authenticatedGet("student/Historyhealth.jsp")
    suspend fun prescription(): String = authenticatedGet("sportPrescriptionServlet")
    suspend fun standards(): String = authenticatedGet("SportWeb/essential_info/health_standard/exerPFB.jsp")

    suspend fun restore(value: SportsyunSession) = withContext(Dispatchers.IO) {
        cookies.clear()
        cookies.putAll(value.cookies.filterKeys { it == "JSESSIONID" })
    }

    private fun session(): SportsyunSession = SportsyunSession(
        cookies.filterKeys { it == "JSESSIONID" }.toMap(),
    )

    private suspend fun authenticatedGet(path: String): String = withContext(Dispatchers.IO) {
        if (cookies["JSESSIONID"].isNullOrBlank()) {
            throw SportsyunException(SportsyunErrorKind.AUTH, "请先登录体测账号")
        }
        val url = resolve(path)
        val body = request(path)
        if (looksLoggedOut(body, url)) {
            throw SportsyunException(SportsyunErrorKind.AUTH, "体测登录已过期")
        }
        body
    }

    private fun request(
        path: String,
        method: String = "GET",
        form: Map<String, String>? = null,
        redirects: Int = 0,
    ): String {
        val url = resolve(path)
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
            setRequestProperty("Accept-Charset", "UTF-8,GB18030")
            if (cookies.isNotEmpty()) {
                setRequestProperty("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
            }
            if (form != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                val bytes = form.entries.joinToString("&") { (key, value) ->
                    "${encode(key)}=${encode(value)}"
                }.toByteArray(Charsets.UTF_8)
                setFixedLengthStreamingMode(bytes.size)
                outputStream.use { it.write(bytes) }
            }
        }
        try {
            val status = connection.responseCode
            captureCookies(connection)
            val location = connection.getHeaderField("Location")
            if (status in REDIRECTS && !location.isNullOrBlank()) {
                if (redirects >= MAX_REDIRECTS) throw IOException("重定向次数过多")
                return request(
                    path = URI(url).resolve(location).toString(),
                    redirects = redirects + 1,
                )
            }
            val bytes = readLimited(
                if (status >= 400) connection.errorStream else connection.inputStream,
            )
            val body = decode(bytes)
            if (status !in 200..299) {
                throw SportsyunException(
                    SportsyunErrorKind.SERVER,
                    "体测服务暂时不可用（HTTP $status）",
                )
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun captureCookies(connection: HttpURLConnection) {
        connection.headerFields.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }
            .values.flatten().forEach { raw ->
                val pair = raw.substringBefore(';')
                val separator = pair.indexOf('=')
                if (separator > 0) {
                    val key = pair.substring(0, separator).trim()
                    val value = pair.substring(separator + 1).trim()
                    if (value.isEmpty()) cookies.remove(key) else cookies[key] = value
                }
            }
    }

    private fun resolve(path: String): String {
        val base = if (baseUrl.endsWith('/')) baseUrl else "$baseUrl/"
        val url = URI(base).resolve(path).toString()
        val parsed = URI(url)
        val baseUri = URI(base)
        if (parsed.scheme != baseUri.scheme || parsed.host != baseUri.host || parsed.port != baseUri.port) {
            throw SportsyunException(SportsyunErrorKind.NETWORK, "体测服务地址不安全")
        }
        return url
    }

    private fun looksLoggedOut(body: String, requestedUrl: String): Boolean {
        if (URI(requestedUrl).path.endsWith("/index.jsp")) return true
        return body.contains("登录超时") || body.contains("请先登录") ||
            (body.contains("userName") && body.contains("passwd") && body.contains("operType"))
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decode(bytes: ByteArray): String {
        val utf8 = Charsets.UTF_8.newDecoder()
        return runCatching { utf8.decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
            .getOrElse { String(bytes, charset("GB18030")) }
    }

    private fun readLimited(stream: java.io.InputStream?): ByteArray {
        if (stream == null) return ByteArray(0)
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (out.size() + count > MAX_BODY_BYTES) throw IOException("响应内容过大")
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_REDIRECTS = 5
        private const val MAX_BODY_BYTES = 2 * 1024 * 1024
        private val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}

private object JsoupLoginFlag {
    fun read(html: String): String? = org.jsoup.Jsoup.parse(html)
        .selectFirst("input[name=loginflag]")?.attr("value")
}

private object JsoupErrorMessage {
    fun read(html: String): String {
        val text = org.jsoup.Jsoup.parse(html).body().text().replace(Regex("\\s+"), " ").trim()
        return text.substringBefore("重新登录").substringBefore("返回登录").takeIf {
            text.contains("错误") || text.contains("失败") || text.contains("不正确")
        }.orEmpty()
    }
}
