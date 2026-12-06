package com.sdmu.guanlitong.plugin

import androidx.compose.runtime.Composable

/** 当前插件契约版本。宿主与插件按此握手，不匹配拒绝加载。 */
const val PLUGIN_API_VERSION: Int = 1

/**
 * 插件入口。宿主通过 DexClassLoader（或编译期内置模块）实例化本接口实现。
 *
 * 约定：
 * - [manifest] 与 zip 内 `manifest.json` 的 id/version/apiVersion 必须一致；
 * - [pages] 返回有内容的页面；网页页没有 Compose 内容，靠 `webEntry` 由宿主 WebView 加载；
 * - 页面本身不维护栈：每次打开都是宿主新建的独立 Activity，系统返回直接 finish。
 */
interface PluginModule {
    fun manifest(): PluginManifest

    fun pages(): List<PluginPage>

    /** 概览小组件的 Compose 内容；与 manifest.widgets 的 key 对应。 */
    fun widgets(): List<PluginWidget> = emptyList()
}

/**
 * 插件清单。动态插件由宿主解析 zip 内 `manifest.json` 得到；
 * 编译期插件直接构造。页面/入口/小组件都从这里声明，宿主注册进统一注册表。
 */
data class PluginManifest(
    val id: String,
    val name: String,
    val version: Int,
    val apiVersion: Int = PLUGIN_API_VERSION,
    /** 编译时的 Compose BOM 版本；宿主用来拒绝版本不匹配的 dex。 */
    val composeVersion: String? = null,
    val minHostVersion: String = "",
    /**
     * 宿主 App 版本（BuildConfig.VERSION_NAME）约束，多个条件 OR。
     *
     * 支持：
     * - 精确：`1.6.1`
     * - 区间：`1-2`（主版本 1~2）、`1.5-1.7`
     * - 比较：`>=1.5`、`<2`、`==1.6.1`
     * - 正则：`regex:^1\\.[0-9]+$`，或以 `^` 开头/`$` 结尾的字符串
     *
     * 注意：约束匹配的是宿主 App 版本，不是 [apiVersion]；
     * [apiVersion] 继续作为 plugin-api 二进制契约握手。
     */
    val hostVersionConstraints: List<String> = emptyList(),
    /** 动态插件的入口类全名；编译期插件可留空。 */
    val entryClass: String = "",
    /** 声明式能力清单，仅用于提示与宿主能力门禁，不代表可以运行时新增权限。 */
    val permissions: Set<String> = emptySet(),
    val pages: List<PluginPageDecl> = emptyList(),
    val entries: List<PluginEntryDecl> = emptyList(),
    val widgets: List<PluginWidgetDecl> = emptyList(),
    /** 账号管理页声明：出现在「我的 → 账号管理」。 */
    val accounts: List<PluginAccountDecl> = emptyList(),
    /** classes.dex 的 SHA-256（十六进制）；动态插件必须提供。 */
    val sha256: String? = null,
    /** 可选的 detached 签名（Base64）。宿主配置公钥后强制校验。 */
    val signature: String? = null,
) {
    /**
     * 插件图标：Material 图标名（默认 Outlined，如 `home_work`；可用
     * `filled/home_work`、`rounded/settings` 指定风格），或随 .gyt 打包的图片文件名
     * （相对插件根目录，支持 `.png` / `.ico` / `.svg`）。
     *
     * 刻意放在类体而不是主构造参数：保持与旧 `.gyt` 的二进制兼容，
     * 否则旧插件 dex 调用旧的构造签名会抛 `NoSuchMethodError`。
     */
    var icon: String = ""

    /**
     * 旧版插件的二进制兼容构造：更早的 `PluginManifest` 没有 `apiVersion` 字段，
     * 编译出的 `.gyt` 会调用 14 参（+ 默认参数合成）构造。保留这一路，旧插件包才能继续加载。
     */
    @Suppress("unused", "JoinDeclarationAndAssignment")
    constructor(
        id: String,
        name: String,
        version: Int,
        composeVersion: String? = null,
        minHostVersion: String = "",
        hostVersionConstraints: List<String> = emptyList(),
        entryClass: String = "",
        permissions: Set<String> = emptySet(),
        pages: List<PluginPageDecl> = emptyList(),
        entries: List<PluginEntryDecl> = emptyList(),
        widgets: List<PluginWidgetDecl> = emptyList(),
        accounts: List<PluginAccountDecl> = emptyList(),
        sha256: String? = null,
        signature: String? = null,
    ) : this(
        id,
        name,
        version,
        PLUGIN_API_VERSION,
        composeVersion,
        minHostVersion,
        hostVersionConstraints,
        entryClass,
        permissions,
        pages,
        entries,
        widgets,
        accounts,
        sha256,
        signature,
    )
}

/** 页面类型：原生 Compose 或插件 zip 内的网页。 */
enum class PluginPageType { NATIVE, WEB }

/** 页面声明（不需要加载 dex 就能知道的元数据）。 */
data class PluginPageDecl(
    val id: String,
    val title: String,
    val type: PluginPageType = PluginPageType.NATIVE,
    val hideHeader: Boolean = false,
    /** 网页页相对 `assets/` 的入口文件，如 `index.html`。 */
    val webEntry: String = "index.html",
)

/**
 * 原生页面：宿主在独立 Activity 里调用 [content]。
 *
 * [PluginPageContext] 是宿主能力面；页面不要自己维护返回栈，也不要保存 Activity/Context。
 */
data class PluginPage(
    val id: String,
    val title: String,
    val type: PluginPageType = PluginPageType.NATIVE,
    val hideHeader: Boolean = false,
    val webEntry: String = "index.html",
    val content: (@Composable (PluginPageContext) -> Unit)? = null,
)

/** 功能入口声明：注册后出现在功能页/概览快捷入口。 */
data class PluginEntryDecl(
    val id: String,
    val pageId: String,
    val title: String,
    val subtitle: String = "",
    /** 归属服务；为空时使用插件 id。 */
    val serviceId: String? = null,
    /** Material 图标名（默认 Outlined，可用 `filled/` 等前缀），或包内图片文件名。 */
    val icon: String = "",
    /** 是否进入概览「快捷功能」候选池。 */
    val quick: Boolean = false,
)

/** 小组件声明（不需要加载 dex 就能知道的元数据）。 */
data class PluginWidgetDecl(
    val key: String,
    val title: String,
    val subtitle: String = "",
    val sizes: Set<String> = setOf("small", "medium", "large"),
    val desktopEnabled: Boolean = false,
    /** 默认尺寸：small（半宽）/ medium / large。不在 sizes 内时宿主回退到支持项。 */
    val defaultSize: String = "medium",
    /** 自动放置/画廊排序权重；越小越靠前。用户拖动后的顺序优先并持久化。 */
    val order: Int = 0,
    /** 安装后是否自动加入概览；用户删除后不再自动加回。 */
    val autoAdd: Boolean = true,
    /** 宿主点击卡片容器时打开的插件页；为空时用插件第一个页面。 */
    val pageId: String? = null,
    /** 桌面通用卡片的标题/副标题/正文/强调色（#RRGGBB）。 */
    val desktopTitle: String? = null,
    val desktopSubtitle: String? = null,
    val desktopText: String? = null,
    val desktopAccent: String? = null,
    /** 首选尺寸；preferredSize 优先于 defaultSize。 */
    val preferredSize: String? = null,
    /** 列跨度：1=半宽，2=整行；为空按 preferredSize 推导。 */
    val spanX: Int? = null,
    /** 行跨度：作为最小高度倍数（1~4），内容可以继续变高。 */
    val spanY: Int? = null,
    /** 首选绝对槽位（0 起，仅用于首次自动放置）；为空按 order。 */
    val slot: Int? = null,
) {
    /** 图标：内置键或包内图片文件名（.png/.ico/.svg）。非构造属性，保持旧 .gyt 二进制兼容。 */
    var icon: String = ""
}

/**
 * 概览小组件的运行时内容。宿主会把它渲染在概览卡片里；
 * 桌面小组件只使用 [PluginWidgetDecl] 的标题/副标题，由宿主通用 RemoteViews 渲染。
 */
data class PluginWidget(
    val key: String,
    val title: String,
    val subtitle: String = "",
    val sizes: Set<String> = setOf("small", "medium", "large"),
    val desktopEnabled: Boolean = false,
    val defaultSize: String = "medium",
    val order: Int = 0,
    val autoAdd: Boolean = true,
    val pageId: String? = null,
    val desktopTitle: String? = null,
    val desktopSubtitle: String? = null,
    val desktopText: String? = null,
    val desktopAccent: String? = null,
    val preferredSize: String? = null,
    val spanX: Int? = null,
    val spanY: Int? = null,
    val slot: Int? = null,
    val content: (@Composable (PluginWidgetContext) -> Unit)? = null,
) {
    /** 图标：内置键或包内图片文件名（.png/.ico/.svg）。非构造属性，保持旧 .gyt 二进制兼容。 */
    var icon: String = ""
}

/** 概览小组件的能力面；只暴露打开插件页和尺寸，不暴露宿主内部对象。 */
class PluginWidgetContext(
    val widgetId: String,
    /** small / medium / large */
    val size: String,
    private val open: (pageId: String, argsJson: String) -> Unit,
) {
    fun openPage(pageId: String, argsJson: String = "{}") = open(pageId, argsJson)
}

/** 账号管理页声明：注册后出现在「我的 → 账号管理」，点击打开独立插件 Activity。 */
data class PluginAccountDecl(
    val id: String,
    val title: String,
    val subtitle: String = "",
    /** 关联服务 id；用于后续“需要登录”提示，可留空。 */
    val serviceId: String? = null,
    val pageId: String,
)

/**
 * 页面能力面。只暴露白名单能力，不暴露 Cookie/Token/密码或宿主内部存储。
 *
 * 所有方法都在主线程调用；阻塞操作由插件自己切线程。
 */
interface PluginPageContext {
    val pluginId: String
    val pageId: String
    val args: Map<String, String>

    fun toast(message: String)

    /**
     * 打开同一插件的另一个页面。宿主会新建独立 Activity；
     * 目标页 `finishPage` 的结果不会自动回传（一期不做页面结果链）。
     */
    fun openPage(pageId: String, args: Map<String, String> = emptyMap())

    /** 关闭当前页面（等于系统返回）。 */
    fun close()

    /** 关闭当前页面并回传结果字符串（仅当调用方用 startActivityForResult 打开时有效）。 */
    fun finishPage(result: String? = null)

    fun storageGet(key: String): String?

    fun storagePut(key: String, value: String)
}
