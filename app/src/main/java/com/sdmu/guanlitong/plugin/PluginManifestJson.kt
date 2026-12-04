package com.sdmu.guanlitong.plugin

import org.json.JSONArray
import org.json.JSONObject

/**
 * 动态插件 zip 内 `manifest.json` 的解析。
 *
 * 只解析声明，不加载 dex；入口注册阶段就靠它把功能入口/小组件注册进统一注册表。
 */
object PluginManifestJson {

    fun parse(text: String): PluginManifest {
        val o = JSONObject(text)
        val id = o.optString("id")
        require(PluginRoutes.isValidId(id)) { "非法插件 id: $id" }
        val manifest = PluginManifest(
            id = id,
            name = o.optString("name").ifBlank { id },
            version = o.optInt("version", 1),
            apiVersion = o.optInt("apiVersion", PLUGIN_API_VERSION),
            composeVersion = o.optString("composeVersion").takeIf { it.isNotBlank() },
            minHostVersion = o.optString("minHostVersion"),
            hostVersionConstraints = parseHostVersions(o),
            entryClass = o.optString("entryClass"),
            permissions = o.optJSONArray("permissions").toStringSet(),
            pages = parsePages(o.optJSONArray("pages")),
            entries = parseEntries(o.optJSONArray("entries")),
            widgets = parseWidgets(o.optJSONArray("widgets")),
            accounts = parseAccounts(o.optJSONArray("accounts")),
            sha256 = o.optString("sha256").takeIf { it.isNotBlank() },
            signature = o.optString("signature").takeIf { it.isNotBlank() },
        )
        manifest.icon = o.optString("icon")
        return manifest
    }

    private fun parsePages(array: JSONArray?): List<PluginPageDecl> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            val id = o.optString("id")
            if (!PluginRoutes.isValidId(id)) return@mapNotNull null
            PluginPageDecl(
                id = id,
                title = o.optString("title").ifBlank { id },
                type = if (o.optString("type").equals("web", true)) {
                    PluginPageType.WEB
                } else {
                    PluginPageType.NATIVE
                },
                hideHeader = o.optBoolean("hideHeader", false),
                webEntry = o.optString("webEntry").ifBlank { "index.html" },
            )
        }
    }

    private fun parseEntries(array: JSONArray?): List<PluginEntryDecl> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            val id = o.optString("id")
            val pageId = o.optString("pageId").ifBlank { o.optString("page") }
            if (!PluginRoutes.isValidId(id) || !PluginRoutes.isValidId(pageId)) return@mapNotNull null
            PluginEntryDecl(
                id = id,
                pageId = pageId,
                title = o.optString("title").ifBlank { id },
                subtitle = o.optString("subtitle"),
                serviceId = o.optString("serviceId").ifBlank { o.optString("service") }
                    .takeIf { it.isNotBlank() },
                icon = o.optString("icon"),
                quick = o.optBoolean("quick", false),
            )
        }
    }

    /**
     * hostVersion / hostVersions / hostVersionConstraints 三个键都接受；
     * hostVersion 可以是字符串或数组，数组内多个条件 OR。
     */
    private fun parseHostVersions(o: JSONObject): List<String> {
        val result = mutableListOf<String>()
        fun add(value: Any?) {
            when (value) {
                is JSONArray -> (0 until value.length()).forEach { index ->
                    value.optString(index).takeIf { it.isNotBlank() }?.let(result::add)
                }
                is String -> value.takeIf { it.isNotBlank() }?.let(result::add)
                else -> Unit
            }
        }
        add(o.opt("hostVersion"))
        add(o.opt("hostVersions"))
        add(o.opt("hostVersionConstraints"))
        return result.distinct()
    }

    private fun parseAccounts(array: JSONArray?): List<PluginAccountDecl> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            val id = o.optString("id")
            val pageId = o.optString("pageId").ifBlank { o.optString("page") }
            if (!PluginRoutes.isValidId(id) || !PluginRoutes.isValidId(pageId)) {
                return@mapNotNull null
            }
            PluginAccountDecl(
                id = id,
                title = o.optString("title").ifBlank { id },
                subtitle = o.optString("subtitle"),
                serviceId = o.optString("serviceId").ifBlank { o.optString("service") }
                    .takeIf { it.isNotBlank() },
                pageId = pageId,
            )
        }
    }

    private fun parseWidgets(array: JSONArray?): List<PluginWidgetDecl> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val o = array.optJSONObject(index) ?: return@mapNotNull null
            val key = o.optString("key")
            if (key.isBlank()) return@mapNotNull null
            PluginWidgetDecl(
                key = key,
                title = o.optString("title").ifBlank { key },
                subtitle = o.optString("subtitle"),
                sizes = o.optJSONArray("sizes").toStringSet().ifEmpty {
                    setOf("small", "medium", "large")
                },
                desktopEnabled = o.optBoolean("desktopEnabled", false),
                defaultSize = o.optString("defaultSize").ifBlank { "medium" },
                order = o.optInt("order", 0),
                autoAdd = o.optBoolean("autoAdd", true),
                pageId = o.optString("pageId").ifBlank { o.optString("page") }
                    .takeIf { PluginRoutes.isValidId(it) },
                desktopTitle = o.optString("desktopTitle").takeIf { it.isNotBlank() },
                desktopSubtitle = o.optString("desktopSubtitle").takeIf { it.isNotBlank() },
                desktopText = o.optString("desktopText").takeIf { it.isNotBlank() },
                desktopAccent = o.optString("desktopAccent").takeIf { it.isNotBlank() },
                preferredSize = o.optString("preferredSize").takeIf { it.isNotBlank() },
                spanX = o.optInt("spanX", 0).takeIf { it > 0 }?.coerceIn(1, 2),
                spanY = o.optInt("spanY", 0).takeIf { it > 0 }?.coerceIn(1, 4),
                slot = o.optInt("slot", -1).takeIf { it >= 0 },
            ).also { it.icon = o.optString("icon") }
        }
    }

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        return (0 until length()).mapNotNull { index ->
            optString(index).takeIf { it.isNotBlank() }
        }.toSet()
    }
}
