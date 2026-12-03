package com.sdmu.guanlitong.data.rating

import android.content.Context
import com.sdmu.guanlitong.data.Secrets
import org.json.JSONObject

/**
 * 评价服务 token 的加密落盘。
 *
 * token 与学号身份、设备公钥绑定；[identityKey] 用来在切换账号后立即失效，
 * 绝不复用其他身份的 token。日志与界面都不打印 token。
 */
class RatingTokenStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("guanlitong_rating", Context.MODE_PRIVATE)

    data class Token(
        val token: String,
        val expiresAt: Long,
        val deviceKey: String,
        val identityKey: String,
    )

    fun load(): Token? {
        val sealed = prefs.getString(KEY_TOKEN, null) ?: return null
        val plain = Secrets.decrypt(sealed) ?: return null
        return runCatching {
            val json = JSONObject(plain)
            Token(
                token = json.optString("token"),
                expiresAt = json.optLong("expiresAt"),
                deviceKey = json.optString("deviceKey"),
                identityKey = json.optString("identityKey"),
            ).takeIf { it.token.isNotBlank() }
        }.getOrNull()
    }

    fun save(token: Token): Boolean {
        val payload = JSONObject()
            .put("token", token.token)
            .put("expiresAt", token.expiresAt)
            .put("deviceKey", token.deviceKey)
            .put("identityKey", token.identityKey)
            .toString()
        val sealed = Secrets.encrypt(payload) ?: return false
        prefs.edit().putString(KEY_TOKEN, sealed).apply()
        return true
    }

    fun clear() {
        prefs.edit().remove(KEY_TOKEN).apply()
    }

    private companion object {
        const val KEY_TOKEN = "token"
    }
}