package com.sdmu.guanlitong.data.llm

import android.content.Context
import com.sdmu.guanlitong.data.Secrets
import org.json.JSONObject
import java.util.UUID

/**
 * DeepSeek 官方账号的本地存储：
 * token 用 [Secrets] 加密，用户展示字段明文；device_id 持久化保持稳定。
 * token 不写日志、不进路由，读取失败一律视为未登录。
 */
class DeepSeekAccountStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun token(): String? = synchronized(LOCK) {
        val sealed = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotEmpty() } ?: return null
        runCatching { Secrets.decrypt(sealed) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun user(): DeepSeekUser? = synchronized(LOCK) {
        val text = prefs.getString(KEY_USER, null)?.takeIf { it.isNotEmpty() } ?: return null
        runCatching { DeepSeekAccountApi.userOf(JSONObject(text)) }.getOrNull()
    }

    fun isLoggedIn(): Boolean = token() != null

    /** 加密失败时拒绝写入，绝不退化成明文 token。 */
    fun save(token: String, user: DeepSeekUser?): Boolean = synchronized(LOCK) {
        val sealed = Secrets.encrypt(token.trim()) ?: return false
        val editor = prefs.edit().putString(KEY_TOKEN, sealed)
        if (user != null) {
            editor.putString(KEY_USER, userToJson(user).toString())
        } else {
            editor.remove(KEY_USER)
        }
        editor.apply()
        true
    }

    fun clear() = synchronized(LOCK) {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_USER).apply()
    }

    /** 删除某条账号配置时，只清理 store 里同一个账号的最新展示态。 */
    fun clearIfAccount(accountId: String?) = synchronized(LOCK) {
        if (user()?.id == accountId) clear()
    }

    /** exchange 需要稳定的设备 id；首次生成后固定复用。 */
    fun deviceId(): String = synchronized(LOCK) {
        prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }?.let { return it }
        val id = DeepSeekAccountApi.newDeviceId()
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        id
    }

    private fun userToJson(user: DeepSeekUser): JSONObject = JSONObject()
        .put("id", user.id)
        .put("email", user.email)
        .put("mobile", user.mobile)
        .put("mobile_number", user.mobileNumber)
        .put("name", user.name)
        .put("picture", user.picture)

    private companion object {
        const val PREF_NAME = "guanlitong_deepseek_account"
        const val KEY_TOKEN = "token"
        const val KEY_USER = "user"
        const val KEY_DEVICE_ID = "device_id"
        val LOCK = Any()
    }
}
