package com.sdmu.guanlitong.plugin

import android.content.Context
import android.util.Log
import dalvik.system.DexClassLoader
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 插件加载器：编译期模块直接返回；动态插件用 DexClassLoader 懒加载。
 *
 * 沿用旧项目验证过的做法：
 * - 父优先 ClassLoader，Compose/Kotlin/宿主 SDK 共享；
 * - dex 只读（Android 10+ W^X）；
 * - 每个插件/版本独立 odex 目录；
 * - 实例按 `id@version` 缓存，更新后旧类无法卸载，需进程重启生效。
 */
object PluginLoader {
    private const val TAG = "PluginLoader"
    private val cache = ConcurrentHashMap<String, PluginModule>()

    @Synchronized
    fun forget(pluginId: String) {
        cache.keys.filter { it.startsWith("$pluginId@") }.forEach { cache.remove(it) }
    }

    @Synchronized
    fun load(context: Context, plugin: InstalledPlugin): PluginModule {
        val key = "${plugin.manifest.id}@${plugin.manifest.version}"
        cache[key]?.let { return it }

        val module = plugin.compiledModule ?: loadDex(context.applicationContext, plugin)
        val manifest = module.manifest()
        require(manifest.id == plugin.manifest.id) { "插件 id 不一致" }
        require(manifest.apiVersion <= PLUGIN_API_VERSION) { "插件 API 版本过新" }
        cache[key] = module
        return module
    }

    private fun loadDex(context: Context, plugin: InstalledPlugin): PluginModule {
        val dir = plugin.dir ?: error("插件目录不存在")
        PluginVerifier.verifyDetailed(plugin.manifest, dir)?.let { error("插件校验失败：$it") }
        val entry = plugin.manifest.entryClass
        require(entry.isNotBlank()) { "插件 manifest 缺少 entryClass" }

        val dex = File(dir, "classes.dex")
        runCatching { dex.setReadOnly() }
        val optDir = File(
            context.cacheDir,
            "plugin-odex/${plugin.manifest.id}/${plugin.manifest.version}",
        ).apply { mkdirs() }
        val loader = DexClassLoader(dex.absolutePath, optDir.absolutePath, null, context.classLoader)
        Log.i(TAG, "加载插件 ${plugin.manifest.id}@${plugin.manifest.version}")
        return loader.loadClass(entry).getDeclaredConstructor().newInstance() as PluginModule
    }
}
