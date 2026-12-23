package com.sdmu.guanlitong.ui.page

import androidx.compose.runtime.Composable
import com.sdmu.guanlitong.data.CxPage
import com.sdmu.guanlitong.data.JwxtPage
import com.sdmu.guanlitong.data.PuPage
import com.sdmu.guanlitong.data.SdgyPage
import com.sdmu.guanlitong.data.SportsyunPage
import com.sdmu.guanlitong.data.ZhsPage
import com.sdmu.guanlitong.ui.navigation.Routes

/**
 * 全屏页面的路由分发：把路由字符串映射到对应的 Screen。
 *
 * 页面从 [PageRepositoryHolder] 取仓库，账号/会话现取；
 * 路由只含稳定 ID / 受控枚举 / 内存句柄，缺失时返回 null 由容器 finish 回来源。
 */
object PageScreens {

    /** 解析路由为可组合内容；未注册或参数非法时返回 null。 */
    fun resolve(route: String, nav: PageNavigator): (@Composable () -> Unit)? {
        val path = route.substringBefore('?').trim('/')
        if (path.isEmpty()) return null
        val segments = path.split('/')
        val query = route.substringAfter('?', "")
            .split('&')
            .filter { it.contains('=') }
            .associate { it.substringBefore('=') to Routes.decodeComponent(it.substringAfter('=')) }
        return when (segments[0]) {
            Routes.ONBOARDING -> { { OnboardingPage(nav) } }
            Routes.ABOUT -> { {
                com.sdmu.guanlitong.ui.mine.AboutScreen(onBack = { nav.back() })
            } }
            // 应用图标选择：内部页，不进深链白名单。
            Routes.APP_ICON -> { {
                com.sdmu.guanlitong.ui.mine.AppIconScreen(onBack = { nav.back() })
            } }
            Routes.ACCOUNT_MANAGEMENT -> { { AccountManagementPage(nav) } }
            Routes.EXPRESS_PICKUP -> { {
                ExpressPickupPage(segments.getOrNull(1) ?: query["tab"], nav)
            } }
            // 正式版始终可用的本地配置页，不依赖登录与网络。
            Routes.LLM_SETTINGS -> { { LlmSettingsPage(nav) } }
            // 插件管理/市场是内部页：只在 PageScreens 映射，不进 Routes.decode 深链白名单。
            Routes.PLUGIN_MANAGER -> { {
                com.sdmu.guanlitong.ui.plugin.PluginManagerScreen(
                    onBack = { nav.back() },
                    onOpen = { nav.open(it) },
                )
            } }
            Routes.PLUGIN_MARKET -> { {
                com.sdmu.guanlitong.ui.plugin.PluginMarketScreen(
                    onBack = { nav.back() },
                    onOpenRepo = { owner, repo ->
                        nav.open(Routes.pluginMarketDetail(owner, repo))
                    },
                )
            } }
            Routes.PLUGIN_MARKET_DETAIL -> segments.getOrNull(1)?.let { owner ->
                segments.getOrNull(2)?.let { repo ->
                    {
                        com.sdmu.guanlitong.ui.plugin.PluginMarketDetailScreen(
                            owner = Routes.decodeComponent(owner),
                            repo = Routes.decodeComponent(repo),
                            onBack = { nav.back() },
                        )
                    }
                }
            }
            Routes.PLUGIN_DETAIL -> segments.getOrNull(1)?.let { id ->
                {
                    com.sdmu.guanlitong.ui.plugin.PluginDetailScreen(
                        pluginId = Routes.decodeComponent(id),
                        onBack = { nav.back() },
                    )
                }
            }
            Routes.DEEPSEEK_LOGIN -> { { DeepSeekLoginPage(nav) } }
            Routes.RATING_CENTER -> { { RatingCenterPage(nav) } }
            Routes.RATING_COURSE -> segments.getOrNull(1)
                ?.let { { RatingCoursePage(Routes.decodeComponent(it), nav) } }
            Routes.RATING_HISTORY -> { { RatingHistoryPage(nav) } }
            Routes.RATING_PRIVACY -> { { RatingPrivacyPage(nav) } }
            Routes.LLM_EDITOR -> segments.getOrNull(1)?.let { segment ->
                if (segment == "add") {
                    { LlmEditorPage(null, nav) }
                } else {
                    { LlmEditorPage(Routes.decodeComponent(segment), nav) }
                }
            }
            Routes.ACCOUNT -> segments.getOrNull(1)
                ?.let { { AccountPage(Routes.decodeComponent(it), query["returnAfterLogin"], nav) } }
            Routes.SERVICE_WEB -> segments.getOrNull(1)
                ?.let {
                    {
                        ServiceWebPage(
                            serviceId = Routes.decodeComponent(it),
                            handle = query["key"].orEmpty(),
                            returnAfterLogin = query["returnAfterLogin"] == "1",
                            nav = nav,
                        )
                    }
                }
            Routes.SRUN -> { { SrunPage(nav) } }
            Routes.ZHS_STUDY -> { { ZhsStudyPage(nav) } }
            // 知到单元测试刷分进度页：任务状态在进程内，路由无参数。
            Routes.ZHS_EXAM_PROGRESS -> { { ZhsExamProgressPage(nav) } }
            Routes.CX_STUDY -> { { CxStudyPage(nav) } }
            Routes.CX_GESTURE -> { {
                CxGesturePage(
                    activeId = query["activeId"].orEmpty(),
                    courseId = query["courseId"].orEmpty(),
                    classId = query["classId"].orEmpty(),
                    handle = query["key"].orEmpty(),
                    nav = nav,
                )
            } }
            Routes.JWXT -> segments.getOrNull(1)
                ?.let { name -> JwxtPage.entries.firstOrNull { it.name == name } }
                ?.let { page -> { JwxtPageRoute(page, nav) } }
            Routes.JWXT_PLAN_DETAIL -> segments.getOrNull(1)
                ?.let { { JwxtPlanDetailPage(Routes.decodeComponent(it), nav) } }
            Routes.SDGY -> segments.getOrNull(1)
                ?.let { name -> SdgyPage.entries.firstOrNull { it.name == name } }
                ?.let { page -> { SdgyPageRoute(page, nav) } }
            Routes.SDGY_CLASSROOM_DETAIL -> segments.getOrNull(1)
                ?.let { { SdgyClassroomDetailPage(Routes.decodeComponent(it), nav) } }
            Routes.PU -> segments.getOrNull(1)
                ?.let { name -> PuPage.entries.firstOrNull { it.name == name } }
                ?.let { page -> { PuPageRoute(page, query["activityId"]?.toLongOrNull(), nav) } }
            Routes.PU_ACTIVITY -> segments.getOrNull(1)?.toLongOrNull()
                ?.let { { PuActivityPage(it, nav) } }
            Routes.CX -> segments.getOrNull(1)
                ?.let { name -> CxPage.entries.firstOrNull { it.name == name } }
                ?.let { page -> { CxPageRoute(page, nav) } }
            Routes.CX_COURSE_HOME -> { {
                CxCourseHomePage(query["courseId"].orEmpty(), query["clazzId"].orEmpty(), nav)
            } }
            Routes.CX_COURSE_DETAIL -> { {
                CxCourseDetailPage(query["courseId"].orEmpty(), query["clazzId"].orEmpty(), nav)
            } }
            Routes.CX_COURSE_MATERIALS -> { {
                CxCourseMaterialsPage(query["courseId"].orEmpty(), query["clazzId"].orEmpty(), nav)
            } }
            Routes.CX_COURSE_SELFTEST -> when (segments.getOrNull(1)) {
                "create" -> { {
                    CxSelfTestCreatePage(
                        query["courseId"].orEmpty(),
                        query["clazzId"].orEmpty(),
                        nav,
                    )
                } }

                "captcha" -> query["key"]?.let { { CxSelfTestCaptchaPage(it, nav) } }
                "answer" -> query["key"]?.let { { CxSelfTestAnswerPage(it, nav) } }
                else -> { {
                    CxCourseSelfTestPage(
                        query["courseId"].orEmpty(),
                        query["clazzId"].orEmpty(),
                        nav,
                    )
                } }
            }
            Routes.CX_SELFTEST_EXPORTS -> { { CxSelfTestExportsPage(nav) } }
            Routes.CX_SELFTEST_EXPORT -> segments.getOrNull(1)
                ?.let { { CxSelfTestExportPage(Routes.decodeComponent(it), nav) } }
            Routes.CX_WORK -> segments.getOrNull(1)
                ?.let { { CxWorkPage(Routes.decodeComponent(it), nav) } }
            Routes.CX_INBOX_DETAIL -> query["key"]?.let { { CxInboxDetailPage(it, nav) } }
            Routes.ZHS -> segments.getOrNull(1)
                ?.let { name -> ZhsPage.entries.firstOrNull { it.name == name } }
                ?.let { page -> { ZhsPageRoute(page, nav) } }
            Routes.ZHS_COURSE_DETAIL -> {
                val courseId = segments.getOrNull(1)?.toLongOrNull()
                val recruitId = segments.getOrNull(2)?.toLongOrNull()
                if (courseId != null && recruitId != null) {
                    { ZhsCourseHomePage(courseId, recruitId, nav) }
                } else null
            }
            Routes.ZHS_COURSE_CHAPTERS -> {
                val courseId = segments.getOrNull(1)?.toLongOrNull()
                val recruitId = segments.getOrNull(2)?.toLongOrNull()
                if (courseId != null && recruitId != null) {
                    { ZhsCourseChaptersPage(courseId, recruitId, nav) }
                } else null
            }
            Routes.ZHS_COURSE_HOMEWORK -> {
                val courseId = segments.getOrNull(1)?.toLongOrNull()
                val recruitId = segments.getOrNull(2)?.toLongOrNull()
                if (courseId != null && recruitId != null) {
                    { ZhsCourseHomeworkPage(courseId, recruitId, nav) }
                } else null
            }
            Routes.ZHS_MEET_PROGRESS -> {
                { ZhsMeetProgressPage(nav) }
            }
            Routes.ZHS_COURSE_MEET -> {
                val courseId = segments.getOrNull(1)?.toLongOrNull()
                val recruitId = segments.getOrNull(2)?.toLongOrNull()
                if (courseId != null && recruitId != null) {
                    { ZhsCourseMeetPage(courseId, recruitId, nav) }
                } else null
            }
            Routes.ZHS_COURSE_HOMEWORK_ANSWER -> {
                val courseId = segments.getOrNull(1)?.toLongOrNull()
                val recruitId = segments.getOrNull(2)?.toLongOrNull()
                val stuExamId = query["stuExamId"]?.takeIf { it.isNotBlank() }
                val examId = query["examId"]?.takeIf { it.isNotBlank() }
                if (courseId != null && recruitId != null && stuExamId != null && examId != null) {
                    {
                        ZhsExamAnswerPage(
                            courseId = courseId,
                            recruitId = recruitId,
                            stuExamId = stuExamId,
                            examId = examId,
                            title = query["title"].orEmpty(),
                            chapter = query["chapter"].orEmpty(),
                            nav = nav,
                        )
                    }
                } else null
            }
            Routes.ZHS_COURSE_REPORT -> {
                val courseId = segments.getOrNull(1)?.toLongOrNull()
                val recruitId = segments.getOrNull(2)?.toLongOrNull()
                if (courseId != null && recruitId != null) {
                    { ZhsCourseReportPage(courseId, recruitId, nav) }
                } else null
            }
            Routes.ZHS_COURSE_QA -> {
                val courseId = segments.getOrNull(1)?.toLongOrNull()
                val recruitId = segments.getOrNull(2)?.toLongOrNull()
                if (courseId != null && recruitId != null) {
                    { ZhsCourseQaPage(courseId, recruitId, nav) }
                } else null
            }
            Routes.ZHS_COURSE_QA_ANSWER -> {
                val courseId = segments.getOrNull(1)?.toLongOrNull()
                val recruitId = segments.getOrNull(2)?.toLongOrNull()
                val questionId = segments.getOrNull(3)
                    ?.let { Routes.decodeComponent(it) }
                    ?.takeIf { it.isNotBlank() }
                if (courseId != null && recruitId != null && questionId != null) {
                    { ZhsCourseQaAnswerPage(courseId, recruitId, questionId, nav) }
                } else null
            }
            Routes.SPORTSYUN -> segments.getOrNull(1)
                ?.let { name -> SportsyunPage.entries.firstOrNull { it.name == name } }
                ?.let { page -> { SportsyunPageRoute(page, nav) } }
            Routes.WEB -> { {
                WebPage(
                    title = query["title"].orEmpty(),
                    appId = query["appId"].orEmpty(),
                    lx = query["lx"] ?: "2",
                    handle = query["key"].orEmpty(),
                    expand = query["expand"] == "1",
                    nav = nav,
                )
            } }
            else -> null
        }
    }
}
