package com.sdmu.guanlitong.data

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TipsAndUpdates
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.ui.graphics.vector.ImageVector
import com.sdmu.guanlitong.data.jwxt.GradeWidgetConfig
import com.sdmu.guanlitong.data.jwxt.parseGradeWidgetConfig
import com.sdmu.guanlitong.data.jwxt.toJson
import com.sdmu.guanlitong.data.registry.WidgetCatalog
import com.sdmu.guanlitong.data.registry.WidgetDescriptor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 同一个功能可以按三种尺寸摆放，尺寸只影响卡片的信息密度。 */
enum class WidgetSize(val key: String, val label: String) {
    Small("small", "小号"),
    Medium("medium", "中号"),
    Large("large", "大号"),
}

/**
 * 概览页小组件的功能类型。
 *
 * [sizes] 是这类组件支持的尺寸：「下一节课」只做小号和中号，
 * 添加面板里不会给它生成大号预览。
 */
enum class WidgetType(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val sizes: Set<WidgetSize> = WidgetSize.entries.toSet(),
    /** 只给概览用的情境卡片不上桌面，不进入桌面小组件的类型列表。 */
    val desktopEnabled: Boolean = true,
) {
    TodayCourses("today_courses", "今日课程", "今天要上的课与时间", Icons.Outlined.CalendarMonth),
    NextClass(
        key = "next_class",
        title = "下一节课",
        subtitle = "按当前时间显示接下来要上的课",
        icon = Icons.Outlined.Schedule,
        sizes = setOf(WidgetSize.Small, WidgetSize.Medium),
    ),
    QuickActions("quick_actions", "快捷功能", "课表、成绩、选课等常用入口", Icons.Outlined.Apps),
    Semester("semester", "教务概览", "当前学期、周次与本周课程", Icons.Outlined.School),
    Accounts("accounts", "账号状态", "教务系统的登录情况", Icons.Outlined.Person),

    /** 学习通签到：只读签到服务落盘的快照，不发请求。 */
    CxSign("cx_sign", "学习通签到", "进行中的签到与最近一次结果", Icons.Outlined.HowToReg),

    /** 学习通收件箱：只读本地收件箱库。 */
    CxInbox("cx_inbox", "学习通收件箱", "未读通知与最新消息", Icons.Outlined.Email),

    /** 成绩：只读教务成绩缓存。 */
    Grades("grades", "成绩", "最近学期的成绩与平均绩点", Icons.Outlined.Assessment),

    /** 第二课堂：只读第二课堂缓存。 */
    Pu("pu", "第二课堂", "总学时与近期活动", Icons.Outlined.WorkspacePremium),

    /** 刷课进度：概览读进程内状态，桌面读刷课快照。 */
    CxStudy("cx_study", "刷课进度", "任务点完成情况与最近结果", Icons.Outlined.Bolt),

    /** 插件小组件：内容由注册表里的 WidgetDescriptor.overviewContent 提供。 */
    Plugin(
        key = "plugin",
        title = "插件小组件",
        subtitle = "插件提供的卡片",
        icon = Icons.Outlined.Extension,
        desktopEnabled = false,
    ),

    /** 情境推荐：纯本地规则，只读课表、考试、签到、刷课、未读与第二课堂缓存。 */
    SmartNow(
        key = "smart_now",
        title = "现在可以做",
        subtitle = "按签到、课表、考试和本地缓存给的即时建议",
        icon = Icons.Outlined.TipsAndUpdates,
        sizes = setOf(WidgetSize.Medium),
        desktopEnabled = false,
    ),
}

/** 概览页上的一块小组件。同一个功能可以用不同尺寸出现多次，所以用 id 区分。 */
data class DashboardItem(
    val id: String,
    val type: WidgetType,
    val size: WidgetSize,
    /** 成绩卡片按实例保存的学期/课程/样式；其它类型为 null。 */
    val gradeConfig: GradeWidgetConfig? = null,
    /** type=Plugin 时指向 WidgetCatalog 的插件组件 key。 */
    val pluginKey: String? = null,
    /** 插件声明的列跨度：1=半宽，2=整行；内置项为空，按 size 推导。 */
    val spanX: Int? = null,
    /** 插件声明的行跨度：作为最小高度倍数，不限制内容继续变高。 */
    val spanY: Int = 1,
) {
    val columns: Int get() = spanX?.coerceIn(1, 2) ?: if (size == WidgetSize.Small) 1 else 2
    val rows: Int get() = spanY.coerceIn(1, 4)
}

/**
 * 概览页小组件的本地存储。
 *
 * 顺序就是列表顺序，新增的组件追加到末尾；旧版本存的是逗号分隔的 key 列表，
 * 读取时自动迁移成带尺寸的条目。
 *
 * 进程内共享同一个实例：概览页和各小组件各自 `remember` 新实例时，内存里的列表会分叉，
 * 一处保存成绩配置后另一处再增删组件就会把配置覆盖掉。
 */
class DashboardStore private constructor(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("guanlitong_dashboard", Context.MODE_PRIVATE)

    /**
     * 已经自动放置过（或用户主动删除过）的插件组件 key。
     * 插件声明 autoAdd 时只自动加一次；用户拖动/删除后的结果优先并持久化。
     */
    private val autoPlaced: MutableSet<String> =
        prefs.getStringSet(KEY_AUTO_PLACED, emptySet()).orEmpty().toMutableSet()

    /** 用户主动删除过的插件组件；插件停用/启用时不自动加回。 */
    private val userRemoved: MutableSet<String> =
        prefs.getStringSet(KEY_USER_REMOVED, emptySet()).orEmpty().toMutableSet()

    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<DashboardItem>> = _items.asStateFlow()

    /** 追加一块组件到末尾，返回新条目（概览页用它做滚动后的高亮）。 */
    fun add(type: WidgetType, size: WidgetSize): DashboardItem {
        val item = DashboardItem(
            id = "${type.key}-${UUID.randomUUID().toString().take(8)}",
            type = type,
            size = size,
        )
        commit(_items.value + item)
        return item
    }

    /** 按注册表描述添加，内置与插件组件共用。 */
    fun add(
        descriptor: WidgetDescriptor,
        size: WidgetSize,
    ): DashboardItem {
        val type = descriptor.builtin ?: WidgetType.Plugin
        val pluginKey = descriptor.key.takeIf { type == WidgetType.Plugin }
        val item = DashboardItem(
            id = "${descriptor.key}-${UUID.randomUUID().toString().take(8)}",
            type = type,
            size = size,
            pluginKey = pluginKey,
            spanX = descriptor.spanX,
            spanY = descriptor.spanY ?: 1,
        )
        if (pluginKey != null) {
            autoPlaced.add(pluginKey)
            userRemoved.remove(pluginKey)
            persistAutoPlaced()
        }
        commit(_items.value + item)
        return item
    }

    /**
     * 插件安装/启动时按声明自动放置概览组件。
     *
     * - 只处理 pluginId != null 且 autoAdd=true 的组件；
     * - 已自动放置过、用户已添加或已删除的 key 不再加回；
     * - order 越小越靠前，未声明时排在内置组件之后；
     * - 用户拖动后的顺序保存在 items 中，后续 ensure 不会重排已有项。
     */
    fun ensurePluginWidgets(descriptors: List<WidgetDescriptor>) {
        val current = _items.value.toMutableList()
        var itemsChanged = false
        var autoChanged = false

        descriptors
            .filter { it.pluginId != null && it.autoAdd }
            .sortedBy { it.order }
            .forEach { descriptor ->
                if (userRemoved.contains(descriptor.key)) {
                    if (autoPlaced.add(descriptor.key)) autoChanged = true
                    return@forEach
                }
                if (current.any { it.pluginKey == descriptor.key }) {
                    if (autoPlaced.add(descriptor.key)) autoChanged = true
                    return@forEach
                }
                // 注意：不能因 autoPlaced 已存在就跳过。停用会摘掉卡片但保留记录，
                // 重新启用时必须能加回；用户主动删除由 userRemoved 挡住。
                val size = descriptor.defaultSize?.takeIf { it in descriptor.sizes }
                    ?: WidgetSize.entries.firstOrNull { it in descriptor.sizes }
                    ?: WidgetSize.Medium
                val item = DashboardItem(
                    id = "${descriptor.key}-${UUID.randomUUID().toString().take(8)}",
                    type = WidgetType.Plugin,
                    size = size,
                    pluginKey = descriptor.key,
                    spanX = descriptor.spanX,
                    spanY = descriptor.spanY ?: 1,
                )
                // 首选 slot 直接给绝对位置；否则只和已有插件组件比较 order，
                // 内置组件保持原位置，新插件默认追加在末尾。
                val insertAt = descriptor.slot?.coerceIn(0, current.size)
                    ?: current.indexOfFirst { existing ->
                        val existingOrder = existing.pluginKey
                            ?.let { WidgetCatalog.byKey(it)?.order }
                            ?: return@indexOfFirst false
                        existingOrder > descriptor.order
                    }.let { if (it < 0) current.size else it }
                current.add(insertAt, item)
                autoPlaced += descriptor.key
                itemsChanged = true
                autoChanged = true
            }

        if (autoChanged) persistAutoPlaced()
        if (itemsChanged) commit(current)
    }

    /** 卸载插件时清掉自动放置记录，便于重新安装后再次按声明放置。 */
    fun forgetPluginAutoPlace(pluginId: String) {
        val removedAuto = autoPlaced.removeAll { it.startsWith("$pluginId.") }
        val removedUser = userRemoved.removeAll { it.startsWith("$pluginId.") }
        if (removedAuto || removedUser) persistAutoPlaced()
    }

    fun remove(id: String) {
        val removed = _items.value.firstOrNull { it.id == id }
        removed?.pluginKey?.let { key ->
            autoPlaced.add(key)
            userRemoved.add(key)
            persistAutoPlaced()
        }
        commit(_items.value.filterNot { it.id == id })
    }

    /** 停用插件：摘掉卡片但不记成“用户删除”，重新启用时会自动加回。 */
    fun detachPluginWidgets(pluginId: String) {
        commit(_items.value.filterNot { it.pluginKey?.startsWith("$pluginId.") == true })
    }

    private fun persistAutoPlaced() {
        prefs.edit()
            .putStringSet(KEY_AUTO_PLACED, autoPlaced)
            .putStringSet(KEY_USER_REMOVED, userRemoved)
            .apply()
    }

    /** 保存某张成绩卡片的配置；同类型的其它卡片互不影响。 */
    fun updateGradeConfig(id: String, config: GradeWidgetConfig) {
        val current = _items.value
        if (current.none { it.id == id }) return
        commit(current.map { if (it.id == id) it.copy(gradeConfig = config) else it })
    }

    fun gradeConfig(id: String): GradeWidgetConfig? =
        _items.value.firstOrNull { it.id == id }?.gradeConfig

    fun move(from: Int, to: Int) {
        val current = _items.value
        if (from !in current.indices || to !in current.indices || from == to) return
        val reordered = current.toMutableList().apply {
            val item = removeAt(from)
            add(to, item)
        }
        commit(reordered)
    }

    private fun commit(next: List<DashboardItem>) {
        prefs.edit().putString(KEY_ITEMS, encode(next)).apply()
        _items.value = next
    }

    private fun load(): List<DashboardItem> {
        prefs.getString(KEY_ITEMS, null)?.let { raw ->
            runCatching { parse(raw) }.getOrNull()?.let { return it }
        }

        // 旧版本：只存了逗号分隔的 key，按默认尺寸迁移。
        prefs.getString(KEY_LEGACY, null)?.let { raw ->
            val migrated = raw.split(',')
                .mapNotNull { key -> WidgetCatalog.builtinByKey(key.trim()) }
                .distinct()
                .map { type -> DashboardItem(type.key, type, sizeOf(type)) }
            prefs.edit()
                .putString(KEY_ITEMS, encode(migrated))
                .remove(KEY_LEGACY)
                .apply()
            return migrated
        }

        return defaultItems().also {
            prefs.edit().putString(KEY_ITEMS, encode(it)).apply()
        }
    }

    private fun parse(raw: String): List<DashboardItem> {
        val array = JSONArray(raw)
        val result = mutableListOf<DashboardItem>()
        for (index in 0 until array.length()) {
            val objectValue = array.optJSONObject(index) ?: continue
            val typeKey = objectValue.optString("type")
            val pluginKey = if (typeKey == WidgetType.Plugin.key) {
                objectValue.optString("pluginKey")
                    .takeIf { it.isNotBlank() && WidgetCatalog.byKey(it) != null }
                    ?: continue
            } else {
                null
            }
            val type = if (pluginKey != null) {
                WidgetType.Plugin
            } else {
                WidgetCatalog.builtinByKey(typeKey) ?: continue
            }
            val size = WidgetSize.entries.firstOrNull { it.key == objectValue.optString("size") } ?: sizeOf(type)
            val id = objectValue.optString("id").ifBlank { "${type.key}-$index" }
            if (result.any { it.id == id }) continue
            // 旧数据没有 gradeConfig 字段：optJSONObject 返回 null，照常读取。
            val gradeConfig = parseGradeWidgetConfig(objectValue.optJSONObject("gradeConfig"))
            val spanX = objectValue.optInt("spanX", 0).takeIf { it > 0 }?.coerceIn(1, 2)
            val spanY = objectValue.optInt("spanY", 0).takeIf { it > 0 }?.coerceIn(1, 4) ?: 1
            result += DashboardItem(id, type, size, gradeConfig, pluginKey, spanX, spanY)
        }
        return result
    }

    private fun encode(items: List<DashboardItem>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("type", item.type.key)
                    .put("size", item.size.key)
                    .apply {
                        item.pluginKey?.let { put("pluginKey", it) }
                        item.spanX?.let { put("spanX", it) }
                        if (item.spanY > 1) put("spanY", item.spanY)
                        item.gradeConfig?.let { put("gradeConfig", it.toJson()) }
                    }
            )
        }
        return array.toString()
    }

    private fun sizeOf(type: WidgetType): WidgetSize =
        if (type == WidgetType.TodayCourses) WidgetSize.Large else WidgetSize.Medium

    private fun defaultItems(): List<DashboardItem> = listOf(
        DashboardItem("today_courses", WidgetType.TodayCourses, WidgetSize.Large),
        DashboardItem("smart_now", WidgetType.SmartNow, WidgetSize.Medium),
        DashboardItem("quick_actions", WidgetType.QuickActions, WidgetSize.Medium),
        DashboardItem("semester", WidgetType.Semester, WidgetSize.Small),
        DashboardItem("accounts", WidgetType.Accounts, WidgetSize.Small),
    )

    companion object {
        @Volatile
        private var shared: DashboardStore? = null

        /** 进程内唯一实例；[context] 只用 applicationContext。 */
        fun get(context: Context): DashboardStore =
            shared ?: synchronized(this) {
                shared ?: DashboardStore(context.applicationContext).also { shared = it }
            }

        private const val KEY_ITEMS = "items"
        private const val KEY_LEGACY = "widgets"
        private const val KEY_AUTO_PLACED = "auto_placed"
        private const val KEY_USER_REMOVED = "user_removed"
    }
}