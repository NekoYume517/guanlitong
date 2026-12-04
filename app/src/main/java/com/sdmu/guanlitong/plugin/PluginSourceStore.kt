package com.sdmu.guanlitong.plugin

import android.content.Context
import org.json.JSONObject

/**
 * 记录插件是从哪个 GitHub 仓库/Release 装的，供插件详情展示来源与「从来源更新」。
 *
 * 只存公开仓库标识与 Release 元数据，不存任何凭据；按插件 id 索引。
 */
object PluginSourceStore {

    data class Source(
        val owner: String,
        val repo: String,
        val tag: String,
        val asset: String,
        val repoUrl: String,
    ) {
        val fullName: String get() = "$owner/$repo"
    }

    private const val PREFS = "plugin_source"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: Context, pluginId: String, source: Source) {
        val json = JSONObject()
            .put("owner", source.owner)
            .put("repo", source.repo)
            .put("tag", source.tag)
            .put("asset", source.asset)
            .put("repoUrl", source.repoUrl)
            .toString()
        prefs(context).edit().putString("src_$pluginId", json).apply()
    }

    fun get(context: Context, pluginId: String): Source? {
        val raw = prefs(context).getString("src_$pluginId", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val owner = o.optString("owner")
            val repo = o.optString("repo")
            if (owner.isBlank() || repo.isBlank()) return null
            Source(
                owner = owner,
                repo = repo,
                tag = o.optString("tag"),
                asset = o.optString("asset"),
                repoUrl = o.optString("repoUrl"),
            )
        }.getOrNull()
    }

    fun remove(context: Context, pluginId: String) {
        prefs(context).edit().remove("src_$pluginId").apply()
    }

    /** 反查：这个 GitHub 仓库装成了哪个插件（未装过返回 null）。 */
    fun findPluginId(context: Context, owner: String, repo: String): String? {
        prefs(context).all.forEach { (key, value) ->
            if (!key.startsWith("src_") || value !is String) return@forEach
            val o = runCatching { JSONObject(value) }.getOrNull() ?: return@forEach
            if (o.optString("owner").equals(owner, ignoreCase = true) &&
                o.optString("repo").equals(repo, ignoreCase = true)
            ) {
                return key.removePrefix("src_")
            }
        }
        return null
    }
}
