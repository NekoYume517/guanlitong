package com.sdmu.guanlitong.plugin

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * 插件页面导航：按页面类型选择宿主预声明的 Activity。
 *
 * 每次 open 都是新 Activity 实例，系统返回栈负责逐层退出；
 * 这里不维护任何页内栈，也不注册 BackHandler。
 */
object PluginNavigator {

    /** 路由不是插件路由、插件或页面不存在时返回 false，交给调用方走原有路由。 */
    fun open(context: Context, route: String): Boolean {
        val parsed = PluginRoutes.parse(route) ?: return false
        return open(context, parsed.pluginId, parsed.pageId)
    }

    fun open(
        context: Context,
        pluginId: String,
        pageId: String,
        argsJson: String = "{}",
    ): Boolean {
        val plugin = PluginRegistry.plugin(pluginId) ?: return false
        if (!PluginRegistry.isEnabled(context, pluginId)) {
            Toast.makeText(context, "插件已停用", Toast.LENGTH_SHORT).show()
            return true
        }
        val page = plugin.manifest.pages.firstOrNull { it.id == pageId } ?: return false
        val intent = when (page.type) {
            PluginPageType.NATIVE -> PluginPageActivity.intent(context, pluginId, pageId, argsJson)
            PluginPageType.WEB -> PluginWebActivity.intent(context, pluginId, page, argsJson)
        }
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }
}
