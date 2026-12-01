package com.sdmu.guanlitong.ui.page

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.AccountDefaults
import com.sdmu.guanlitong.data.CookieUtils
import com.sdmu.guanlitong.data.CxPage
import com.sdmu.guanlitong.data.JwxtPage
import com.sdmu.guanlitong.data.PuPage
import com.sdmu.guanlitong.data.SdgyPage
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.SportsyunPage
import com.sdmu.guanlitong.data.ZhsPage
import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxCourseIndex
import com.sdmu.guanlitong.data.cx.CxCredStore
import com.sdmu.guanlitong.data.cx.CxDocTaskStatus
import com.sdmu.guanlitong.data.jwxt.JwxtAccess
import com.sdmu.guanlitong.data.jwxt.JwxtOrigin
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.jwxt.SessionRelogin
import com.sdmu.guanlitong.data.sportsyun.SportsyunRepository
import com.sdmu.guanlitong.data.zhs.ZhsCourseCache
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.data.zhs.ZhsSessionStore
import com.sdmu.guanlitong.service.CxSignManualNotify
import com.sdmu.guanlitong.ui.account.AccountScreen
import com.sdmu.guanlitong.ui.mine.AccountManagementScreen
import com.sdmu.guanlitong.ui.mine.SmartNowDebugScreen
import com.sdmu.guanlitong.ui.account.GrabLoginCard
import com.sdmu.guanlitong.ui.cx.CxCourseDetailScreen
import com.sdmu.guanlitong.ui.cx.CxCourseHomeScreen
import com.sdmu.guanlitong.ui.cx.CxCoursesScreen
import com.sdmu.guanlitong.ui.cx.CxGestureSignScreen
import com.sdmu.guanlitong.ui.cx.CxInboxScreen
import com.sdmu.guanlitong.ui.cx.CxMaterialsScreen
import com.sdmu.guanlitong.ui.cx.CxSignScreen
import com.sdmu.guanlitong.ui.cx.CxSignSettingsScreen
import com.sdmu.guanlitong.ui.cx.CxStudyDetailScreen
import com.sdmu.guanlitong.ui.cx.CxWorkAnswerScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtAcademicScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtExamsScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtGradesScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtHubScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtPageLogin
import com.sdmu.guanlitong.ui.jwxt.JwxtProfileScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtRetakeScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtSelectionScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtTasksScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtTeachingPlanDetailScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtTeachingPlanScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtTextbookOrdersScreen
import com.sdmu.guanlitong.ui.jwxt.JwxtTextbookScreen
import com.sdmu.guanlitong.ui.navigation.GestureSignRequests
import com.sdmu.guanlitong.ui.navigation.ReleasePayloadOnDestroy
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.navigation.WebRequests
import com.sdmu.guanlitong.ui.navigation.WorkRequests
import com.sdmu.guanlitong.ui.onboarding.OnboardingScreen
import com.sdmu.guanlitong.ui.pu.PuActivitiesScreen
import com.sdmu.guanlitong.ui.pu.PuActivityDetailScreen
import com.sdmu.guanlitong.ui.pu.PuCreditScreen
import com.sdmu.guanlitong.ui.pu.PuFriendsScreen
import com.sdmu.guanlitong.ui.pu.PuMineScreen
import com.sdmu.guanlitong.ui.pu.PuPersonalCodeScreen
import com.sdmu.guanlitong.ui.pu.PuScanScreen
import com.sdmu.guanlitong.ui.pu.PuSignCodeScreen
import com.sdmu.guanlitong.ui.sdgy.SdgyClassroomDetailScreen
import com.sdmu.guanlitong.ui.sdgy.SdgyClassroomDetails
import com.sdmu.guanlitong.ui.sdgy.SdgyFreeClassroomScreen
import com.sdmu.guanlitong.ui.sdgy.SdgyHubScreen
import com.sdmu.guanlitong.ui.sdgy.SdgyPayScreen
import com.sdmu.guanlitong.ui.sdgy.SdgyPowerScreen
import com.sdmu.guanlitong.ui.sdgy.SdgySchoolCalendarScreen
import com.sdmu.guanlitong.ui.sdgy.SdgyShotScreen
import com.sdmu.guanlitong.ui.sdgy.SdgyWebScreen
import com.sdmu.guanlitong.ui.sportsyun.SportsyunCurrentScreen
import com.sdmu.guanlitong.ui.sportsyun.SportsyunHistoryScreen
import com.sdmu.guanlitong.ui.sportsyun.SportsyunPasswordHelpDialog
import com.sdmu.guanlitong.ui.sportsyun.SportsyunPasswordScreen
import com.sdmu.guanlitong.ui.sportsyun.SportsyunPrescriptionScreen
import com.sdmu.guanlitong.ui.sportsyun.SportsyunStandardsScreen
import com.sdmu.guanlitong.ui.srun.SrunScreen
import com.sdmu.guanlitong.ui.web.ServiceWebScreen
import com.sdmu.guanlitong.ui.zhs.ZhsBrushProgressScreen
import com.sdmu.guanlitong.ui.zhs.ZhsCourseDetailScreen
import com.sdmu.guanlitong.ui.zhs.ZhsCoursesScreen
import kotlinx.coroutines.launch

/** 页面共享的运行时上下文：仓库、教务访问、当前账号会话。 */
private class PageContext(val nav: PageNavigator) {
    val appContext get() = nav.context.applicationContext
    val repository get() = PageRepositoryHolder.get(appContext)
    val accounts get() = repository.accounts
    val jwxtSource get() = repository.settings.jwxtSource.value
    val jwxtServiceUrl get() = repository.urlFor(ServiceCatalog.byId("jwxt")!!)
    val grabUrl get() = repository.urlFor(ServiceCatalog.byId("grab")!!)

    val cxSession get() = CxCredStore(appContext).session
    val zhsAccount get() = ZhsSessionStore(appContext).account
}

@Composable
private fun pageContext(nav: PageNavigator) = remember(nav) { PageContext(nav) }

@Composable
private fun PageContext.rememberJwxtAccess(): JwxtAccess {
    val source by repository.settings.jwxtSource.collectAsState()
    val urls by repository.settings.urls.collectAsState()
    val state by accounts.accounts.collectAsState()
    val account = state[if (source == JwxtSource.Grab) "grab" else "jwxt"]
    return remember(accounts, source, urls, account?.username, account?.loggedIn, account?.lastLoginAt) {
        val officialUrl = jwxtServiceUrl
        val assistantUrl = grabUrl
        val relogin = SessionRelogin(accounts)
        JwxtAccess(source, officialUrl, assistantUrl) { relogin.relogin(source, officialUrl, assistantUrl) }
    }
}

/** 打开功能入口：网页/外部应用走各自通道，原生页开新 Activity。 */
private fun openFeature(nav: PageNavigator, feature: ServiceFeature) {
    val ctx = nav.context
    val repository = PageRepositoryHolder.get(nav.context)
    fun opened() = repository.recentFeatures.record(feature.id)
    when (val action = feature.action) {
        is FeatureAction.SdgyApp -> {
            val web = action.action
            when {
                web.opensExternalApp -> runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web.url)))
                }.onSuccess { opened() }.onFailure {
                    Toast.makeText(ctx, "没有能打开「${web.title}」的应用", Toast.LENGTH_SHORT).show()
                }
                web.isAppInternal ->
                    Toast.makeText(ctx, "这个功能暂时不能在管院通里打开", Toast.LENGTH_SHORT).show()
                repository.accounts.accounts.value["sdgy"]?.loggedIn != true ->
                    nav.open(Routes.account("sdgy"))
                else -> {
                    opened()
                    nav.open(Routes.web(web.title, web.appId, web.lx, WebRequests.put(web.url)))
                }
            }
        }
        is FeatureAction.External -> {
            val packageName = ServiceCatalog.byId(action.serviceId)?.externalPackage
            val intent = packageName?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
            if (intent != null) {
                ctx.startActivity(intent)
                opened()
            } else {
                opened()
                nav.open(Routes.serviceWeb(action.serviceId, handle = ""))
            }
        }
        is FeatureAction.Web -> {
            opened()
            val handle = action.url?.takeIf { it.isNotBlank() }?.let { WebRequests.put(it) }.orEmpty()
            nav.open(Routes.serviceWeb(action.serviceId, handle))
        }
        else -> Routes.routeOf(action)?.let { opened(); nav.open(it) }
    }
}

// ── 首启引导 ─────────────────────────────────────────────────

@Composable
fun OnboardingPage(nav: PageNavigator) {
    val ctx = pageContext(nav)
    val accounts by ctx.accounts.accounts.collectAsState()
    OnboardingScreen(
        jwxtLoggedIn = accounts["jwxt"]?.loggedIn == true,
        // 完成标记与真正出栈绑定：预测返回被取消时不会误标「已看过」。
        onExit = {
            if (nav.activity.isFinishing) com.sdmu.guanlitong.data.OnboardingPrefs.markDone(nav.context)
        },
        onSkip = { nav.back() },
        onAddAccount = { nav.open(Routes.account("jwxt")) },
        onFinish = { nav.back() },
    )
}

// ── 账号 / 服务网页 ───────────────────────────────────────────

@Composable
fun AccountManagementPage(nav: PageNavigator) {
    val ctx = pageContext(nav)
    val accounts by ctx.accounts.accounts.collectAsState()
    AccountManagementScreen(
        accounts = accounts,
        jwxtSource = ctx.jwxtSource,
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account(it.id)) },
    )
}

@Composable
fun SmartNowDebugPage(nav: PageNavigator) {
    SmartNowDebugScreen(onBack = { nav.back() })
}

@Composable
fun AccountPage(serviceId: String, returnAfterLogin: String?, nav: PageNavigator) {
    val ctx = pageContext(nav)
    val accounts by ctx.accounts.accounts.collectAsState()
    val service = ServiceCatalog.byId(serviceId) ?: return
    AccountScreen(
        service = service,
        account = accounts[service.id] ?: Account(serviceId = service.id),
        serviceUrl = ctx.repository.urlFor(service),
        store = ctx.accounts,
        onBack = { nav.back() },
        onOpenWeb = { nav.open(Routes.serviceWeb(service.id, handle = "")) },
        onOpenTimetable = if (service.id == "jwxt") {
            { nav.open(Routes.jwxt(JwxtPage.Timetable)) }
        } else null,
        jwxtSource = ctx.jwxtSource,
        onSelectJwxtSource = if (service.id == "jwxt") {
            { source: JwxtSource -> ctx.repository.settings.setJwxtSource(source) }
        } else null,
        grabAccount = accounts["grab"],
        grabUrl = ctx.grabUrl,
        onOpenSportsyunPassword = { nav.open(Routes.sportsyun(SportsyunPage.Password)) },
        onSportsyunLoginSuccess = {
            val target = com.sdmu.guanlitong.ui.navigation.NavPolicy.loginReturnTarget(
                serviceId = service.id,
                returnRoute = returnAfterLogin,
                loginSucceeded = true,
            )
            if (target != null && !nav.activity.isFinishing) nav.back()
        },
        onGrabLoginChanged = { },
    )
}

@Composable
fun ServiceWebPage(serviceId: String, handle: String, returnAfterLogin: Boolean, nav: PageNavigator) {
    val ctx = pageContext(nav)
    val service = ServiceCatalog.byId(serviceId) ?: return
    ReleasePayloadOnDestroy(handle.ifBlank { serviceId }) {
        if (handle.isNotBlank()) WebRequests.remove(handle)
    }
    ServiceWebScreen(
        service = service,
        startUrl = WebRequests.peek(handle) ?: ctx.repository.urlFor(service),
        onBack = { nav.back() },
        onLoggedIn = {
            if (!nav.activity.isFinishing) {
                ctx.accounts.markWebLoggedIn(service.id)
                // 只有从原生课表进入的教务网页需要登录后自动回去。
                if (returnAfterLogin && (service.id == "jwxt" || service.id == "grab")) nav.back()
            }
        },
    )
}

@Composable
fun SrunPage(nav: PageNavigator) {
    SrunScreen(accounts = PageRepositoryHolder.get(nav.context).accounts, onBack = { nav.back() })
}

// ── 刷课 / 手势 / 作业 ────────────────────────────────────────

@Composable
fun ZhsStudyPage(nav: PageNavigator) {
    ZhsBrushProgressScreen(
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account(ZhsRepository.SERVICE_ID)) },
    )
}

@Composable
fun CxStudyPage(nav: PageNavigator) {
    CxStudyDetailScreen(onBack = { nav.back() })
}

@Composable
fun CxGesturePage(activeId: String, courseId: String, classId: String, handle: String, nav: PageNavigator) {
    val names = GestureSignRequests.peek(handle)
    ReleasePayloadOnDestroy(handle) { GestureSignRequests.remove(handle) }
    val context = LocalContext.current
    CxGestureSignScreen(
        activeId = activeId,
        courseId = courseId,
        classId = classId,
        courseName = names?.courseName.orEmpty(),
        activeName = names?.activeName.orEmpty(),
        onBack = { nav.back() },
        onDone = { success, message ->
            if (success) {
                Toast.makeText(context, "签到成功", Toast.LENGTH_SHORT).show()
                CxSignManualNotify.notifySuccess(
                    context = context,
                    title = "签到成功",
                    body = message.ifBlank { "手势签到已提交" },
                )
            }
        },
    )
}

@Composable
fun CxWorkPage(handle: String, nav: PageNavigator) {
    val payload = WorkRequests.peek(handle)
    if (payload == null) {
        // 句柄失效：回收件箱，不猜 entryUrl。
        LaunchedEffect(handle) { nav.replace(Routes.cx(CxPage.Inbox)) }
        return
    }
    ReleasePayloadOnDestroy(handle) { WorkRequests.remove(handle) }
    CxWorkAnswerScreen(entryUrl = payload.entryUrl, title = payload.title, onBack = { nav.back() })
}

// ── 教务 ─────────────────────────────────────────────────────

@Composable
fun JwxtPageRoute(page: JwxtPage, nav: PageNavigator) {
    val ctx = pageContext(nav)
    val accounts by ctx.accounts.accounts.collectAsState()
    var refreshToken by remember { mutableIntStateOf(0) }
    val access = ctx.rememberJwxtAccess()
    val jwxtAccount = accounts["jwxt"] ?: Account(serviceId = "jwxt")
    val savedPassword = remember(jwxtAccount.username, jwxtAccount.hasPassword) {
        ctx.accounts.passwordOf("jwxt").orEmpty()
    }
    val webServiceId = if (access.source == JwxtSource.Grab) "grab" else "jwxt"
    val openWeb = { nav.open(Routes.serviceWeb(webServiceId, handle = "")) }
    val openGrabLogin = { nav.open(Routes.account("jwxt")) }
    val saveJwxtLogin: (String, String, Boolean, String) -> Unit = { u, p, r, c ->
        CookieUtils.replaceFor(JwxtOrigin.ORIGIN, c, "/jwglxt")
        if (r) ctx.accounts.markLoggedIn(serviceId = "jwxt", username = u, password = p)
        else {
            ctx.accounts.forgetPassword("jwxt")
            ctx.accounts.markLoggedIn(serviceId = "jwxt", username = u)
        }
        refreshToken++
    }
    val pageLogin = JwxtPageLogin(
        refreshToken = refreshToken,
        initialUsername = jwxtAccount.username,
        initialPassword = savedPassword,
        rememberInitial = AccountDefaults.REMEMBER_PASSWORD,
        onLoginSuccess = saveJwxtLogin,
        onGrabLogin = openGrabLogin,
    )
    when (page) {
        JwxtPage.Timetable -> JwxtScreen(
            access = access,
            refreshToken = refreshToken,
            initialUsername = jwxtAccount.username,
            initialPassword = savedPassword,
            rememberInitial = AccountDefaults.REMEMBER_PASSWORD,
            onLoginSuccess = saveJwxtLogin,
            onGrabLogin = openGrabLogin,
            onBack = { nav.back() },
            onOpenWeb = { nav.open(Routes.serviceWeb(webServiceId, handle = "", returnAfterLogin = true)) },
        )
        JwxtPage.Hub -> JwxtHubScreen(
            access = access,
            onBack = { nav.back() },
            onOpenWeb = openWeb,
            onOpenTimetable = { nav.open(Routes.jwxt(JwxtPage.Timetable)) },
            onOpenGrades = { nav.open(Routes.jwxt(JwxtPage.Grades)) },
            onOpenExams = { nav.open(Routes.jwxt(JwxtPage.Exams)) },
            onOpenSelection = { nav.open(Routes.jwxt(JwxtPage.Selection)) },
            onOpenTasks = { nav.open(Routes.jwxt(JwxtPage.Tasks)) },
            onOpenAcademic = { nav.open(Routes.jwxt(JwxtPage.Academic)) },
            onOpenRetake = { nav.open(Routes.jwxt(JwxtPage.Retake)) },
            onOpenTeachingPlan = { nav.open(Routes.jwxt(JwxtPage.TeachingPlan)) },
            onOpenTextbooks = { nav.open(Routes.jwxt(JwxtPage.Textbooks)) },
            onOpenTextbookOrders = { nav.open(Routes.jwxt(JwxtPage.TextbookOrders)) },
            onOpenProfile = { nav.open(Routes.jwxt(JwxtPage.Profile)) },
        )
        JwxtPage.Grades -> JwxtGradesScreen(
            access = access, refreshToken = refreshToken,
            initialUsername = jwxtAccount.username, initialPassword = savedPassword,
            rememberInitial = AccountDefaults.REMEMBER_PASSWORD,
            onLoginSuccess = saveJwxtLogin, onGrabLogin = openGrabLogin,
            onBack = { nav.back() },
            onOpenWeb = openWeb,
        )
        JwxtPage.Exams -> JwxtExamsScreen(
            access = access, refreshToken = refreshToken,
            initialUsername = jwxtAccount.username, initialPassword = savedPassword,
            rememberInitial = AccountDefaults.REMEMBER_PASSWORD,
            onLoginSuccess = saveJwxtLogin, onGrabLogin = openGrabLogin,
            onBack = { nav.back() },
            onOpenWeb = openWeb,
        )
        JwxtPage.Selection -> JwxtSelectionScreen(
            access = access, refreshToken = refreshToken,
            initialUsername = jwxtAccount.username, initialPassword = savedPassword,
            rememberInitial = AccountDefaults.REMEMBER_PASSWORD,
            onLoginSuccess = saveJwxtLogin, onGrabLogin = openGrabLogin,
            onBack = { nav.back() },
            onOpenWeb = openWeb,
            grabLoginContent = {
                GrabLoginCard(
                    grabUrl = ctx.grabUrl,
                    account = accounts["grab"] ?: Account(serviceId = "grab"),
                    store = ctx.accounts,
                    onLoggedIn = { refreshToken++ },
                    onSignedOut = { refreshToken++ },
                )
            },
        )
        JwxtPage.Academic -> JwxtAcademicScreen(access, pageLogin, { nav.back() }, openWeb)
        JwxtPage.Retake -> JwxtRetakeScreen(access, pageLogin, { nav.back() }, openWeb)
        JwxtPage.TeachingPlan -> JwxtTeachingPlanScreen(
            access = access, login = pageLogin, onBack = { nav.back() },
            onOpenWeb = openWeb,
            onOpenPlan = { nav.open(Routes.jwxtPlanDetail(it)) },
        )
        JwxtPage.Textbooks -> JwxtTextbookScreen(access, pageLogin, { nav.back() }, openWeb)
        JwxtPage.TextbookOrders -> JwxtTextbookOrdersScreen(access, pageLogin, { nav.back() }, openWeb)
        JwxtPage.Profile -> JwxtProfileScreen(access, pageLogin, { nav.back() }, openWeb)
        JwxtPage.Tasks -> JwxtTasksScreen(
            access = access, refreshToken = refreshToken, onBack = { nav.back() },
            onOpenWeb = openWeb,
            onOpenSelection = { nav.open(Routes.jwxt(JwxtPage.Selection)) },
        )
    }
}

@Composable
fun JwxtPlanDetailPage(planId: String, nav: PageNavigator) {
    JwxtTeachingPlanDetailScreen(
        access = pageContext(nav).rememberJwxtAccess(),
        planId = planId,
        onBack = { nav.back() },
    )
}

// ── 山管 ─────────────────────────────────────────────────────

@Composable
fun SdgyPageRoute(page: SdgyPage, nav: PageNavigator) {
    val ctx = pageContext(nav)
    when (page) {
        SdgyPage.Hub -> SdgyHubScreen(
            onBack = { nav.back() },
            onOpenFeature = { openFeature(nav, it) },
            onOpenNative = { nav.open(Routes.sdgy(it)) },
            onOpenWeb = { title, appId, url, lx ->
                nav.open(Routes.web(title, appId, lx, WebRequests.put(url)))
            },
            onOpenAccount = { nav.open(Routes.account("sdgy")) },
        )
        SdgyPage.Timetable -> JwxtPageRoute(JwxtPage.Timetable, nav)
        SdgyPage.Pay -> SdgyPayScreen(onBack = { nav.back() }, onOpenAccount = { nav.open(Routes.account("sdgy")) })
        SdgyPage.Power -> SdgyPowerScreen(onBack = { nav.back() })
        SdgyPage.FreeClassroom -> SdgyFreeClassroomScreen(
            onBack = { nav.back() },
            onOpenAccount = { nav.open(Routes.account("sdgy")) },
            onOpenRoom = { nav.open(Routes.sdgyClassroomDetail(it)) },
        )
        SdgyPage.SchoolCalendar -> SdgySchoolCalendarScreen(onBack = { nav.back() })
        SdgyPage.Shot -> SdgyShotScreen(onBack = { nav.back() })
    }
}

@Composable
fun SdgyClassroomDetailPage(handle: String, nav: PageNavigator) {
    ReleasePayloadOnDestroy(handle) { SdgyClassroomDetails.remove(handle) }
    SdgyClassroomDetailScreen(
        handle = handle,
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account("sdgy")) },
        onMissing = { nav.back() },
    )
}

@Composable
fun WebPage(title: String, appId: String, lx: String, handle: String, nav: PageNavigator) {
    val url = WebRequests.peek(handle)
    if (url.isNullOrBlank()) {
        // 句柄丢失：不能拿空 URL 调 webAuth/springboard，回来源。
        LaunchedEffect(handle) { nav.back() }
        return
    }
    ReleasePayloadOnDestroy(handle) { WebRequests.remove(handle) }
    SdgyWebScreen(title = title, appId = appId, url = url, lx = lx, onBack = { nav.back() })
}

// ── 口袋校园 ─────────────────────────────────────────────────

@Composable
fun PuPageRoute(page: PuPage, activityId: Long?, nav: PageNavigator) {
    val openPuAccount = { nav.open(Routes.account("pu")) }
    when (page) {
        PuPage.Activities -> PuActivitiesScreen(
            onBack = { nav.back() }, onOpenAccount = openPuAccount,
            onOpenActivity = { nav.open(Routes.puActivity(it)) },
        )
        PuPage.Mine -> PuMineScreen(
            onBack = { nav.back() }, onOpenAccount = openPuAccount,
            onOpenActivity = { nav.open(Routes.puActivity(it)) },
        )
        PuPage.Credit -> PuCreditScreen(onBack = { nav.back() }, onOpenAccount = openPuAccount)
        PuPage.Friends -> PuFriendsScreen(onBack = { nav.back() }, onOpenAccount = openPuAccount)
        PuPage.PersonalCode -> PuPersonalCodeScreen(onBack = { nav.back() }, onOpenAccount = openPuAccount)
        PuPage.Scan -> PuScanScreen(
            onBack = { nav.back() }, onOpenAccount = openPuAccount,
            onOpenActivity = { nav.open(Routes.puActivity(it)) },
        )
        PuPage.SignCode -> PuSignCodeScreen(
            onBack = { nav.back() }, onOpenAccount = openPuAccount, initialActivityId = activityId,
        )
    }
}

@Composable
fun PuActivityPage(activityId: Long, nav: PageNavigator) {
    PuActivityDetailScreen(
        activityId = activityId,
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account("pu")) },
        onOpenSignCode = { nav.open(Routes.pu(PuPage.SignCode, activityId)) },
        onOpenPersonalCode = { nav.open(Routes.pu(PuPage.PersonalCode)) },
    )
}

// ── 学习通 ───────────────────────────────────────────────────

@Composable
fun CxPageRoute(page: CxPage, nav: PageNavigator) {
    val ctx = pageContext(nav)
    val openCourse = { course: CxCourse ->
        CxCourseIndex.save(ctx.cxSession, listOf(course))
        nav.open(Routes.cxCourseHome(course.courseId, course.clazzId))
    }
    val openWork = { url: String, title: String -> nav.open(Routes.cxWork(WorkRequests.put(url, title))) }
    when (page) {
        CxPage.Courses, CxPage.CourseDetail, CxPage.Materials -> CxCoursesScreen(
            onBack = { nav.back() },
            onOpenAccount = { nav.open(Routes.account("cx")) },
            onOpenCourse = openCourse,
        )
        CxPage.Sign -> CxSignScreen(
            onBack = { nav.back() },
            onOpenAccount = { nav.open(Routes.account("cx")) },
            onOpenSettings = { nav.open(Routes.cx(CxPage.SignSettings)) },
            onOpenCourse = openCourse,
            onOpenWork = openWork,
            onOpenGesture = { activeId, courseId, classId, courseName, activeName ->
                val handle = GestureSignRequests.put(courseName, activeName)
                nav.open(Routes.cxGesture(activeId, courseId, classId, handle))
            },
        )
        CxPage.SignSettings -> CxSignSettingsScreen(onBack = { nav.back() })
        CxPage.Inbox -> CxInboxScreen(
            onBack = { nav.back() },
            onOpenAccount = { nav.open(Routes.account("cx")) },
            onOpenWork = openWork,
            onOpenGesture = { activeId, courseId, classId, courseName, activeName ->
                val handle = GestureSignRequests.put(courseName, activeName)
                nav.open(Routes.cxGesture(activeId, courseId, classId, handle))
            },
        )
    }
}

@Composable
fun CxCourseHomePage(courseId: String, clazzId: String, nav: PageNavigator) {
    val course = CxCourseIndex.peek(pageContext(nav).cxSession, courseId, clazzId)
    if (course == null) {
        // 名片不可恢复：回课程列表。
        LaunchedEffect(courseId, clazzId) { nav.replace(Routes.cx(CxPage.Courses)) }
        return
    }
    CxCourseHomeScreen(
        course = course,
        onBack = { nav.back() },
        onOpenModule = { page ->
            when (page) {
                CxPage.CourseDetail -> nav.open(Routes.cxCourseDetail(courseId, clazzId))
                CxPage.Materials -> nav.open(Routes.cxCourseMaterials(courseId, clazzId))
                else -> nav.open(Routes.cx(page))
            }
        },
    )
}

@Composable
fun CxCourseDetailPage(courseId: String, clazzId: String, nav: PageNavigator) {
    val course = CxCourseIndex.peek(pageContext(nav).cxSession, courseId, clazzId)
    if (course == null) {
        LaunchedEffect(courseId, clazzId) { nav.replace(Routes.cx(CxPage.Courses)) }
        return
    }
    CxCourseDetailScreen(course = course, onBack = { nav.back() }, onOpenAccount = { nav.open(Routes.account("cx")) })
}

@Composable
fun CxCourseMaterialsPage(courseId: String, clazzId: String, nav: PageNavigator) {
    val course = CxCourseIndex.peek(pageContext(nav).cxSession, courseId, clazzId)
    if (course == null) {
        LaunchedEffect(courseId, clazzId) { nav.replace(Routes.cx(CxPage.Courses)) }
        return
    }
    CxMaterialsScreen(course = course, onBack = { nav.back() }, onOpenAccount = { nav.open(Routes.account("cx")) })
}

// ── 知到 ─────────────────────────────────────────────────────

@Composable
fun ZhsPageRoute(page: ZhsPage, nav: PageNavigator) {
    val ctx = pageContext(nav)
    ZhsCoursesScreen(
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account(ZhsRepository.SERVICE_ID)) },
        onOpenCourse = { course ->
            ZhsCourseCache.save(ctx.zhsAccount, listOf(course))
            nav.open(Routes.zhsCourseDetail(course.courseId, course.recruitId))
        },
    )
}

@Composable
fun ZhsCourseDetailPage(courseId: Long, recruitId: Long, nav: PageNavigator) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhs(ZhsPage.Courses)) }
        return
    }
    ZhsCourseDetailScreen(
        course = course,
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account(ZhsRepository.SERVICE_ID)) },
        onOpenProgress = { nav.open(Routes.ZHS_STUDY) },
    )
}

// ── 体测 ─────────────────────────────────────────────────────

@Composable
fun SportsyunPageRoute(page: SportsyunPage, nav: PageNavigator) {
    val ctx = pageContext(nav)
    val repo = remember { SportsyunRepository.get(nav.context, ctx.accounts) }
    fun openLogin(from: SportsyunPage) {
        nav.open(Routes.account("sportsyun", returnAfterLogin = Routes.sportsyun(from)))
    }
    val openPassword = {
        // 已有会话时保留会话给原生改密；只有完全没登录时才走网页兜底并清旧态。
        if (!repo.hasSession) repo.markInitialPasswordRequired()
        nav.open(Routes.sportsyun(SportsyunPage.Password))
    }
    if (page != SportsyunPage.Password) {
        val required by repo.needsInitialPasswordChange.collectAsState()
        if (required) {
            SportsyunPasswordHelpDialog(onOpenPassword = openPassword, onDismiss = { nav.back() })
        }
    }
    when (page) {
        SportsyunPage.Current -> SportsyunCurrentScreen(
            repo, { nav.back() }, { openLogin(SportsyunPage.Current) }, openPassword,
        )
        SportsyunPage.History -> SportsyunHistoryScreen(
            repo, { nav.back() }, { openLogin(SportsyunPage.History) }, openPassword,
        )
        SportsyunPage.Prescription -> SportsyunPrescriptionScreen(
            repo, { nav.back() }, { openLogin(SportsyunPage.Prescription) }, openPassword,
        )
        SportsyunPage.Standards -> SportsyunStandardsScreen(
            repo, { nav.back() }, { openLogin(SportsyunPage.Standards) }, openPassword,
        )
        SportsyunPage.Password -> SportsyunPasswordScreen(
            repo = repo,
            onBack = { nav.back() },
            onRelogin = {
                repo.completePasswordChange()
                // 改密成功：替换为账号页重新登录，返回不再回到改密页。
                nav.replace(Routes.account("sportsyun"))
            },
        )
    }
}
