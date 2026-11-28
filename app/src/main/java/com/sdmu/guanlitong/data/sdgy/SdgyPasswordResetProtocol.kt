package com.sdmu.guanlitong.data.sdgy

import org.json.JSONArray
import org.json.JSONObject

/**
 * 官方山管 App 的旧密码改密协议。
 *
 * 请求体经 AES 后直接 POST 到 api/user/changePasswByOldPassw；Access-Token
 * 沿用登录返回的用户信息，即使登录响应同时要求打开改密网页也不改成网页表单。
 */
internal object SdgyPasswordResetProtocol {
    const val MIN_PASSWORD_LENGTH = 6

    fun requiredResetUrl(user: JSONObject): String? =
        user.optString("updateSecret_url").takeUnless { it.isBlank() || it == "null" }

    fun validationError(oldPassword: String, newPassword: String, confirmation: String): String? = when {
        oldPassword.isEmpty() -> "请输入旧密码"
        newPassword.length < MIN_PASSWORD_LENGTH -> "新密码至少 $MIN_PASSWORD_LENGTH 位"
        newPassword != confirmation -> "两次输入的新密码不一致"
        else -> null
    }

    /** 字段名和请求方式来自旧版 ModifyPwdActivity 与 MobileCampusUserInfoModel。 */
    fun requestBody(oldPassword: String, newPassword: String, confirmation: String): JSONObject {
        validationError(oldPassword, newPassword, confirmation)?.let { throw SdgyException(it) }
        return JSONObject()
            .put("passw", oldPassword)
            .put("passwNew", newPassword)
            .put("passwNewAgain", confirmation)
    }

    fun parseResponse(body: String, decrypt: (String) -> String): Any =
        parseEnvelope(body, decrypt)
}

/** 解析山管共用的 code/msg/data 外壳，业务错误原样携带服务端文案。 */
internal fun parseEnvelope(body: String, decrypt: (String) -> String): Any {
    val envelope = runCatching { JSONObject(body) }.getOrNull()
        ?: throw SdgyException("山管服务器返回了无法识别的数据")
    val code = envelope.optString("code")
    if (code != "0") {
        throw SdgyException(envelope.optString("msg").ifBlank { "业务错误 $code" }, code)
    }
    val data = envelope.opt("data")
    if (data !is String || data.isEmpty()) return JSONObject()
    val plain = try {
        decrypt(data)
    } catch (_: Exception) {
        throw SdgyException("山管服务器返回了无法识别的数据")
    }
    return try {
        if (plain.trimStart().startsWith("[")) JSONArray(plain) else JSONObject(plain)
    } catch (_: Exception) {
        throw SdgyException("山管服务器返回了无法识别的数据")
    }
}
