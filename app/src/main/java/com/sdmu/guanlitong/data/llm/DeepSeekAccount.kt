package com.sdmu.guanlitong.data.llm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.TimeZone
import java.util.UUID

/** DeepSeek 平台账号的展示信息；contact 字段只用于界面展示与脱敏。 */
data class DeepSeekUser(
    val id: String?,
    val email: String,
    val mobile: String?,
    val mobileNumber: String?,
    val name: String?,
    val picture: String?,
) {
    val displayName: String
        get() = name?.trim()?.takeIf { it.isNotEmpty() } ?: "DeepSeek 账号"

    val initial: String
        get() = displayName.take(1).uppercase()

    /** 手机号留首 3 末 4，邮箱只留首字符与域名。 */
    val maskedContact: String
        get() {
            val contact = mobileNumber?.takeIf { it.isNotBlank() }
                ?: mobile?.takeIf { it.isNotBlank() }
                ?: email
            if (contact.isBlank()) return ""
            if (contact.contains('@')) {
                val local = contact.substringBefore('@')
                val domain = contact.substringAfter('@', "")
                val head = local.take(1)
                return if (domain.isBlank()) "$head***" else "$head***@$domain"
            }
            val digits = contact.filter { it.isDigit() }
            return when {
                digits.length >= 7 -> digits.take(3) + "****" + digits.takeLast(4)
                digits.length > 2 -> digits.take(1) + "****" + digits.takeLast(1)
                else -> "***"
            }
        }
}

data class DeepSeekAttempt(
    val authorizeUrl: String,
    val authorizeId: String,
    val verifier: String,
    val state: String,
    val redirectUri: String,
    val expiresAt: Long,
)

data class DeepSeekSession(val token: String, val user: DeepSeekUser?)

data class DeepSeekWallet(val currency: String, val balance: String) {
    /** 金额统一保留两位小数；非法值返回 null，由调用方决定是否显示。 */
    fun amountText(): String? = formatMoney(currency, balance)
}

data class DeepSeekBalance(
    val normalWallets: List<DeepSeekWallet>,
    val bonusWallets: List<DeepSeekWallet>,
) {
    fun preferredNormal(): DeepSeekWallet? =
        normalWallets.firstOrNull { it.currency.equals("CNY", ignoreCase = true) }
            ?: normalWallets.firstOrNull()

    fun preferredBonus(): DeepSeekWallet? =
        bonusWallets.firstOrNull { it.currency.equals("CNY", ignoreCase = true) }
            ?: bonusWallets.firstOrNull()
}

sealed interface DeepSeekResult<out T> {
    data class Success<T>(val value: T) : DeepSeekResult<T>

    /** 只含可读文案或状态码；[authInvalid] 表示 401/40003，调用方应清本地登录态。 */
    data class Failure(val message: String, val authInvalid: Boolean = false) : DeepSeekResult<Nothing>
}

/**
 * DSH 桌面端的官方账号流程移植：auth_init → WebView 授权 → auth_exchange。
 *
 * 平台对普通 HTTP 客户端有 WAF，所有请求必须带浏览器 UA 与 Origin/Referer。
 * 解析函数全部独立可 JVM 单测；网络函数只在 IO 上执行，不打印 token。
 */
object DeepSeekAccountApi {

    const val PLATFORM = "https://platform.deepseek.com"
    private const val TIMEOUT_MS = 25_000

    /** DSH 脚本实测通过的客户端版本号。 */
    private const val CLIENT_VERSION = "0.2.1-rc.2"
    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun pkceChallenge(verifier: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256")
                .digest(verifier.toByteArray(Charsets.UTF_8)),
        )

    fun isUnauthorized(httpCode: Int, root: JSONObject?): Boolean {
        if (httpCode == 401) return true
        if (root == null) return false
        return root.optInt("code", 0) == 40003 ||
            root.optJSONObject("data")?.optInt("biz_code", 0) == 40003
    }

    /**
     * @param redirectUri 必须是已启动的 [DeepSeekCallbackServer] 给出的真实地址；
     *   调用方先监听再 auth_init，不能只拼一个没人监听的端口。
     */
    suspend fun begin(redirectUri: String): DeepSeekResult<DeepSeekAttempt> =
        withContext(Dispatchers.IO) {
        val verifier = randomUrlSafe(32)
        val state = randomUrlSafe(32)
        val body = JSONObject()
            .put("code_challenge", pkceChallenge(verifier))
            .put("code_challenge_method", "S256")
            .put("state", state)
            .put("redirect_uri", redirectUri)
            .put("locale", "zh_CN")
            .put("login_source", "web")
        when (val result = postJson("/auth-api/v0/dsh/auth_init", body, token = null)) {
            is DeepSeekResult.Success -> {
                when (val parsed = parseAuthInit(
                    root = result.value,
                    verifier = verifier,
                    state = state,
                    redirectUri = redirectUri,
                    nowMillis = System.currentTimeMillis(),
                )) {
                    is DeepSeekResult.Success -> DeepSeekResult.Success(
                        parsed.value.copy(authorizeUrl = withDarkTheme(parsed.value.authorizeUrl)),
                    )
                    is DeepSeekResult.Failure -> parsed
                }
            }
            is DeepSeekResult.Failure -> result
        }
    }

    /** 与桌面端一致地给授权页带上深色主题；已有 theme 参数时不重复。 */
    private fun withDarkTheme(url: String): String = when {
        url.contains("theme=") -> url
        url.contains('?') -> "$url&theme=dark"
        else -> "$url?theme=dark"
    }

    suspend fun exchange(
        attempt: DeepSeekAttempt,
        code: String,
        deviceId: String,
    ): DeepSeekResult<DeepSeekSession> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("code", code)
            .put("code_verifier", attempt.verifier)
            .put("redirect_uri", attempt.redirectUri)
            .put("device_id", deviceId)
            .put("device_model", "android-arm64")
            .put("os_version", "Android ${android.os.Build.VERSION.RELEASE}")
        when (val result = postJson("/auth-api/v0/dsh/auth_exchange", body, token = null)) {
            is DeepSeekResult.Success -> parseExchange(result.value)
            is DeepSeekResult.Failure -> result
        }
    }

    suspend fun profile(token: String): DeepSeekResult<DeepSeekUser> =
        withContext(Dispatchers.IO) {
            when (val result = getJson("/auth-api/v0/users/current", token)) {
                is DeepSeekResult.Success -> parseProfile(result.value)
                is DeepSeekResult.Failure -> result
            }
        }

    suspend fun balance(token: String): DeepSeekResult<DeepSeekBalance> =
        withContext(Dispatchers.IO) {
            when (val result = getJson("/api/v0/users/get_user_summary", token)) {
                is DeepSeekResult.Success -> parseBalance(result.value)
                is DeepSeekResult.Failure -> result
            }
        }

    /** 退出只做 best-effort：无论平台是否成功，调用方都已清本地 token。 */
    suspend fun logout(token: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                postJson("/auth-api/v0/users/logout", JSONObject(), token)
            }
        }
    }

    /** 登录页销毁时取消仍未完成的授权；失败静默。 */
    suspend fun cancel(attempt: DeepSeekAttempt) {
        withContext(Dispatchers.IO) {
            runCatching {
                postJson(
                    "/auth-api/v0/dsh/auth_cancel",
                    JSONObject()
                        .put("authorize_id", attempt.authorizeId)
                        .put("code_verifier", attempt.verifier),
                    token = null,
                )
            }
        }
    }

    // ── 纯解析 ────────────────────────────────────────────────

    fun parseAuthInit(
        root: JSONObject,
        verifier: String,
        state: String,
        redirectUri: String,
        nowMillis: Long,
    ): DeepSeekResult<DeepSeekAttempt> {
        val data = bizData(root) ?: return failureOf(root)
        val authorizeUrl = data.optString("authorize_url").trim()
        val authorizeId = data.optString("authorize_id").trim()
        if (authorizeUrl.isEmpty()) return DeepSeekResult.Failure("登录链接缺失")
        if (authorizeId.isEmpty()) return DeepSeekResult.Failure("授权标识缺失")
        val expiresIn = data.optLong("expires_in", 0L)
        return DeepSeekResult.Success(
            DeepSeekAttempt(
                authorizeUrl = authorizeUrl,
                authorizeId = authorizeId,
                verifier = verifier,
                state = state,
                redirectUri = redirectUri,
                expiresAt = if (expiresIn > 0) nowMillis + expiresIn * 1000 else 0L,
            ),
        )
    }

    fun parseExchange(root: JSONObject): DeepSeekResult<DeepSeekSession> {
        val data = bizData(root) ?: return failureOf(root)
        val token = data.optString("token").trim()
        if (token.isEmpty()) return DeepSeekResult.Failure("登录凭证缺失")
        val user = data.optJSONObject("user")?.let(::userOf)
        return DeepSeekResult.Success(DeepSeekSession(token, user))
    }

    fun parseProfile(root: JSONObject): DeepSeekResult<DeepSeekUser> {
        val data = bizData(root) ?: return failureOf(root)
        return DeepSeekResult.Success(userOf(data.optJSONObject("user") ?: data))
    }

    fun parseBalance(root: JSONObject): DeepSeekResult<DeepSeekBalance> {
        val data = bizData(root) ?: return failureOf(root)
        val normal = data.optJSONArray("normal_wallets")
        val bonus = data.optJSONArray("bonus_wallets")
        if (normal == null && bonus == null) {
            return DeepSeekResult.Failure("没有返回余额信息")
        }
        return DeepSeekResult.Success(
            DeepSeekBalance(
                normalWallets = walletsOf(normal),
                bonusWallets = walletsOf(bonus),
            ),
        )
    }

    /** 供存储层把明文用户 JSON 还原成展示模型。 */
    fun userOf(json: JSONObject): DeepSeekUser {
        val profile = json.optJSONObject("id_profile")
        fun clean(value: String?): String? =
            value?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        return DeepSeekUser(
            id = clean(json.optString("id")),
            email = clean(json.optString("email")).orEmpty(),
            mobile = clean(json.optString("mobile")),
            mobileNumber = clean(json.optString("mobile_number")),
            name = clean(profile?.optString("name")) ?: clean(json.optString("name")),
            picture = clean(profile?.optString("picture")) ?: clean(json.optString("picture")),
        )
    }

    // ── HTTP ─────────────────────────────────────────────────

    private fun bizData(root: JSONObject): JSONObject? {
        if (root.optInt("code", -1) != 0) return null
        val data = root.optJSONObject("data") ?: return null
        if (data.optInt("biz_code", -1) != 0) return null
        return data.optJSONObject("biz_data") ?: JSONObject()
    }

    private fun failureOf(root: JSONObject): DeepSeekResult.Failure {
        val code = root.optInt("code", 0)
        val data = root.optJSONObject("data")
        val bizCode = data?.optInt("biz_code", 0) ?: 0
        val authInvalid = code == 40003 || bizCode == 40003
        val message = data?.optString("biz_msg").orEmpty()
            .ifBlank { data?.optString("message").orEmpty() }
            .ifBlank { root.optString("msg").orEmpty() }
            .ifBlank {
                val shown = if (code != 0) code else bizCode
                if (shown != 0) "请求失败（code $shown）" else "请求失败"
            }
        return DeepSeekResult.Failure(message, authInvalid)
    }

    private fun postJson(
        path: String,
        body: JSONObject,
        token: String?,
    ): DeepSeekResult<JSONObject> = request(
        path = path,
        method = "POST",
        body = body.toString(),
        token = token,
    )

    private fun getJson(path: String, token: String?): DeepSeekResult<JSONObject> =
        request(path = path, method = "GET", body = null, token = token)

    private fun request(
        path: String,
        method: String,
        body: String?,
        token: String?,
    ): DeepSeekResult<JSONObject> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(PLATFORM + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                applyClientHeaders(this, token)
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (body != null) {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }
                return DeepSeekResult.Failure(
                    message = "请求失败（HTTP $code）",
                    authInvalid = code == 401,
                )
            }
            val text = conn.inputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
                ?: return DeepSeekResult.Failure("返回内容无法解析")
            if (isUnauthorized(code, json)) {
                return DeepSeekResult.Failure(failureOf(json).message, authInvalid = true)
            }
            DeepSeekResult.Success(json)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            DeepSeekResult.Failure("无法连接")
        } finally {
            conn?.disconnect()
        }
    }

    private fun applyClientHeaders(conn: HttpURLConnection, token: String?) {
        conn.setRequestProperty("User-Agent", BROWSER_UA)
        conn.setRequestProperty("Origin", PLATFORM)
        conn.setRequestProperty("Referer", "$PLATFORM/")
        conn.setRequestProperty("x-client-bundle-id", "")
        conn.setRequestProperty("x-client-platform", "web")
        conn.setRequestProperty("x-client-version", CLIENT_VERSION)
        conn.setRequestProperty("x-client-locale", "zh_CN")
        conn.setRequestProperty("x-client-timezone-offset", timezoneOffsetSeconds().toString())
        if (token != null) conn.setRequestProperty("x-dsh-auth-token", token)
    }

    private fun timezoneOffsetSeconds(): Int =
        TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000

    private fun walletsOf(array: JSONArray?): List<DeepSeekWallet> {
        array ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val currency = item.optString("currency").trim()
            val balance = item.optString("balance").trim()
            if (currency.isEmpty() && balance.isEmpty()) return@mapNotNull null
            DeepSeekWallet(currency = currency, balance = balance)
        }
    }

    private fun randomUrlSafe(bytes: Int): String {
        val data = ByteArray(bytes)
        SecureRandom().nextBytes(data)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data)
    }

    /** 仅测试与日志安全需要：设备 id 由存储层持久化，不能每次随机换。 */
    fun newDeviceId(): String = UUID.randomUUID().toString()
}
