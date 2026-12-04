package com.sdmu.guanlitong.plugin

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.Color
import com.sdmu.guanlitong.data.DashboardStore
import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.LoginMode
import com.sdmu.guanlitong.data.SchoolService
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.data.WidgetSize
import com.sdmu.guanlitong.data.WidgetType
import com.sdmu.guanlitong.data.registry.EntryRegistry
import com.sdmu.guanlitong.data.registry.WidgetCatalog
import com.sdmu.guanlitong.data.registry.WidgetDescriptor
import com.sdmu.guanlitong.ui.account.AccountSections
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class PluginSource { COMPILED, LOCAL }

/** 已安装插件：清单 + 目录（动态插件）或已编译模块（仓库内示例）。 */
data class InstalledPlugin(
    val manifest: PluginManifest,
    val dir: File?,
    val compiledModule: PluginModule?,
    val source: PluginSource = PluginSource.LOCAL,
)

/**
 * 插件注册表：
 * - 启动/安装时扫描 `filesDir/plugins/{id}/manifest.json`（.gyt 解压后的目录），
 * - 或注册编译期内置模块（P1 示例，仅 Debug），
 * - 启用状态下把入口/服务/小组件写进 [EntryRegistry] / [WidgetCatalog]。
 *
 * 插件可单独停用：停用只反注册入口/组件/账号页并保留文件，重新启用立即恢复。
 * 注册/激活阶段不加载 dex；页面/小组件真正展示时才由 [PluginLoader] 懒加载。
 */
object PluginRegistry {
    private const val TAG = "PluginRegistry"
    private const val PLUGIN_ACCENT = 0xFF5C6BC0
    private const val PREFS = "plugin_state"

    private val plugins = LinkedHashMap<String, InstalledPlugin>()
    private val active = mutableSetOf<String>()
    private val ownedFeatures = mutableMapOf<String, MutableSet<String>>()
    private val ownedWidgets = mutableMapOf<String, MutableSet<String>>()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 新插件默认启用；开关按插件 id 持久化。 */
    fun isEnabled(context: Context, pluginId: String): Boolean =
        prefs(context).getBoolean("enabled_$pluginId", true)

    /**
     * 单独启用/停用一个插件。
     * - 停用：反注册入口/组件/账号页，从概览摘掉组件，保留文件与安装记录；
     * - 启用：重新校验并注册，注册表 revision 立即更新。
     */
    @Synchronized
    fun setEnabled(context: Context, pluginId: String, enabled: Boolean): Boolean {
        val plugin = plugins[pluginId] ?: return false
        if (enabled) {
            if (plugin.source == PluginSource.LOCAL) {
                val dir = plugin.dir ?: return false
                PluginVerifier.verifyDetailed(plugin.manifest, dir)?.let {
                    Log.w(TAG, "启用 ${plugin.id()} 失败：$it")
                    return false
                }
            }
            activate(plugin)
            prefs(context).edit().putBoolean("enabled_$pluginId", true).apply()
            DashboardStore.get(context).ensurePluginWidgets(WidgetCatalog.all())
        } else {
            deactivate(pluginId)
            prefs(context).edit().putBoolean("enabled_$pluginId", false).apply()
            DashboardStore.get(context).detachPluginWidgets(pluginId)
        }
        _revision.value++
        return true
    }

    @Synchronized
    fun install(context: Context) {
        val root = File(context.applicationContext.filesDir, "plugins")
        if (!root.isDirectory) return
        root.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            if (plugins.containsKey(dir.name)) return@forEach
            val manifestFile = File(dir, "manifest.json")
            if (!manifestFile.isFile) return@forEach
            val manifest = runCatching { PluginManifestJson.parse(manifestFile.readText()) }
                .onFailure { Log.w(TAG, "解析插件清单失败：${dir.name}", it) }
                .getOrNull() ?: return@forEach
            if (manifest.id != dir.name) {
                Log.w(TAG, "插件目录与 id 不一致：dir=${dir.name} id=${manifest.id}")
                return@forEach
            }
            val reason = PluginVerifier.verifyDetailed(manifest, dir)
            if (reason != null) {
                Log.w(TAG, "拒绝插件 ${manifest.id}：$reason")
                return@forEach
            }
            val plugin = InstalledPlugin(manifest, dir, null, PluginSource.LOCAL)
            register(plugin)
            if (isEnabled(context, manifest.id)) activate(plugin)
        }
    }

    @Synchronized
    fun registerModule(context: Context, module: PluginModule) {
        val manifest = module.manifest()
        val pages = module.pages().map { it.toDecl() }
        val effective = manifest.copy(pages = pages.ifEmpty { manifest.pages })
        val dir = File(context.applicationContext.filesDir, "plugins/${manifest.id}").apply { mkdirs() }
        val plugin = InstalledPlugin(effective, dir, module, PluginSource.COMPILED)
        register(plugin)
        if (isEnabled(context, manifest.id)) activate(plugin)
    }

    /**
     * .gyt 安装完成后的注册。返回 false 表示 id 与内置服务冲突或属于编译期内置插件。
     * 同 id 的旧本地插件会先停用，再注册新版本；停用状态保留。
     */
    @Synchronized
    fun registerInstalled(context: Context, manifest: PluginManifest, dir: File): Boolean {
        if (plugins[manifest.id]?.source == PluginSource.COMPILED) return false
        if (plugins[manifest.id] == null && EntryRegistry.serviceById(manifest.id) != null) {
            return false
        }
        val enabled = isEnabled(context, manifest.id)
        plugins.remove(manifest.id)?.let { deactivate(manifest.id) }
        val plugin = InstalledPlugin(manifest, dir, null, PluginSource.LOCAL)
        register(plugin)
        if (enabled) activate(plugin)
        _revision.value++
        return true
    }

    /** 卸载：反注册并清掉加载缓存；调用方负责删除插件目录。 */
    @Synchronized
    fun unregister(context: Context, pluginId: String): Boolean {
        plugins.remove(pluginId) ?: return false
        deactivate(pluginId)
        prefs(context).edit().remove("enabled_$pluginId").apply()
        _revision.value++
        return true
    }

    @Synchronized
    fun plugin(pluginId: String): InstalledPlugin? = plugins[pluginId]

    @Synchronized
    fun all(): List<InstalledPlugin> = plugins.values.toList()

    fun pageDecl(pluginId: String, pageId: String): PluginPageDecl? =
        plugin(pluginId)?.manifest?.pages?.firstOrNull { it.id == pageId }

    /** 只加入安装记录，不注册入口。 */
    private fun register(plugin: InstalledPlugin) {
        val manifest = plugin.manifest
        if (plugins.containsKey(manifest.id)) return
        if (EntryRegistry.serviceById(manifest.id) != null) {
            Log.w(TAG, "跳过插件 ${manifest.id}：服务 id 已被占用")
            return
        }
        plugins[manifest.id] = plugin
        _revision.value++
    }

    /** 把启用插件的入口/服务/组件注册进宿主表。 */
    private fun activate(plugin: InstalledPlugin) {
        val manifest = plugin.manifest
        if (!active.add(manifest.id)) return
        if (EntryRegistry.serviceById(manifest.id) != null) {
            active.remove(manifest.id)
            return
        }

        EntryRegistry.registerService(
            SchoolService(
                id = manifest.id,
                name = manifest.name,
                summary = "插件",
                defaultUrl = "",
                loginMode = LoginMode.CREDENTIAL,
                icon = PluginIcons.resolve(
                    manifest.icon.ifBlank { manifest.entries.firstOrNull()?.icon ?: "" },
                ),
                accent = Color(PLUGIN_ACCENT),
                configurable = false,
                requiresAccount = false,
                showInFeatures = true,
                showInAccounts = false,
            )
        )

        val featureIds = mutableSetOf<String>()
        manifest.entries.forEach { entry ->
            if (manifest.pages.none { it.id == entry.pageId }) {
                Log.w(TAG, "跳过入口 ${entry.id}：页面 ${entry.pageId} 未声明")
                return@forEach
            }
            if (EntryRegistry.featureById(entry.id) != null) {
                Log.w(TAG, "跳过入口 ${entry.id}：id 已被占用")
                return@forEach
            }
            EntryRegistry.registerFeature(
                ServiceFeature(
                    id = entry.id,
                    serviceId = entry.serviceId ?: manifest.id,
                    title = entry.title,
                    subtitle = entry.subtitle,
                    icon = PluginIcons.resolve(entry.icon),
                    iconUrl = PluginIcons.fileUrl(PluginIcons.imageFile(plugin.dir, entry.icon)),
                    action = FeatureAction.Route(PluginRoutes.page(manifest.id, entry.pageId)),
                    defaultQuick = entry.quick,
                )
            )
            featureIds += entry.id
        }
        ownedFeatures[manifest.id] = featureIds

        val widgetKeys = mutableSetOf<String>()
        manifest.widgets.forEach { widget ->
            val key = "${manifest.id}.${widget.key}"
            val declaredSizes = widget.sizes
                .mapNotNull { size -> WidgetSize.entries.firstOrNull { it.key == size } }
                .toSet()
                .ifEmpty { WidgetSize.entries.toSet() }
            val requested = WidgetSize.entries.firstOrNull {
                it.key == (widget.preferredSize ?: widget.defaultSize)
            }
            val spanX = widget.spanX?.coerceIn(1, 2)
                ?: if (requested == WidgetSize.Small) 1 else 2
            val layoutSize = when {
                spanX <= 1 -> WidgetSize.Small
                requested == WidgetSize.Large -> WidgetSize.Large
                else -> WidgetSize.Medium
            }
            WidgetCatalog.register(
                WidgetDescriptor(
                    key = key,
                    title = widget.title,
                    subtitle = widget.subtitle,
                    icon = PluginIcons.resolve(widget.icon),
                    iconUrl = PluginIcons.fileUrl(PluginIcons.imageFile(plugin.dir, widget.icon)),
                    sizes = declaredSizes + layoutSize,
                    desktopEnabled = widget.desktopEnabled,
                    builtin = WidgetType.Plugin,
                    pluginId = manifest.id,
                    pluginWidgetKey = widget.key,
                    overviewContent = { widgetContext ->
                        PluginWidgetHost(manifest.id, widget.key, widgetContext)
                    },
                    defaultSize = layoutSize,
                    order = widget.order,
                    autoAdd = widget.autoAdd,
                    pageId = widget.pageId ?: manifest.pages.firstOrNull()?.id,
                    desktopTitle = widget.desktopTitle,
                    desktopSubtitle = widget.desktopSubtitle,
                    desktopText = widget.desktopText,
                    desktopAccent = widget.desktopAccent,
                    preferredSize = widget.preferredSize,
                    spanX = spanX,
                    spanY = widget.spanY?.coerceIn(1, 4) ?: 1,
                    slot = widget.slot,
                )
            )
            widgetKeys += key
        }
        ownedWidgets[manifest.id] = widgetKeys

        _revision.value++
    }

    /** 反注册入口/服务/组件，保留安装记录与文件。 */
    private fun deactivate(pluginId: String) {
        if (!active.remove(pluginId)) return
        ownedFeatures.remove(pluginId)?.forEach { EntryRegistry.unregisterFeature(it) }
        ownedWidgets.remove(pluginId)?.forEach { WidgetCatalog.unregister(it) }
        AccountSections.unregister(pluginId)
        EntryRegistry.unregisterService(pluginId)
        PluginLoader.forget(pluginId)
        _revision.value++
    }

    private fun InstalledPlugin.id(): String = manifest.id

    private fun PluginPage.toDecl(): PluginPageDecl = PluginPageDecl(
        id = id,
        title = title,
        type = type,
        hideHeader = hideHeader,
        webEntry = webEntry,
    )
}
