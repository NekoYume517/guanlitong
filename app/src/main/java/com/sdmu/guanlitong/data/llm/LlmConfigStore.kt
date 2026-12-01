package com.sdmu.guanlitong.data.llm

import android.content.Context
import com.sdmu.guanlitong.data.Secrets
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * 大模型配置存储：单文件 SharedPreferences，JSON 数组按保存顺序排列。
 *
 * - API Key 只以 [Secrets]（Keystore AES/GCM）加密后的 `keySealed` 落盘，
 *   并列的 `keyMask` 只是保存时算好的脱敏串，读取列表不需要解密；
 * - Keystore 不可用时拒绝写入该条配置，绝不退化成明文；
 * - 不打印、不记录任何 Key，路由也不会携带 Key。
 */
class LlmConfigStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    /** 界面用的配置列表；读不出密钥时视为没有密钥，不把密文当值展示。 */
    fun load(): List<StoredConfig> = synchronized(LOCK) {
        val array = readRaw()
        buildList {
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let(::toStored)?.let(::add)
            }
        }
    }

    fun count(): Int = synchronized(LOCK) { readRaw().length() }

    /**
     * 按需解密一条配置的 API Key，只给「获取模型」这类即时请求使用。
     * 解不开时返回 null，不抛异常，也不会产生明文落盘。
     */
    fun apiKeyOf(id: String): String? = synchronized(LOCK) {
        val array = readRaw()
        val index = indexOf(array, id)
        if (index < 0) return null
        val sealed = array.getJSONObject(index).optString(FIELD_KEY_SEALED)
        if (sealed.isEmpty()) return null
        runCatching { Secrets.decrypt(sealed) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * 新增一条配置；已满 [LlmConfigPolicy.MAX_SLOTS] 或密钥无法安全加密时返回 null。
     * 调用方负责先做表单校验。
     */
    fun add(
        providerId: String,
        name: String,
        baseUrl: String,
        model: String,
        apiKey: String,
        apiFormat: LlmApiFormat = LlmApiFormat.AUTO,
        contextWindow: Int? = null,
        supportsVision: Boolean = false,
        disableReasoning: Boolean = false,
        credentialKind: LlmCredentialKind = LlmCredentialKind.API_KEY,
        accountId: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): String? = synchronized(LOCK) {
        val array = readRaw()
        if (!LlmConfigPolicy.canAdd(array.length())) return null
        val sealed = Secrets.encrypt(apiKey.trim()) ?: return null
        val sealedHeaders = if (headers.isEmpty()) {
            null
        } else {
            Secrets.encrypt(JSONObject(headers).toString()) ?: return null
        }
        val id = UUID.randomUUID().toString()
        val entry = JSONObject()
            .put(FIELD_ID, id)
            .put(FIELD_PROVIDER, providerId)
            .put(FIELD_NAME, name.trim())
            .put(FIELD_BASE_URL, LlmConfigPolicy.normalizeBaseUrl(baseUrl))
            .put(FIELD_MODEL, model.trim())
            .put(FIELD_KEY_SEALED, sealed)
            .put(FIELD_KEY_MASK, LlmConfigPolicy.maskKey(apiKey))
            .put(FIELD_API_FORMAT, apiFormat.id)
            .put(FIELD_SUPPORTS_VISION, supportsVision)
            .put(FIELD_DISABLE_REASONING, disableReasoning)
            .put(FIELD_CREDENTIAL_KIND, credentialKind.id)
        accountId?.takeIf { it.isNotBlank() }?.let { entry.put(FIELD_ACCOUNT_ID, it) }
        sealedHeaders?.let { entry.put(FIELD_HEADERS_SEALED, it) }
        contextWindow?.takeIf { it > 0 }?.let { entry.put(FIELD_CONTEXT_WINDOW, it) }
        array.put(entry)
        writeRaw(array)
        // 第一条配置自动成为当前配置；已有有效选中项时不打扰用户的选择。
        if (selectedIdLocked(array) == null) {
            prefs.edit().putString(KEY_SELECTED_ID, id).apply()
        }
        id
    }

    /**
     * 更新一条配置。`apiKey` 为 null 表示沿用旧密钥；
     * 传入新密钥但加密失败时整次更新放弃，避免把配置改成「半保存」状态。
     */
    fun update(
        id: String,
        providerId: String,
        name: String,
        baseUrl: String,
        model: String,
        apiKey: String?,
        apiFormat: LlmApiFormat = LlmApiFormat.AUTO,
        contextWindow: Int? = null,
        supportsVision: Boolean = false,
        disableReasoning: Boolean = false,
        credentialKind: LlmCredentialKind = LlmCredentialKind.API_KEY,
        accountId: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): Boolean = synchronized(LOCK) {
        val array = readRaw()
        val index = indexOf(array, id)
        if (index < 0) return false
        val existing = array.getJSONObject(index)
        val sealedHeaders = if (headers.isEmpty()) {
            null
        } else {
            Secrets.encrypt(JSONObject(headers).toString()) ?: return false
        }
        val entry = JSONObject()
            .put(FIELD_ID, id)
            .put(FIELD_PROVIDER, providerId)
            .put(FIELD_NAME, name.trim())
            .put(FIELD_BASE_URL, LlmConfigPolicy.normalizeBaseUrl(baseUrl))
            .put(FIELD_MODEL, model.trim())
            .put(FIELD_API_FORMAT, apiFormat.id)
            .put(FIELD_SUPPORTS_VISION, supportsVision)
            .put(FIELD_DISABLE_REASONING, disableReasoning)
            .put(FIELD_CREDENTIAL_KIND, credentialKind.id)
        accountId?.takeIf { it.isNotBlank() }?.let { entry.put(FIELD_ACCOUNT_ID, it) }
        sealedHeaders?.let { entry.put(FIELD_HEADERS_SEALED, it) }
        contextWindow?.takeIf { it > 0 }?.let { entry.put(FIELD_CONTEXT_WINDOW, it) }

        if (apiKey == null) {
            // 沿用旧密钥；旧条目读不出密钥时也不伪造一个空密钥。
            existing.optString(FIELD_KEY_SEALED, "").takeIf { it.isNotEmpty() }
                ?.let { entry.put(FIELD_KEY_SEALED, it) }
            existing.optString(FIELD_KEY_MASK, "").takeIf { it.isNotEmpty() }
                ?.let { entry.put(FIELD_KEY_MASK, it) }
        } else {
            val sealed = Secrets.encrypt(apiKey.trim()) ?: return false
            entry.put(FIELD_KEY_SEALED, sealed)
                .put(FIELD_KEY_MASK, LlmConfigPolicy.maskKey(apiKey))
        }

        array.put(index, entry)
        writeRaw(array)
        true
    }

    fun remove(id: String) = synchronized(LOCK) {
        val array = readRaw()
        val next = JSONArray()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optString(FIELD_ID) != id) next.put(item)
        }
        writeRaw(next)
        // 删除了当前配置时改选剩余第一条；没有剩余就清空选中项。
        val selected = prefs.getString(KEY_SELECTED_ID, null)?.takeIf { it.isNotBlank() }
        if (selected != null && indexOf(next, selected) < 0) {
            val first = next.optJSONObject(0)?.optString(FIELD_ID)?.takeIf { it.isNotBlank() }
            if (first != null) {
                prefs.edit().putString(KEY_SELECTED_ID, first).apply()
            } else {
                prefs.edit().remove(KEY_SELECTED_ID).apply()
            }
        }
    }

    fun clear() = synchronized(LOCK) {
        prefs.edit().remove(KEY_ENTRIES).remove(KEY_SELECTED_ID).apply()
    }

    /** 当前选中的配置 id；指向不存在的条目时返回 null，但不写脏值。 */
    fun selectedId(): String? = synchronized(LOCK) { selectedIdLocked(readRaw()) }

    /** 选中列表内存在的配置；id 不存在时返回 false。 */
    fun select(id: String): Boolean = synchronized(LOCK) {
        val array = readRaw()
        if (indexOf(array, id) < 0) return false
        prefs.edit().putString(KEY_SELECTED_ID, id).apply()
        true
    }

    fun selected(): StoredConfig? = synchronized(LOCK) {
        val array = readRaw()
        val id = selectedIdLocked(array) ?: return null
        toStored(array.getJSONObject(indexOf(array, id)))
    }

    /**
     * 官方账号登录成功后写入/更新唯一的 `deepseek_account` 配置。
     * 已存在则原 id 更新；不存在且有空槽则新增并自动选中；满 5 条返回 FULL。
     * token 仍走 [Secrets] 加密，绝不落明文。
     */
    fun upsertDeepSeekAccount(
        token: String,
        displayName: String,
        model: String = "deepseek-flash",
        accountId: String? = null,
        headers: Map<String, String> = emptyMap(),
        disableReasoning: Boolean = false,
    ): DeepSeekAccountUpsertResult = synchronized(LOCK) {
        val array = readRaw()
        val accountEntries = (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            if (item.optString(FIELD_PROVIDER) == LlmProviders.DEEPSEEK_ACCOUNT_ID) {
                i to item
            } else {
                null
            }
        }
        val plan = planDeepSeekAccountUpsert(
            existingAccountIds = accountEntries.map { (_, item) -> storedAccountId(item) },
            accountId = accountId,
            totalConfigs = array.length(),
        )
        if (plan == DeepSeekAccountUpsertPlan.Full) {
            return DeepSeekAccountUpsertResult.FULL
        }
        val sealed = Secrets.encrypt(token.trim())
            ?: return DeepSeekAccountUpsertResult.ENCRYPTION_FAILED
        val sealedHeaders = if (headers.isEmpty()) {
            null
        } else {
            Secrets.encrypt(JSONObject(headers).toString())
                ?: return DeepSeekAccountUpsertResult.ENCRYPTION_FAILED
        }

        val target = accountEntries.firstOrNull { (_, item) ->
            storedAccountId(item) == accountId
        }
        val id = target?.second?.optString(FIELD_ID)?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString()
        val resolvedName = displayName.trim()
            .ifBlank { LlmProviders.deepSeekAccount.displayName }
        val entry = JSONObject()
            .put(FIELD_ID, id)
            .put(FIELD_PROVIDER, LlmProviders.DEEPSEEK_ACCOUNT_ID)
            .put(FIELD_NAME, resolvedName)
            .put(FIELD_BASE_URL, LlmProviders.deepSeekAccount.baseUrl)
            .put(FIELD_MODEL, model.trim().ifBlank { LlmProviders.deepSeekAccount.defaultModel })
            .put(FIELD_KEY_SEALED, sealed)
            .put(FIELD_KEY_MASK, LlmConfigPolicy.maskKey(token))
            .put(FIELD_API_FORMAT, LlmApiFormat.CHAT_COMPLETIONS.id)
            .put(FIELD_CONTEXT_WINDOW, LlmModelCatalog.DEFAULT_CONTEXT_WINDOW)
            .put(FIELD_SUPPORTS_VISION, true)
            .put(FIELD_DISABLE_REASONING, disableReasoning)
            .put(FIELD_CREDENTIAL_KIND, LlmCredentialKind.DEEPSEEK_ACCOUNT.id)
        accountId?.takeIf { it.isNotBlank() }?.let { entry.put(FIELD_ACCOUNT_ID, it) }
        sealedHeaders?.let { entry.put(FIELD_HEADERS_SEALED, it) }

        if (target != null) {
            array.put(target.first, entry)
            writeRaw(array)
            prefs.edit().putString(KEY_SELECTED_ID, id).apply()
            DeepSeekAccountUpsertResult.UPDATED
        } else {
            array.put(entry)
            writeRaw(array)
            prefs.edit().putString(KEY_SELECTED_ID, id).apply()
            DeepSeekAccountUpsertResult.CREATED
        }
    }

    /** 只移除指定账号的配置；若它是选中项，[remove] 会按现有规则顺延。 */
    fun removeDeepSeekAccount(accountId: String?) = synchronized(LOCK) {
        val array = readRaw()
        val id = (0 until array.length()).firstNotNullOfOrNull { i ->
            val item = array.optJSONObject(i) ?: return@firstNotNullOfOrNull null
            if (item.optString(FIELD_PROVIDER) == LlmProviders.DEEPSEEK_ACCOUNT_ID &&
                storedAccountId(item) == accountId
            ) {
                item.optString(FIELD_ID).takeIf { it.isNotBlank() }
            } else {
                null
            }
        }
        if (id != null) remove(id)
    }

    private fun storedAccountId(entry: JSONObject): String? =
        entry.optString(FIELD_ACCOUNT_ID).trim().takeIf { it.isNotEmpty() }

    private fun readHeaders(entry: JSONObject): Map<String, String> {
        val sealed = entry.optString(FIELD_HEADERS_SEALED).takeIf { it.isNotEmpty() } ?: return emptyMap()
        return runCatching {
            val json = JSONObject(Secrets.decrypt(sealed) ?: return emptyMap())
            json.keys().asSequence().associateWith { key -> json.optString(key) }
        }.getOrDefault(emptyMap())
    }

    private fun toStored(entry: JSONObject): StoredConfig? {
        val id = entry.optString(FIELD_ID).takeIf { it.isNotBlank() } ?: return null
        val providerId = entry.optString(FIELD_PROVIDER).takeIf { it.isNotBlank() } ?: LlmProviders.CUSTOM_ID
        val name = entry.optString(FIELD_NAME)
        // 旧条目没有 keyMask 时用解密结果补算；解不开就当作没有密钥，绝不展示密文。
        val mask = entry.optString(FIELD_KEY_MASK).takeIf { it.isNotEmpty() }
            ?: entry.optString(FIELD_KEY_SEALED).takeIf { it.isNotEmpty() }
                ?.let { runCatching { Secrets.decrypt(it) }.getOrNull() }
                ?.let(LlmConfigPolicy::maskKey)
                .orEmpty()
        val contextWindow = if (entry.has(FIELD_CONTEXT_WINDOW) && !entry.isNull(FIELD_CONTEXT_WINDOW)) {
            entry.optInt(FIELD_CONTEXT_WINDOW).takeIf { it > 0 }
        } else {
            null
        }
        return StoredConfig(
            id = id,
            providerId = providerId,
            name = name.trim(),
            baseUrl = entry.optString(FIELD_BASE_URL),
            model = entry.optString(FIELD_MODEL),
            apiKeyMasked = mask,
            hasApiKey = mask.isNotEmpty(),
            apiFormat = LlmApiFormat.fromId(entry.optString(FIELD_API_FORMAT)),
            contextWindow = contextWindow,
            supportsVision = entry.optBoolean(FIELD_SUPPORTS_VISION, false),
            disableReasoning = parseDisableReasoning(entry),
            credentialKind = LlmCredentialKind.fromId(entry.optString(FIELD_CREDENTIAL_KIND)),
            accountId = entry.optString(FIELD_ACCOUNT_ID).trim().takeIf { it.isNotEmpty() },
            headers = readHeaders(entry),
        )
    }

    private fun readRaw(): JSONArray {
        val text = prefs.getString(KEY_ENTRIES, null) ?: return JSONArray()
        return runCatching { JSONArray(text) }.getOrElse { JSONArray() }
    }

    private fun writeRaw(array: JSONArray) {
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    private fun indexOf(array: JSONArray, id: String): Int {
        for (i in 0 until array.length()) {
            if (array.optJSONObject(i)?.optString(FIELD_ID) == id) return i
        }
        return -1
    }

    private fun selectedIdLocked(array: JSONArray): String? {
        val id = prefs.getString(KEY_SELECTED_ID, null)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return id.takeIf { indexOf(array, it) >= 0 }
    }

    internal companion object {
        const val PREF_NAME = "guanlitong_llm"
        const val KEY_ENTRIES = "configs"
        const val KEY_SELECTED_ID = "selected_id"

        const val FIELD_ID = "id"
        const val FIELD_PROVIDER = "provider"
        const val FIELD_NAME = "name"
        const val FIELD_BASE_URL = "baseUrl"
        const val FIELD_MODEL = "model"
        const val FIELD_KEY_SEALED = "keySealed"
        const val FIELD_KEY_MASK = "keyMask"
        const val FIELD_API_FORMAT = "apiFormat"
        const val FIELD_CONTEXT_WINDOW = "contextWindow"
        const val FIELD_SUPPORTS_VISION = "supportsVision"
        const val FIELD_DISABLE_REASONING = "disableReasoning"
        const val FIELD_CREDENTIAL_KIND = "credentialKind"
        const val FIELD_ACCOUNT_ID = "accountId"
        const val FIELD_HEADERS_SEALED = "headersSealed"

        /** 进程内可能存在多个实例（各页面各自 new），跨实例写操作串行化。 */
        val LOCK = Any()
    }
}

/**
 * 读取「取消思考」开关；旧配置没有该字段或写入了 null 时回退 false。
 * 纯函数，便于 JVM 单测验证兼容回退。
 */
internal fun parseDisableReasoning(entry: JSONObject): Boolean =
    if (entry.has(LlmConfigStore.FIELD_DISABLE_REASONING) &&
        !entry.isNull(LlmConfigStore.FIELD_DISABLE_REASONING)
    ) {
        entry.optBoolean(LlmConfigStore.FIELD_DISABLE_REASONING, false)
    } else {
        false
    }

/** 存储层的配置投影；不含明文密钥，界面只看到脱敏值。 */
data class StoredConfig(
    val id: String,
    val providerId: String,
    val name: String,
    val baseUrl: String,
    val model: String,
    val apiKeyMasked: String,
    val hasApiKey: Boolean,
    val apiFormat: LlmApiFormat = LlmApiFormat.AUTO,
    val contextWindow: Int? = null,
    val supportsVision: Boolean = false,
    val disableReasoning: Boolean = false,
    val credentialKind: LlmCredentialKind = LlmCredentialKind.API_KEY,
    val accountId: String? = null,
    val headers: Map<String, String> = emptyMap(),
) {
    /** 交给界面与路由的只读投影；明文密钥不会出现在这里。 */
    fun toConfig(): LlmConfig = LlmConfig(
        id = id,
        providerId = providerId,
        name = name,
        baseUrl = baseUrl,
        model = model,
        apiKeyMasked = apiKeyMasked,
        apiFormat = apiFormat,
        contextWindow = contextWindow,
        supportsVision = supportsVision,
        disableReasoning = disableReasoning,
        credentialKind = credentialKind,
        accountId = accountId,
        headers = headers,
    )
}

/** 官方账号写入配置的结果；页面只需要区分 Full/加密失败并提示。 */
enum class DeepSeekAccountUpsertResult {
    UPDATED,
    CREATED,
    FULL,
    ENCRYPTION_FAILED,
}