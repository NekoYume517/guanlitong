package com.sdmu.guanlitong.data.registry

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.sdmu.guanlitong.data.WidgetSize
import com.sdmu.guanlitong.data.WidgetType
import com.sdmu.guanlitong.plugin.PluginWidgetContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 小组件的可注册描述。概览「添加小组件」面板与桌面小组件配置页只从这里读取，
 * 不再直接遍历 `WidgetType.entries`。
 *
 * [builtin] 指向现有的渲染与持久化枚举；插件等外部来源注册时可以为空，
 * 渲染侧按 [key] 再分派（见报告说明的二期插件渲染钩子）。
 */
data class WidgetDescriptor(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    /** 插件声明的图片图标（file://）；为空时用 [icon]。 */
    val iconUrl: String = "",
    val sizes: Set<WidgetSize>,
    val desktopEnabled: Boolean,
    val builtin: WidgetType? = null,
    /** 插件组件归属；内置组件为 null。 */
    val pluginId: String? = null,
    val pluginWidgetKey: String? = null,
    /** 概览卡片的插件 Compose 内容；桌面卡片只用声明的文案。 */
    val overviewContent: (@Composable (PluginWidgetContext) -> Unit)? = null,
    /** 插件声明的默认尺寸与排序权重；内置组件为空/0。 */
    val defaultSize: WidgetSize? = null,
    val order: Int = 0,
    /** 安装后是否自动放进概览；内置组件为 false。 */
    val autoAdd: Boolean = false,
    /** 点击宿主卡片容器时打开的插件页。 */
    val pageId: String? = null,
    /** 桌面通用卡片可自定义的文案与强调色。 */
    val desktopTitle: String? = null,
    val desktopSubtitle: String? = null,
    val desktopText: String? = null,
    val desktopAccent: String? = null,
    /** 首选尺寸；preferredSize 优先于 defaultSize。 */
    val preferredSize: String? = null,
    /** 列跨度 1=半宽 2=整行；为空按 preferredSize/defaultSize 推导。 */
    val spanX: Int? = null,
    /** 行跨度，作为最小高度倍数；不限制内容继续变高。 */
    val spanY: Int? = null,
    /** 首次自动放置的首选槽位（0 起）；为空按 order。 */
    val slot: Int? = null,
) {
    companion object {
        fun of(type: WidgetType): WidgetDescriptor = WidgetDescriptor(
            key = type.key,
            title = type.title,
            subtitle = type.subtitle,
            icon = type.icon,
            sizes = type.sizes,
            desktopEnabled = type.desktopEnabled,
            builtin = type,
        )
    }
}

/**
 * 小组件注册表：内置项由 [BuiltinEntries] 在初始化时登记，
 * 新增小组件（含插件）只需调用 [register] 一次，概览画廊与桌面配置自动出现。
 */
object WidgetCatalog {
    private val map = LinkedHashMap<String, WidgetDescriptor>()

    private val _revision = MutableStateFlow(0)

    /** 组件清单变更版本；概览画廊/桌面配置收集它刷新。 */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    init {
        BuiltinEntries.widgets.forEach { register(it) }
    }

    @Synchronized
    fun register(descriptor: WidgetDescriptor) {
        map[descriptor.key] = descriptor
        _revision.value++
    }

    @Synchronized
    fun unregister(key: String) {
        if (map.remove(key) != null) _revision.value++
    }

    /** 按插件声明的 order 稳定排序；同权重保持注册顺序（内置项先于插件项）。 */
    @Synchronized
    fun all(): List<WidgetDescriptor> = map.values.sortedBy { it.order }

    @Synchronized
    fun byKey(key: String?): WidgetDescriptor? = key?.let { map[it] }

    /** 仅桌面可用的组件，顺序即配置页展示顺序。 */
    fun desktopSpecs(): List<WidgetDescriptor> = all().filter { it.desktopEnabled }

    /** 供持久化层还原内置渲染类型；插件组件暂无内置枚举时返回 null。 */
    fun builtinByKey(key: String?): WidgetType? = byKey(key)?.builtin
}
