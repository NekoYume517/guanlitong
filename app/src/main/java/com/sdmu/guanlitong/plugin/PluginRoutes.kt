package com.sdmu.guanlitong.plugin

/**
 * 插件路由：`plugin/{pluginId}/{pageId}`。
 *
 * 路由只放稳定 id，参数（含敏感值）走 Intent extras 或内存句柄，不拼进路由字符串。
 * id 限制为字母数字与 `._-`，避免路径穿越和转义歧义。
 */
object PluginRoutes {
    const val PREFIX = "plugin"

    private val ID = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")

    fun isValidId(value: String?): Boolean = value != null && ID.matches(value)

    fun page(pluginId: String, pageId: String): String {
        require(isValidId(pluginId)) { "非法插件 id: $pluginId" }
        require(isValidId(pageId)) { "非法页面 id: $pageId" }
        return "$PREFIX/$pluginId/$pageId"
    }

    fun parse(route: String?): PluginPageRoute? {
        if (route.isNullOrBlank()) return null
        val path = route.substringBefore('?').trim('/')
        val segments = path.split('/')
        if (segments.size != 3 || segments[0] != PREFIX) return null
        val pluginId = segments[1]
        val pageId = segments[2]
        if (!isValidId(pluginId) || !isValidId(pageId)) return null
        return PluginPageRoute(pluginId, pageId)
    }
}

data class PluginPageRoute(val pluginId: String, val pageId: String)
