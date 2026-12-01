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
        if (cookies["JSESSIONID"].isNullOrBlank()) {
            throw SportsyunException(SportsyunErrorKind.AUTH, "账号或密码不正确")
        }
        // 默认密码被接受时，站点会直接给出「更改密码」表单；会话可用，先要求改密。
        if (SportsyunPasswordChange.isChangePage(body)) {
            SportsyunSession(
                cookies.filterKeys { it == "JSESSIONID" }.toMap(),
                requiresPasswordChange = true,
            )
        } else {
            // index.jsp may already issue a pre-authentication JSESSIONID. It is needed for
            // the POST, but cannot prove that the credentials were accepted.
            val isStudent = SportsyunLoginResponse.isStudentFramePage(body) &&
                cookies["JSESSIONID"]?.isNotBlank() == true
            if (!isStudent) {
                val message = SportsyunLoginResponse.errorMessage(body)
                throw SportsyunException(
                    SportsyunErrorKind.AUTH,
                    if (message.isBlank()) "账号或密码不正确" else message.take(100),
                )
            }
            session()
        }
    }

    /**
     * 原生改密：字段与 [SPORTSYUN_PASSWORD_PATH] 页面脚本实际提交的一致。
     * 成功页会在末尾输出 `alert('修改密码成功！')`；失败页输出具体原因。
     */
    suspend fun changePassword(oldPassword: String, newPassword: String, studentId: String): Unit =
        withContext(Dispatchers.IO) {
            if (cookies["JSESSIONID"].isNullOrBlank()) {
                throw SportsyunException(SportsyunErrorKind.AUTH, "请先登录体测账号")
            }
            if (studentId.isBlank()) {
                throw SportsyunException(SportsyunErrorKind.AUTH, "缺少学号，无法修改密码")
            }
            if (newPassword.length < 6) {
                throw SportsyunException(SportsyunErrorKind.AUTH, "密码长度不能小于6位")
            }
            val body = request(
                "servlet/adminservlet",
                method = "POST",
                form = linkedMapOf(
                    "oldpwd" to oldPassword,
                    "newpwd" to "",
                    "okpwd" to newPassword,
                    "password" to newPassword,
                    "xh" to studentId,
                    "operType" to "301",
                    "submit" to "提   交",
                ),
            )
            val result = SportsyunPasswordChange.result(body)
            if (!result.success) {
                throw SportsyunException(
                    SportsyunErrorKind.AUTH,
                    result.message.ifBlank { "密码修改没有成功，请重试" },
                )
            }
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
        if (SportsyunPasswordChange.isChangePage(body)) {
            throw SportsyunException(SportsyunErrorKind.PASSWORD_REQUIRED, "请先修改登录密码")
        }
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

/**
 * 登录结果判定。
 *
 * 实测：错误账号返回 HTTP 200，页面同样带 `/student/common/head.jsp` 框架，
 * 差别只在一段 `alert("用户或者密码有误，请重新登录！")` 和跳回 `index.jsp` 的脚本。
 * 因此不能只看 head.jsp 子串，也不能把登录前就存在的 JSESSIONID 当成功证据。
 * 成功样本（真实成功页）尚未匿名留存，这里只做有证据支持的最小安全判定。
 */
/** 「更改密码」JSP 的结构与提交结果：成功/失败都以末尾的 alert 文本返回。 */
internal object SportsyunPasswordChange {
    data class Result(val success: Boolean, val message: String)

    fun isChangePage(html: String): Boolean {
        val document = org.jsoup.Jsoup.parse(html)
        return document.selectFirst("input[name=oldpwd]") != null &&
            document.selectFirst("input[name=operType][value=301]") != null
    }

    fun result(html: String): Result {
        val dynamic = ALERT.findAll(html)
            .map { it.groupValues[1].trim() }
            .filter { message -> message.isNotBlank() && STATIC.none(message::contains) }
        if (dynamic.any { it.contains("成功") }) return Result(true, dynamic.last())
        return Result(false, dynamic.lastOrNull { it.length <= 100 }.orEmpty())
    }

    private val ALERT = Regex("""alert\(\s*['"]([^'"]*)['"]\s*\)""")
    private val STATIC = listOf(
        "请输入新密码",
        "请确认新密码",
        "两次输入的密码不一样",
        "密码长度不能小于6位",
    )
}

internal object SportsyunLoginResponse {
    private val ERROR_WORDS = listOf("错误", "有误", "失败", "不正确", "无效")
    private val ALERT = Regex("""alert\(\s*["']([^"']*)["']""")
    private val INDEX_REDIRECT = Regex("""location(?:\.href)?\s*=\s*['"]/?index\.jsp""", RegexOption.IGNORE_CASE)

    fun isStudentFramePage(html: String): Boolean {
        val document = org.jsoup.Jsoup.parse(html)
        // 登录表单回显页不是学生框架页。
        if (document.select("input[name=userName], input[name=passwd], input[name=operType]").isNotEmpty()) {
            return false
        }
        if (hasErrorSignal(document)) return false
        return document.select("frame[src], iframe[src]").any { element ->
            val path = runCatching { URI(element.attr("src")).path }.getOrNull().orEmpty()
            path.endsWith("student/common/head.jsp")
        }
    }

    fun errorMessage(html: String): String {
        val alert = ALERT.findAll(html)
            .map { it.groupValues[1].replace(Regex("\\s+"), " ").trim() }
            .firstOrNull { message -> ERROR_WORDS.any(message::contains) }
        if (!alert.isNullOrBlank()) {
            return alert.substringBefore("请重新").substringBefore("重新登录")
                .trimEnd('，', ',', '。', ' ').ifBlank { alert }
        }
        val text = org.jsoup.Jsoup.parse(html).text().replace(Regex("\\s+"), " ").trim()
        return text.takeIf { it.length <= 200 && ERROR_WORDS.any(it::contains) }.orEmpty()
    }

    private fun hasErrorSignal(document: org.jsoup.nodes.Document): Boolean {
        val scripts = document.select("script").joinToString(" ") { it.data() }
        return ERROR_WORDS.any(scripts::contains) || INDEX_REDIRECT.containsMatchIn(scripts)
    }
}
