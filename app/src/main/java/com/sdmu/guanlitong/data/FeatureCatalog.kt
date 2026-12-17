package com.sdmu.guanlitong.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.ElectricalServices
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.ui.graphics.vector.ImageVector
import com.sdmu.guanlitong.data.registry.EntryRegistry

/** 教务系统里的原生页面。 */
enum class JwxtPage {
    Timetable, Hub, Grades, Exams, Selection, Tasks,
    Academic, Retake, TeachingPlan, Textbooks, TextbookOrders, Profile,
}

/** 山管app 内置的原生页面。 */
enum class SdgyPage { Hub, Timetable, Pay, Power, Shot, FreeClassroom, SchoolCalendar, Dpxt }

/** 第二课堂内置的原生页面。 */
enum class PuPage { Activities, Mine, Credit, Friends, PersonalCode, Scan, SignCode }

/** 学习通内置的原生页面。 */
enum class CxPage { Courses, CourseDetail, Materials, SelfTest, Sign, SignSettings, Inbox }

/** 知到（智慧树）内置的原生页面。 */
enum class ZhsPage { Courses }

/** 体质测试的五个入口共用一套认证会话。 */
enum class SportsyunPage { Current, History, Prescription, Standards, Password }

/** 山管官方网页功能，使用与服务端功能表一致的免登路由。 */
data class SdgyWebAction(
    val title: String,
    val appId: String,
    val url: String,
    val lx: String,
    /** 官方用 `lx=5` 标记「跳到另一个 App」，这类条目不走内置网页。 */
    val opensExternalApp: Boolean = false,
    /** 官方 App 自己的原生功能（拍照、定位等），没有网页地址，管院通打不开。 */
    val isAppInternal: Boolean = false,
)

/** 点击功能后要去哪里。 */
sealed interface FeatureAction {
    /** 原生课表页。 */
    data object Timetable : FeatureAction

    /** 教务系统原生页面（成绩 / 考试 / 选课 / 首页）。 */
    data class Jwxt(val page: JwxtPage) : FeatureAction

    /** 山管app 内置原生页面。 */
    data class Sdgy(val page: SdgyPage) : FeatureAction

    /** 第二课堂内置原生页面。 */
    data class Pu(val page: PuPage) : FeatureAction

    /** 学习通内置原生页面。 */
    data class Cx(val page: CxPage) : FeatureAction

    /** 知到（智慧树）内置原生页面。 */
    data class Zhs(val page: ZhsPage) : FeatureAction

    /** 体质测试成绩、报告、标准与修改密码。 */
    data class Sportsyun(val page: SportsyunPage) : FeatureAction

    /** 打开某个服务的网页；[url] 为空时用服务配置的地址。 */
    data class Web(val serviceId: String, val url: String? = null) : FeatureAction

    /** 山管官方动态应用；appId 对应服务端 YYID，复用现有网页免登路由。 */
    data class SdgyApp(val action: SdgyWebAction) : FeatureAction

    /** 校园网认证：深澜门户登录、注销与联网状态。 */
    data object Srun : FeatureAction

    /**
     * 快递助手：按平台 id 直达该平台 App 的身份码 / 取件码页。
     *
     * 这里只放 [com.sdmu.guanlitong.data.express.ExpressLinks] 里的受控 id，
     * 不接受外部字符串；真正的深链数据集中在 [com.sdmu.guanlitong.data.express.ExpressLinks]，
     * 不进路由表（[com.sdmu.guanlitong.ui.navigation.Routes.routeOf] 对它返回 null）。
     */
    data class Express(val platformId: String) : FeatureAction

    /** 打开某个服务的账号页（登录 / 退出 / 记住密码）。 */
    data class Account(val serviceId: String) : FeatureAction

    /** 尝试打开独立 App，未安装时回退到网页。 */
    data class External(val serviceId: String) : FeatureAction

    /**
     * 直接声明一个已注册路由（如插件页 `plugin/{id}/{path}`）。
     * 让注册方无需扩展枚举即可指向任意受控页面。
     */
    data class Route(val route: String) : FeatureAction
}

/** 功能集里的一个图标：比如「教务系统 → 课表」。 */
data class ServiceFeature(
    val id: String,
    val serviceId: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val action: FeatureAction,
    /** 只在教务数据来源是教务助手时展示（例如抢课任务）。 */
    val grabSourceOnly: Boolean = false,
    /** 山管官方 YYTB 图标；原生功能为空。 */
    val iconUrl: String = "",
    /** 概览「快捷功能」的默认入口。 */
    val defaultQuick: Boolean = false,
    /** 需要某个服务已登录才可见；null 表示不限制。 */
    val requiresAccountId: String? = null,
)

/** 真正要打开的服务（例如教务系统下的「教务助手」属于 grab）。用于取品牌色。 */
val ServiceFeature.targetServiceId: String
    get() = when (val action = action) {
        is FeatureAction.Web -> action.serviceId
        is FeatureAction.Account -> action.serviceId
        is FeatureAction.External -> action.serviceId
        is FeatureAction.Jwxt -> serviceId
        is FeatureAction.Sdgy -> serviceId
        is FeatureAction.Pu -> serviceId
        is FeatureAction.Cx -> serviceId
        is FeatureAction.Zhs -> serviceId
        is FeatureAction.Sportsyun -> serviceId
        FeatureAction.Srun -> "srun"
        is FeatureAction.Express -> serviceId
        is FeatureAction.SdgyApp -> serviceId
        is FeatureAction.Route -> serviceId
        FeatureAction.Timetable -> serviceId
    }

/**
 * 功能入口是否可见：
 * - [ServiceFeature.grabSourceOnly] 要求当前教务数据来源是教务助手；
 * - [ServiceFeature.requiresAccountId] 要求对应服务已登录。
 */
fun ServiceFeature.isVisible(accounts: Map<String, Account>, grabSource: Boolean): Boolean {
    if (grabSourceOnly && !grabSource) return false
    val required = requiresAccountId ?: return true
    return accounts[required]?.loggedIn == true
}

/**
 * 功能目录的只读门面。数据来自 [EntryRegistry]，页面不再直接引用硬编码清单。
 *
 * 新增功能入口：在注册表 register 一次即可——功能页分组、搜索、收藏、最近使用、
 * 快捷功能与路由都会自动读到。
 */
object FeatureCatalog {

    val features: List<ServiceFeature>
        get() = EntryRegistry.features()

    fun forService(serviceId: String): List<ServiceFeature> =
        features.filter { it.serviceId == serviceId }

    fun byId(id: String): ServiceFeature? = EntryRegistry.featureById(id)

    fun sdgyApp(entry: com.sdmu.guanlitong.data.sdgy.SdgyAppEntry): ServiceFeature {
        val native = entry.resolvedNativePage
        val action = if (native == SdgyPage.Timetable) {
            FeatureAction.Timetable
        } else if (native != null) {
            FeatureAction.Sdgy(native)
        } else {
            FeatureAction.SdgyApp(
                SdgyWebAction(
                    title = entry.name,
                    appId = entry.id,
                    url = entry.url,
                    lx = entry.lx,
                    opensExternalApp = entry.opensExternalApp,
                    isAppInternal = entry.isAppInternal,
                )
            )
        }
        return ServiceFeature(
            id = "sdgy.app.${entry.id}",
            serviceId = "sdgy",
            title = entry.name,
            subtitle = entry.description,
            icon = iconFor(entry),
            iconUrl = entry.iconUrl,
            action = action,
        )
    }

    private fun iconFor(entry: com.sdmu.guanlitong.data.sdgy.SdgyAppEntry): ImageVector = when {
        entry.name.contains("课表") -> Icons.Outlined.CalendarMonth
        entry.name.contains("成绩") || entry.name.contains("报告") -> Icons.Outlined.Assessment
        entry.name.contains("请假") || entry.name.contains("办事") -> Icons.Outlined.EventNote
        entry.name.contains("卡") || entry.name.contains("余额") || entry.name.contains("账单") ->
            Icons.Outlined.CreditCard
        entry.name.contains("空闲教室") -> Icons.Outlined.MeetingRoom
        entry.name.contains("校历") -> Icons.Outlined.CalendarMonth
        entry.name.contains("电") || entry.name.contains("宿舍") -> Icons.Outlined.ElectricalServices
        entry.name.contains("选课") -> Icons.Outlined.HowToReg
        else -> Icons.Outlined.PhoneAndroid
    }

    /** 概览页「快捷功能」默认展示的入口。 */
    val quickFeatures: List<ServiceFeature>
        get() = features.filter { it.defaultQuick }
}
