package com.sdmu.guanlitong.data.registry

import androidx.compose.ui.graphics.vector.ImageVector
import com.sdmu.guanlitong.data.WidgetSize
import com.sdmu.guanlitong.data.WidgetType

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
    val sizes: Set<WidgetSize>,
    val desktopEnabled: Boolean,
    val builtin: WidgetType? = null,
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

    init {
        BuiltinEntries.widgets.forEach { register(it) }
    }

    @Synchronized
    fun register(descriptor: WidgetDescriptor) {
        map[descriptor.key] = descriptor
    }

    @Synchronized
    fun all(): List<WidgetDescriptor> = map.values.toList()

    @Synchronized
    fun byKey(key: String?): WidgetDescriptor? = key?.let { map[it] }

    /** 仅桌面可用的组件，顺序即配置页展示顺序。 */
    fun desktopSpecs(): List<WidgetDescriptor> = all().filter { it.desktopEnabled }

    /** 供持久化层还原内置渲染类型；插件组件暂无内置枚举时返回 null。 */
    fun builtinByKey(key: String?): WidgetType? = byKey(key)?.builtin
}
