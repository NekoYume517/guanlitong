package com.sdmu.guanlitong.data.express.pickup.storage

import android.content.Context
import android.util.Base64
import com.sdmu.guanlitong.data.Secrets
import org.json.JSONObject

/**
 * 快递平台凭据的加密落盘。
 *
 * 复用全 App 的 [Secrets]（Android Keystore AES/GCM），不额外引入 Jetpack Security。
 * 落盘内容是加密后的 JSON（token + extra + capturedAt），Keystore 不可用时不写明文。
 */
class CredentialStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("guanlitong_express_credentials", Context.MODE_PRIVATE)

    fun save(cred: SavedCredential) {
        val json = JSONObject().apply {
            put("token", cred.token)
            put("capturedAt", cred.capturedAt)
            val extra = JSONObject()
            cred.extra.forEach { (k, v) -> extra.put(k, v) }
            put("extra", extra)
        }
        val encrypted = Secrets.encrypt(json.toString()) ?: return
        prefs.edit().putString(cred.platform, encrypted).apply()
    }

    fun load(platform: String): SavedCredential? = try {
        val encrypted = prefs.getString(platform, null) ?: return null
        val plain = Secrets.decrypt(encrypted) ?: return null
        val json = JSONObject(plain)
        val extraJson = json.optJSONObject("extra") ?: JSONObject()
        val extra = buildMap { for (k in extraJson.keys()) put(k, extraJson.getString(k)) }
        SavedCredential(
            platform = platform,
            token = json.getString("token"),
            extra = extra,
            capturedAt = json.getLong("capturedAt"),
        )
    } catch (e: Exception) {
        null
    }

    fun clear(platform: String) {
        prefs.edit().remove(platform).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}

data class SavedCredential(
    val platform: String,
    val token: String,
    val extra: Map<String, String>,
    val capturedAt: Long,
)

/** Base64 工具（仅调试展示用，不用于安全） */
fun b64(s: String): String = Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP)
