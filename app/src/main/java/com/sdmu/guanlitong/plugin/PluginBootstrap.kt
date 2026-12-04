package com.sdmu.guanlitong.plugin

import android.content.Context
import android.util.Log
import com.sdmu.guanlitong.data.DashboardStore
import com.sdmu.guanlitong.data.registry.WidgetCatalog
import com.sdmu.zkz.ZkzZwPluginModule

/**
 * 插件启动引导：扫描并注册已安装插件。
 *
 * 必须在任何页面读取 EntryRegistry 之前调用；项目没有 Application 类，
 * 因此挂在 PageRepositoryHolder.get() 的首次初始化里（MainActivity/PageActivity 都会经过）。
 */
object PluginBootstrap {
    private const val TAG = "PluginBootstrap"

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val app = context.applicationContext
            // 编译期内置插件：只声明一个页面/入口，不经过 dex。
            runCatching { PluginRegistry.registerModule(app, ZkzZwPluginModule()) }
                .onFailure { Log.w(TAG, "注册内置插件失败", it) }
            runCatching { PluginRegistry.install(app) }
                .onFailure { Log.w(TAG, "扫描动态插件失败", it) }
            // 插件组件按 manifest 声明的 order/defaultSize 自动放置；已放置/用户删除过的不会重复加。
            runCatching { DashboardStore.get(app).ensurePluginWidgets(WidgetCatalog.all()) }
                .onFailure { Log.w(TAG, "自动放置插件组件失败", it) }
            installed = true
        }
    }
}
