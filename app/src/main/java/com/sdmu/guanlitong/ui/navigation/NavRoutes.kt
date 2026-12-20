package com.sdmu.guanlitong.ui.navigation

import com.sdmu.guanlitong.data.CxPage
import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.JwxtPage
import com.sdmu.guanlitong.data.PuPage
import com.sdmu.guanlitong.data.SdgyPage
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.data.SportsyunPage
import com.sdmu.guanlitong.data.ZhsPage

/**
 * 全 App 唯一的路由表：根三 Tab + 全部原生页 + 网页容器 + 账号/引导 + 二级详情。
 *
 * 约定：
 * - 路径里只放稳定 ID 与受控枚举（[JwxtPage] / [CxPage] 等的 `name`）；
 *   密码、Token、Cookie、带会话的 URL、整个课程/账号对象一律不进路由。
 * - [decode] 只做受控枚举匹配，非法值返回 null，由调用方回落到安全入口。
 * - 根 Tab 与二级页共用同一个 NavController，不维护第二套栈。
 */
object Routes {
    const val ONBOARDING = "onboarding"
    const val OVERVIEW = "overview"
    const val FEATURES = "features"
    const val ME = "me"
    const val ACCOUNT_MANAGEMENT = "account_management"
    /** 快递助手独立页面：五平台登录、包裹与取件码、单号查询、身份码。 */
    const val EXPRESS_PICKUP = "express_pickup"
    const val LLM_SETTINGS = "llm_settings"
    const val LLM_EDITOR = "llm_editor"
    const val DEEPSEEK_LOGIN = "deepseek_login"
    const val RATING_CENTER = "rating_center"
    const val RATING_COURSE = "rating_course"
    const val RATING_HISTORY = "rating_history"
    const val RATING_PRIVACY = "rating_privacy"

    /** 关于页：静态说明页。 */
    const val ABOUT = "about"

    /** 应用图标选择页：内部页，不进 decode/深链白名单。 */
    const val APP_ICON = "app_icon"

    /** 插件管理页：内部页，不进 decode/深链白名单。 */
    const val PLUGIN_MANAGER = "plugin_manager"

    /** 插件市场与二级详情：内部页，不进 decode/深链白名单。 */
    const val PLUGIN_MARKET = "plugin_market"
    const val PLUGIN_DETAIL = "plugin_detail"              // plugin_detail/{pluginId}
    const val PLUGIN_MARKET_DETAIL = "plugin_market_detail" // plugin_market_detail/{owner}/{repo}

    const val ACCOUNT = "account"          // account/{serviceId}
    const val SERVICE_WEB = "service_web"  // service_web/{serviceId}?key={handle}
    const val GRAB = "grab"
    const val SRUN = "srun"
    const val ZHS_STUDY = "zhs_study"
    const val ZHS_EXAM_PROGRESS = "zhs_exam_progress"
    const val ZHS_MEET_PROGRESS = "zhs_meet_progress"  // 内部页，不进深链白名单
    const val CX_STUDY = "cx_study"
    const val CX_GESTURE = "cx_gesture"    // 全 query：activeId/courseId/classId

    const val JWXT = "jwxt"
    const val SDGY = "sdgy"
    const val PU = "pu"
    const val CX = "cx"
    const val ZHS = "zhs"
    const val SPORTSYUN = "sportsyun"

    const val PU_ACTIVITY = "pu_activity"  // pu_activity/{activityId}
    const val JWXT_PLAN_DETAIL = "jwxt_plan_detail"
    const val SDGY_CLASSROOM_DETAIL = "sdgy_classroom_detail"
    const val CX_COURSE_HOME = "cx_course_home"
    const val CX_COURSE_DETAIL = "cx_course_detail"
    const val CX_COURSE_MATERIALS = "cx_course_materials"
    const val CX_COURSE_SELFTEST = "cx_course_selftest"
    const val CX_SELFTEST_EXPORTS = "cx_selftest_exports"  // 内部页，不进深链白名单
    const val CX_SELFTEST_EXPORT = "cx_selftest_export"    // 内部页，不进深链白名单
    const val CX_WORK = "cx_work"
    const val CX_INBOX_DETAIL = "cx_inbox_detail"  // 内部页，不进深链白名单
    const val ZHS_COURSE_DETAIL = "zhs_course_detail"   // 课程功能页
    const val ZHS_COURSE_CHAPTERS = "zhs_course_chapters"
    const val ZHS_COURSE_HOMEWORK = "zhs_course_homework"
    const val ZHS_COURSE_MEET = "zhs_course_meet"
    const val ZHS_COURSE_HOMEWORK_ANSWER = "zhs_course_homework_answer"  // 内部页，不进深链白名单
    const val ZHS_COURSE_REPORT = "zhs_course_report"
    const val ZHS_COURSE_QA = "zhs_course_qa"
    const val ZHS_COURSE_QA_ANSWER = "zhs_course_qa_answer"  // 内部页，不进深链白名单
    const val WEB = "web"

    /** 插件页前缀：plugin/{pluginId}/{pageId}，由宿主的插件 Activity 承载。 */
    const val PLUGIN = com.sdmu.guanlitong.plugin.PluginRoutes.PREFIX

    /** 根 Tab，顺序即底栏顺序。 */
    val roots: List<String> = listOf(OVERVIEW, FEATURES, ME)

    /** 快递助手受控子页：Parcels / Lookup / Identity / Accounts，可选 Lookup/pickup。 */
    val EXPRESS_PICKUP_TABS: Set<String> = setOf("Parcels", "Lookup", "Identity", "Accounts")

    fun accountManagement(): String = ACCOUNT_MANAGEMENT

    fun llmSettings(): String = LLM_SETTINGS

    fun ratingCenter(): String = RATING_CENTER

    /** 课程评价详情：课程键是稳定 ID，可直接进路由。 */
    fun ratingCourse(courseKey: String): String =
        "$RATING_COURSE/${encodeComponent(courseKey)}"

    fun ratingHistory(): String = RATING_HISTORY

    fun ratingPrivacy(): String = RATING_PRIVACY

    fun about(): String = ABOUT

    fun appIcon(): String = APP_ICON

    fun pluginManager(): String = PLUGIN_MANAGER

    fun pluginMarket(): String = PLUGIN_MARKET

    fun pluginDetail(pluginId: String): String = "$PLUGIN_DETAIL/${encodeComponent(pluginId)}"

    fun pluginMarketDetail(owner: String, repo: String): String =
        "$PLUGIN_MARKET_DETAIL/${encodeComponent(owner)}/${encodeComponent(repo)}"

    /** 添加页与编辑页都是内部全屏页，不进深链白名单。 */
    fun llmEditorAdd(): String = "$LLM_EDITOR/add"

    fun llmEditorEdit(id: String): String = "$LLM_EDITOR/${encodeComponent(id)}"

    /** DeepSeek 官方账号登录是内部全屏页，不进 decode 与深链白名单。 */
    fun deepSeekLogin(): String = DEEPSEEK_LOGIN

    fun jwxt(page: JwxtPage): String = "$JWXT/${page.name}"
    fun sdgy(page: SdgyPage): String = "$SDGY/${page.name}"
    fun pu(page: PuPage, activityId: Long? = null): String =
        if (activityId == null) "$PU/${page.name}" else "$PU/${page.name}?activityId=$activityId"
    fun cx(page: CxPage): String = "$CX/${page.name}"
    fun zhs(page: ZhsPage): String = "$ZHS/${page.name}"
    fun sportsyun(page: SportsyunPage): String = "$SPORTSYUN/${page.name}"

    fun account(serviceId: String, returnAfterLogin: String? = null): String =
        "$ACCOUNT/${encodeComponent(serviceId)}" + returnAfterLogin
            ?.takeIf { it.isNotBlank() }
            ?.let { "?returnAfterLogin=${encodeComponent(it)}" }
            .orEmpty()

    /** 服务网页：startUrl 可能带会话参数，进 [WebRequests]，路由只带服务 id + 句柄。 */
    fun serviceWeb(serviceId: String, handle: String, returnAfterLogin: Boolean = false): String =
        "$SERVICE_WEB/${encodeComponent(serviceId)}?key=${encodeComponent(handle)}" +
            if (returnAfterLogin) "&returnAfterLogin=1" else ""

    fun puActivity(activityId: Long): String = "$PU_ACTIVITY/$activityId"

    fun jwxtPlanDetail(planId: String): String = "$JWXT_PLAN_DETAIL/${encodeComponent(planId)}"

    /** 空闲教室详情：上下文含会话，暂存在 SdgyClassroomDetails，路由只带句柄。 */
    fun sdgyClassroomDetail(handle: String): String =
        "$SDGY_CLASSROOM_DETAIL/${encodeComponent(handle)}"

    fun cxCourseHome(courseId: String, clazzId: String): String =
        "$CX_COURSE_HOME?courseId=${encodeComponent(courseId)}&clazzId=${encodeComponent(clazzId)}"

    fun cxCourseDetail(courseId: String, clazzId: String): String =
        "$CX_COURSE_DETAIL?courseId=${encodeComponent(courseId)}&clazzId=${encodeComponent(clazzId)}"

    fun cxCourseMaterials(courseId: String, clazzId: String): String =
        "$CX_COURSE_MATERIALS?courseId=${encodeComponent(courseId)}&clazzId=${encodeComponent(clazzId)}"

    fun cxCourseSelfTest(courseId: String, clazzId: String): String =
        "$CX_COURSE_SELFTEST?courseId=${encodeComponent(courseId)}&clazzId=${encodeComponent(clazzId)}"

    fun cxSelfTestCreate(courseId: String, clazzId: String): String =
        "$CX_COURSE_SELFTEST/create?courseId=${encodeComponent(courseId)}" +
            "&clazzId=${encodeComponent(clazzId)}"

    fun cxSelfTestCaptcha(handle: String): String =
        "$CX_COURSE_SELFTEST/captcha?key=${encodeComponent(handle)}"

    fun cxSelfTestAnswer(handle: String): String =
        "$CX_COURSE_SELFTEST/answer?key=${encodeComponent(handle)}"

    fun cxSelfTestExports(): String = CX_SELFTEST_EXPORTS

    fun cxSelfTestExport(id: String): String =
        "$CX_SELFTEST_EXPORT/${encodeComponent(id)}"

    /** 作业答题：entryUrl 带会话参数，只放内存暂存（[WorkRequests]），路由只带句柄。 */
    fun cxWork(handle: String): String = "$CX_WORK/${encodeComponent(handle)}"

    /** 收件箱详情：整条通知只放内存暂存（[CxInboxDetailRequests]），路由只带句柄。 */
    fun cxInboxDetail(handle: String): String =
        "$CX_INBOX_DETAIL?key=${encodeComponent(handle)}"

    /** 知到课程入口：打开课程功能页（二级页再进各模块）。 */
    fun zhsCourseDetail(courseId: Long, recruitId: Long): String =
        "$ZHS_COURSE_DETAIL/$courseId/$recruitId"

    fun zhsCourseChapters(courseId: Long, recruitId: Long): String =
        "$ZHS_COURSE_CHAPTERS/$courseId/$recruitId"

    fun zhsCourseReport(courseId: Long, recruitId: Long): String =
        "$ZHS_COURSE_REPORT/$courseId/$recruitId"

    fun zhsCourseHomework(courseId: Long, recruitId: Long): String =
        "$ZHS_COURSE_HOMEWORK/$courseId/$recruitId"

    fun zhsCourseMeet(courseId: Long, recruitId: Long): String =
        "$ZHS_COURSE_MEET/$courseId/$recruitId"

    /** 知到单元测试刷分的进度页：任务在进程内单例，路由不带参数。 */
    fun zhsExamProgress(): String = ZHS_EXAM_PROGRESS

    /** 见面课刷时长进度页（内部页）。 */
    fun zhsMeetProgress(): String = ZHS_MEET_PROGRESS

    /** 作答页：卷子两个上游 ID 与标题走 query，标题只用于顶栏展示。 */
    fun zhsCourseHomeworkAnswer(
        courseId: Long,
        recruitId: Long,
        stuExamId: String,
        examId: String,
        title: String,
        chapter: String,
    ): String = "$ZHS_COURSE_HOMEWORK_ANSWER/$courseId/$recruitId" +
        "?stuExamId=${encodeComponent(stuExamId)}&examId=${encodeComponent(examId)}" +
        "&title=${encodeComponent(title)}&chapter=${encodeComponent(chapter)}"

    fun zhsCourseQa(courseId: Long, recruitId: Long): String =
        "$ZHS_COURSE_QA/$courseId/$recruitId"

    /** 问答详情是独立二级页；只带课程与问题稳定 ID，问题正文由回答接口返回。 */
    fun zhsCourseQaAnswer(courseId: Long, recruitId: Long, questionId: String): String =
        "$ZHS_COURSE_QA_ANSWER/$courseId/$recruitId/${encodeComponent(questionId)}"

    /** 手势签到：activeId/courseId/classId 是稳定 ID；课程名、活动名走内存暂存。 */
    fun cxGesture(activeId: String, courseId: String, classId: String, handle: String): String =
        "$CX_GESTURE?activeId=${encodeComponent(activeId)}&courseId=${encodeComponent(courseId)}" +
            "&classId=${encodeComponent(classId)}&key=${encodeComponent(handle)}"

    /**
     * 山管网页容器：原始 URL 可能带 token，进内存暂存（[WebRequests]），
     * 路由只带标题、应用 id、受控的 `lx` 与句柄。
     */
    fun web(
        title: String,
        appId: String,
        lx: String,
        handle: String,
        expand: Boolean = false,
    ): String =
        "$WEB?title=${encodeComponent(title)}&appId=${encodeComponent(appId)}" +
            "&lx=${encodeComponent(lx)}&key=${encodeComponent(handle)}" +
            if (expand) "&expand=1" else ""

    /** 插件页面路由；参数不拼进路由，走 Intent extras/内存句柄。 */
    fun pluginPage(pluginId: String, pageId: String): String =
        com.sdmu.guanlitong.plugin.PluginRoutes.page(pluginId, pageId)

    /** 功能动作 → 路由。网页/外部应用这类需要上下文的返回 null，由 AppRoot 走专门入口。 */
    fun routeOf(action: FeatureAction): String? = when (action) {
        FeatureAction.Timetable -> jwxt(JwxtPage.Timetable)
        is FeatureAction.Jwxt -> jwxt(action.page)
        is FeatureAction.Sdgy -> sdgy(action.page)
        is FeatureAction.Pu -> pu(action.page)
        is FeatureAction.Cx -> cx(action.page)
        is FeatureAction.Zhs -> zhs(action.page)
        is FeatureAction.Sportsyun -> sportsyun(action.page)
        is FeatureAction.Account -> account(action.serviceId)
        FeatureAction.Srun -> SRUN
        is FeatureAction.Route -> action.route
        is FeatureAction.Web,
        is FeatureAction.SdgyApp,
        is FeatureAction.External,
        is FeatureAction.Express,
        -> null
    }

    /**
     * 功能 id → 路由；与旧实现一一对应。
     * `sdgy.app.*` 这些动态网页入口在 AppRoot 里经 [FeatureCatalog.sdgyApp] 解析。
     */
    fun feature(featureId: String): String? = FeatureCatalog.byId(featureId)?.let(::feature)

    fun feature(feature: ServiceFeature): String? = routeOf(feature.action)

    /** 路由 → 功能 id；只认功能目录里的入口，二级详情不计「最近使用」。 */
    fun featureId(route: String): String? =
        FeatureCatalog.features.firstOrNull { routeOf(it.action) == route }?.id

    /** 路由 → 受控的 [FeatureAction]；网页/外部应用等无法安全还原的返回 null。 */
    fun actionOf(route: String): FeatureAction? {
        return when (val dest = decode(route)) {
            is Dest.Jwxt -> if (dest.page == JwxtPage.Timetable) {
                FeatureAction.Timetable
            } else {
                FeatureAction.Jwxt(dest.page)
            }
            is Dest.Sdgy -> FeatureAction.Sdgy(dest.page)
            is Dest.Pu -> FeatureAction.Pu(dest.page)
            is Dest.Cx -> FeatureAction.Cx(dest.page)
            is Dest.Zhs -> FeatureAction.Zhs(dest.page)
            is Dest.Sportsyun -> FeatureAction.Sportsyun(dest.page)
            is Dest.Account -> FeatureAction.Account(dest.serviceId)
            is Dest.ExpressPickup -> FeatureAction.Route(dest.route)
            Dest.SimpleSrun -> FeatureAction.Srun
            else -> null
        }
    }

    /** 把实际导航路径还原成受控的 [Dest]；无法识别时返回 null。 */
    fun decode(route: String): Dest? {
        val path = route.substringBefore('?').trim('/')
        if (path.isEmpty()) return null
        val segments = path.split('/')
        if (segments.any { it.isEmpty() }) return null
        return when (segments[0]) {
            ONBOARDING -> Dest.Simple(ONBOARDING).takeIf { segments.size == 1 }
            ABOUT -> Dest.Simple(ABOUT).takeIf { segments.size == 1 }
            ACCOUNT_MANAGEMENT -> Dest.Simple(ACCOUNT_MANAGEMENT).takeIf { segments.size == 1 }
            EXPRESS_PICKUP -> when {
                segments.size == 1 -> Dest.ExpressPickup("", null)
                segments.size == 2 && segments[1] in EXPRESS_PICKUP_TABS ->
                    Dest.ExpressPickup(segments[1], null)
                segments.size == 3 && segments[1] == "Lookup" && segments[2] == "pickup" ->
                    Dest.ExpressPickup("Lookup", "pickup")
                else -> null
            }
            LLM_SETTINGS -> Dest.Simple(LLM_SETTINGS).takeIf { segments.size == 1 }
            OVERVIEW -> Dest.Root.OVERVIEW.takeIf { segments.size == 1 }
            FEATURES -> Dest.Root.FEATURES.takeIf { segments.size == 1 }
            ME -> Dest.Root.ME.takeIf { segments.size == 1 }
            GRAB -> Dest.Simple(GRAB).takeIf { segments.size == 1 }
            SRUN -> Dest.SimpleSrun.takeIf { segments.size == 1 }
            ZHS_STUDY -> Dest.Simple(ZHS_STUDY).takeIf { segments.size == 1 }
            CX_STUDY -> Dest.Simple(CX_STUDY).takeIf { segments.size == 1 }
            PLUGIN -> com.sdmu.guanlitong.plugin.PluginRoutes.parse(route)
                ?.let { Dest.Plugin(it.pluginId, it.pageId) }
            ACCOUNT -> segments.getOrNull(1)
                ?.takeIf { segments.size == 2 }
                ?.let { Dest.Account(decodeComponent(it)) }
            SERVICE_WEB -> segments.getOrNull(1)
                ?.takeIf { segments.size == 2 }
                ?.let { Dest.ServiceWeb(decodeComponent(it)) }
            PU_ACTIVITY -> segments.getOrNull(1)
                ?.takeIf { segments.size == 2 }
                ?.toLongOrNull()
                ?.let { Dest.PuActivity(it) }
            JWXT -> enumDest(segments, JwxtPage.entries) { Dest.Jwxt(it) }
            SDGY -> enumDest(segments, SdgyPage.entries) { Dest.Sdgy(it) }
            PU -> enumDest(segments, PuPage.entries) { Dest.Pu(it) }
            CX -> enumDest(segments, CxPage.entries) { Dest.Cx(it) }
            ZHS -> enumDest(segments, ZhsPage.entries) { Dest.Zhs(it) }
            SPORTSYUN -> enumDest(segments, SportsyunPage.entries) { Dest.Sportsyun(it) }
            JWXT_PLAN_DETAIL -> segments.getOrNull(1)
                ?.takeIf { segments.size == 2 }
                ?.let { Dest.JwxtPlanDetail(decodeComponent(it)) }
            CX_WORK -> segments.getOrNull(1)
                ?.takeIf { segments.size == 2 }
                ?.let { Dest.CxWork(decodeComponent(it)) }
            SDGY_CLASSROOM_DETAIL -> segments.getOrNull(1)
                ?.takeIf { segments.size == 2 }
                ?.let { Dest.SdgyClassroomDetail(decodeComponent(it)) }
            else -> null
        }
    }

    private fun <T : Enum<T>> enumDest(
        segments: List<String>,
        values: List<T>,
        wrap: (T) -> Dest,
    ): Dest? {
        if (segments.size != 2) return null
        val page = values.firstOrNull { it.name == segments[1] } ?: return null
        return wrap(page)
    }

    /** 路由片段转义：只保留 RFC 3986 unreserved 字符，其余按 UTF-8 百分号编码。 */
    fun encodeComponent(value: String): String {
        val builder = StringBuilder()
        value.toByteArray(Charsets.UTF_8).forEach { byte ->
            val c = byte.toInt() and 0xFF
            val ch = c.toChar()
            val unreserved = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') ||
                ch == '-' || ch == '_' || ch == '.' || ch == '~'
            if (unreserved) {
                builder.append(ch)
            } else {
                builder.append('%')
                builder.append(c.toString(16).uppercase().padStart(2, '0'))
            }
        }
        return builder.toString()
    }

    fun decodeComponent(value: String): String {
        if (!value.contains('%')) return value
        val out = StringBuilder()
        val bytes = ArrayList<Byte>()
        fun flush() {
            if (bytes.isNotEmpty()) {
                out.append(String(bytes.toByteArray(), Charsets.UTF_8))
                bytes.clear()
            }
        }
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '%' && i + 2 < value.length) {
                val parsed = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (parsed != null) {
                    bytes.add(parsed.toByte())
                    i += 3
                    continue
                }
            }
            flush()
            out.append(ch)
            i++
        }
        flush()
        return out.toString()
    }
}

/**
 * 从栈顶 entry 重建**真实**路由（含参数），用于「同目标同参数不重复入栈」的去重。
 *
 * `destination.route` 只有模板（`web?title={title}&...`），不能用来判断参数是否相同。
 * 这里用 arguments 里的实际值替换占位符；内存句柄不同即不同页面，绝不互相替换。
 * 无法重建时退回模板（此时只影响幂等，不影响正确性）。
 */
fun actualRouteOf(entry: androidx.navigation.NavBackStackEntry): String {
    val pattern = entry.destination.route ?: return ""
    val args = entry.arguments ?: return pattern
    var route = pattern
    entry.destination.arguments.keys.forEach { name ->
        val value = args.get(name) ?: return@forEach
        val encoded = when (value) {
            is String -> value
            is Long, is Int, is Float, is Double, is Boolean -> value.toString()
            else -> value.toString()
        }
        route = route.replace("{$name}", encoded)
    }
    return route
}

/** 受控路由目标，供深链校验与测试使用。 */
sealed interface Dest {
    val route: String

    enum class Root(override val route: String) : Dest {
        OVERVIEW(Routes.OVERVIEW), FEATURES(Routes.FEATURES), ME(Routes.ME),
    }

    data class Simple(override val route: String) : Dest
    data object SimpleSrun : Dest {
        override val route: String get() = Routes.SRUN
    }

    data class Account(val serviceId: String) : Dest {
        override val route: String get() = Routes.account(serviceId)
    }

    /** 快递助手独立页：tab 为受控子页名，focus=pickup 区分「查询取件码」入口。 */
    data class ExpressPickup(val tab: String, val focus: String?) : Dest {
        override val route: String
            get() = buildString {
                append(Routes.EXPRESS_PICKUP)
                if (tab.isNotBlank()) append('/').append(tab)
                if (!focus.isNullOrBlank()) append('/').append(focus)
            }
    }

    data class ServiceWeb(val serviceId: String) : Dest {
        override val route: String get() = "${Routes.SERVICE_WEB}/${Routes.encodeComponent(serviceId)}"
    }

    data class PuActivity(val activityId: Long) : Dest {
        override val route: String get() = Routes.puActivity(activityId)
    }

    data class Jwxt(val page: JwxtPage) : Dest {
        override val route: String get() = Routes.jwxt(page)
    }

    data class Sdgy(val page: SdgyPage) : Dest {
        override val route: String get() = Routes.sdgy(page)
    }

    data class Pu(val page: PuPage) : Dest {
        override val route: String get() = Routes.pu(page)
    }

    data class Cx(val page: CxPage) : Dest {
        override val route: String get() = Routes.cx(page)
    }

    data class Zhs(val page: ZhsPage) : Dest {
        override val route: String get() = Routes.zhs(page)
    }

    data class Sportsyun(val page: SportsyunPage) : Dest {
        override val route: String get() = Routes.sportsyun(page)
    }

    data class JwxtPlanDetail(val planId: String) : Dest {
        override val route: String get() = Routes.jwxtPlanDetail(planId)
    }

    data class SdgyClassroomDetail(val handle: String) : Dest {
        override val route: String get() = Routes.sdgyClassroomDetail(handle)
    }

    data class CxWork(val handle: String) : Dest {
        override val route: String get() = Routes.cxWork(handle)
    }

    /** 插件页面：只携带插件 id 与页面 id。 */
    data class Plugin(val pluginId: String, val pageId: String) : Dest {
        override val route: String get() = Routes.pluginPage(pluginId, pageId)
    }
}
