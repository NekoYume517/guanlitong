package com.sdmu.guanlitong.data.rating

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/**
 * 匿名评价服务客户端：HttpURLConnection + org.json，与现有网络层一致。
 *
 * 只负责请求与响应解析；token 生命周期、重绑和草稿由 [RatingRepository] 管。
 * 不打印 Cookie、token、学号或 IP。
 */
class RatingApi(
    private val baseUrl: String,
    private val deviceKeys: DeviceKeyStore = DeviceKeyStore(),
) {

    val configured: Boolean get() = baseUrl.isNotBlank()

    data class BindResult(val token: String, val expiresAt: Long)

    suspend fun bind(
        source: RatingSource,
        cookie: String?,
        sk: String?,
        accessToken: String?,
        uniqueCode: String?,
        schoolId: String?,
        upstreamDeviceId: String?,
        deviceKey: String,
        publicKeyBase64: String,
    ): BindResult = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("source", source.serverName)
            put("device_key", deviceKey)
            put("device_public_key", publicKeyBase64)
            when (source) {
                RatingSource.Jwxt, RatingSource.Grab -> put("cookie", cookie.orEmpty())
                RatingSource.Sdgy -> {
                    put("sk", sk.orEmpty())
                    put("access_token", accessToken.orEmpty())
                    put("unique_code", uniqueCode.orEmpty())
                    put("school_id", schoolId.orEmpty())
                    upstreamDeviceId?.takeIf { it.isNotBlank() }?.let { put("upstream_device_id", it) }
                }
            }
        }
        val response = execute("POST", "/v1/bind", body.toString().toByteArray(Charsets.UTF_8))
        if (response.code !in 200..299) throw errorOf(response)
        val json = runCatching { JSONObject(response.text) }.getOrNull()
            ?: throw RatingApiException("评价服务返回了无法识别的数据")
        val token = json.optString("token")
        if (token.isBlank()) throw RatingApiException("评价服务没有返回登录凭证")
        BindResult(token, json.optLong("expires_at"))
    }

    suspend fun submit(
        token: String,
        deviceKey: String,
        request: JSONObject,
    ): RemoteRating = withContext(Dispatchers.IO) {
        val body = request.toString().toByteArray(Charsets.UTF_8)
        val response = execute(
            "POST",
            "/v1/ratings",
            body,
            token = token,
            signature = SignedRequest(deviceKey, body),
        )
        if (response.code !in 200..299) throw errorOf(response)
        val json = runCatching { JSONObject(response.text) }.getOrNull()
            ?: throw RatingApiException("评价服务返回了无法识别的数据")
        RemoteRating.fromJson(json) ?: throw RatingApiException("评价服务返回了无法识别的数据")
    }

    suspend fun delete(token: String, deviceKey: String, ratingId: String): Boolean =
        withContext(Dispatchers.IO) {
            val response = execute(
                "DELETE",
                "/v1/ratings/${URLEncoder.encode(ratingId, "UTF-8")}",
                null,
                token = token,
                signature = SignedRequest(deviceKey, ByteArray(0)),
            )
            if (response.code !in 200..299) throw errorOf(response)
            true
        }

    suspend fun searchCourses(query: String): List<CourseSearchItem> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val response = execute("GET", "/v1/courses?limit=50&q=$encoded", null)
            if (response.code !in 200..299) throw errorOf(response)
            val json = runCatching { JSONObject(response.text) }.getOrNull()
                ?: throw RatingApiException("评价服务返回了无法识别的数据")
            val array = json.optJSONArray("items") ?: JSONArray()
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let(CourseSearchItem::fromJson)
            }
        }

    suspend fun summary(courseKey: String): RatingSummary = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(courseKey, "UTF-8")
        val response = execute("GET", "/v1/courses/$encoded/summary", null)
        if (response.code !in 200..299) throw errorOf(response)
        val json = runCatching { JSONObject(response.text) }.getOrNull()
            ?: throw RatingApiException("评价服务返回了无法识别的数据")
        RatingSummary.fromJson(json)
    }

    suspend fun myRating(token: String, courseKey: String): RemoteRating? =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(courseKey, "UTF-8")
            val response = execute("GET", "/v1/me/rating?course_key=$encoded", null, token = token)
            when {
                response.code == 404 -> null
                response.code !in 200..299 -> throw errorOf(response)
                else -> {
                    val json = runCatching { JSONObject(response.text) }.getOrNull()
                        ?: throw RatingApiException("评价服务返回了无法识别的数据")
                    RemoteRating.fromJson(json)
                }
            }
        }

    suspend fun myRatings(token: String): RatingHistory = withContext(Dispatchers.IO) {
        val response = execute("GET", "/v1/me/ratings", null, token = token)
        if (response.code !in 200..299) throw errorOf(response)
        val json = runCatching { JSONObject(response.text) }.getOrNull()
            ?: throw RatingApiException("评价服务返回了无法识别的数据")
        RatingHistory.fromJson(json)
    }

    // ── 请求 ────────────────────────────────────────────────

    private data class SignedRequest(val deviceKey: String, val rawBody: ByteArray)

    private data class ApiResponse(val code: Int, val text: String)

    private fun execute(
        method: String,
        endpoint: String,
        body: ByteArray?,
        token: String? = null,
        signature: SignedRequest? = null,
    ): ApiResponse {
        val url = baseUrl.trimEnd('/') + endpoint
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                token?.takeIf { it.isNotBlank() }?.let {
                    setRequestProperty("Authorization", "Bearer $it")
                }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                if (signature != null) {
                    setRequestProperty("X-Device-Key", signature.deviceKey)
                }
            }
            if (signature != null) {
                val timestamp = System.currentTimeMillis() / 1000
                val nonce = RatingSigning.newNonce()
                val path = runCatching { URL(url).path }.getOrDefault(endpoint.substringBefore('?'))
                val message = RatingSigning.signatureMessage(
                    method,
                    path,
                    signature.rawBody,
                    timestamp,
                    nonce,
                )
                connection.setRequestProperty("X-Timestamp", timestamp.toString())
                connection.setRequestProperty("X-Nonce", nonce)
                connection.setRequestProperty("X-Signature", deviceKeys.sign(message))
            }
            if (body != null) {
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return ApiResponse(code, text)
        } catch (e: SocketTimeoutException) {
            throw RatingApiException("评价服务连接超时，稍后再试")
        } catch (e: UnknownHostException) {
            throw RatingApiException("连不上评价服务，请检查网络")
        } catch (e: ConnectException) {
            throw RatingApiException("连不上评价服务，请检查网络")
        } catch (e: IOException) {
            throw RatingApiException("网络没连上，稍后再试")
        } finally {
            connection?.disconnect()
        }
    }

    private fun errorOf(response: ApiResponse): RatingApiException {
        val detail = parseDetail(response.text)
        // 服务端业务错误都是中文；Pydantic 校验错误是英文，统一换成可读文案。
        val readableDetail = detail.takeIf { it.any { ch -> ch.code in 0x4E00..0x9FFF } }
        val message = when {
            readableDetail != null -> readableDetail
            response.code == 422 -> "提交内容不符合要求，检查一下再提交"
            response.code == 429 -> "操作太频繁，稍后再试"
            response.code == 401 -> "登录凭证已失效，请重新登录"
            response.code == 403 -> "没有权限完成这个操作"
            response.code == 404 -> "没有找到这门课的评价"
            response.code in 500..599 -> "评价服务暂时不可用，稍后再试"
            else -> "评价服务返回了错误（${response.code}）"
        }
        return if (response.code == 401) {
            RatingAuthException(message)
        } else {
            RatingApiException(message, response.code)
        }
    }

    private fun parseDetail(text: String): String {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return ""
        val detail = json.opt("detail") ?: return ""
        if (detail is String) return detail.trim()
        if (detail is JSONArray && detail.length() > 0) {
            val first = detail.optJSONObject(0)
            return first?.optString("msg").orEmpty().trim()
        }
        return ""
    }
}

open class RatingApiException(
    message: String,
    val status: Int = 0,
) : Exception(message)

class RatingAuthException(message: String) : RatingApiException(message, 401)

/** 没有可用的教务或山管登录态。 */
class RatingLoginRequiredException : Exception("需要先登录教务或山管账号")

class RatingNotConfiguredException : RatingApiException("评价服务未配置")