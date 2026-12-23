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
import com.sdmu.guanlitong.data.cx.CxNoticeEntity
import com.sdmu.guanlitong.data.cx.CxNoticeStore
import com.sdmu.guanlitong.data.cx.CxRepository
import com.sdmu.guanlitong.data.cx.signAccountKey
import com.sdmu.guanlitong.data.cx.CxSelfTestRepository
import com.sdmu.guanlitong.data.cx.cxMessage
import com.sdmu.guanlitong.data.cx.CxCredStore
import com.sdmu.guanlitong.data.cx.CxDocTaskStatus
import com.sdmu.guanlitong.data.express.ExpressLauncher
import com.sdmu.guanlitong.data.express.ExpressLinks
import com.sdmu.guanlitong.data.jwxt.JwxtAccess
import com.sdmu.guanlitong.data.jwxt.JwxtOrigin
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.jwxt.SessionRelogin
import com.sdmu.guanlitong.data.sportsyun.SportsyunRepository
import com.sdmu.guanlitong.data.zhs.ZhsCourseCache
import com.sdmu.guanlitong.data.zhs.ZhsCoursePage
import com.sdmu.guanlitong.data.zhs.ZhsExamItem
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.data.zhs.ZhsSessionStore
import com.sdmu.guanlitong.service.CxSignManualNotify
import com.sdmu.guanlitong.ui.account.AccountScreen
import com.sdmu.guanlitong.ui.express.ExpressPickupScreen
import com.sdmu.guanlitong.ui.express.ExpressPickupTab
import com.sdmu.guanlitong.ui.mine.AccountManagementScreen
import com.sdmu.guanlitong.ui.settings.DeepSeekLoginScreen
import com.sdmu.guanlitong.ui.settings.LlmEditorScreen
import com.sdmu.guanlitong.ui.settings.LlmSettingsScreen
import com.sdmu.guanlitong.ui.account.GrabLoginCard
import com.sdmu.guanlitong.ui.cx.CxColdStartLoading
import com.sdmu.guanlitong.ui.cx.CxCourseDetailScreen
import com.sdmu.guanlitong.ui.cx.CxCourseHomeScreen
import com.sdmu.guanlitong.ui.cx.CxCoursesScreen
import com.sdmu.guanlitong.ui.cx.CxGestureSignScreen
import com.sdmu.guanlitong.ui.cx.CxInboxDetailScreen
import com.sdmu.guanlitong.ui.cx.CxInboxScreen
import com.sdmu.guanlitong.ui.navigation.CxInboxDetailRequests
import com.sdmu.guanlitong.ui.cx.CxMaterialsScreen
import com.sdmu.guanlitong.ui.cx.CxSelfTestAnswerScreen
import com.sdmu.guanlitong.ui.cx.CxSelfTestCaptchaDialog
import com.sdmu.guanlitong.data.cx.CxSelfTestPreviewCache
import com.sdmu.guanlitong.ui.cx.CxSelfTestCreateScreen
import com.sdmu.guanlitong.ui.cx.CxSelfTestExportDetailScreen
import com.sdmu.guanlitong.ui.cx.CxSelfTestExportsScreen
import com.sdmu.guanlitong.ui.cx.CxSelfTestRequests
import com.sdmu.guanlitong.ui.cx.CxSelfTestScreen
import com.sdmu.guanlitong.ui.cx.CxSignScreen
import com.sdmu.guanlitong.ui.cx.CxSignSettingsScreen
import com.sdmu.guanlitong.ui.cx.CxStudyDetailScreen
import com.sdmu.guanlitong.ui.cx.CxWorkAnswerScreen
import com.sdmu.guanlitong.ui.dpxt.DpxtEvalScreen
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
import com.sdmu.guanlitong.ui.navigation.ZhsQaAnswerRequests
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
import com.sdmu.guanlitong.ui.zhs.ZhsChaptersScreen
import com.sdmu.guanlitong.ui.zhs.ZhsCourseHomeScreen
import com.sdmu.guanlitong.ui.zhs.ZhsCourseHomeworkScreen
import com.sdmu.guanlitong.ui.zhs.ZhsCoursesScreen
import com.sdmu.guanlitong.ui.zhs.ZhsExamAnswerScreen
import com.sdmu.guanlitong.ui.zhs.ZhsMeetProgressScreen
import com.sdmu.guanlitong.ui.zhs.ZhsMeetScreen
import com.sdmu.guanlitong.ui.zhs.ZhsExamProgressScreen
import com.sdmu.guanlitong.ui.zhs.ZhsQaAnswerScreen
import com.sdmu.guanlitong.ui.zhs.ZhsQaScreen
import com.sdmu.guanlitong.ui.zhs.ZhsReportScreen
import kotlinx.coroutines.launch

/** 页面共享的运行时上下文：仓库、教务访问、当前账号会话。 */
private class PageContext(val nav: PageNavigator) {
    val appContext get() = nav.context.applicationContext
    val repository get() = PageRepositoryHolder.get(appContext)
    val accounts get() = repository.accounts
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
        // 快递助手：直接拉起目标 App 的身份码页，不经过路由表，也不需要登录态。
        is FeatureAction.Express -> {
            val platform = ExpressLinks.byId(action.platformId)
            if (platform != null && ExpressLauncher.open(ctx, platform)) {
                opened()
            } else {
                Toast.makeText(
                    ctx,
                    "没有能打开「${platform?.name ?: "这个平台"}」的应用",
                    Toast.LENGTH_SHORT,
                ).show()
            }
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
    // 数据来源是可观察状态：切换后本页要立即重组，不能只读一次 .value。
    val jwxtSource by ctx.repository.settings.jwxtSource.collectAsState()
    AccountManagementScreen(
        accounts = accounts,
        jwxtSource = jwxtSource,
        onBack = { nav.back() },
        onOpenAccount = { service ->
            if (service.id == "express") {
                nav.open(Routes.EXPRESS_PICKUP)
            } else {
                nav.open(Routes.account(service.id))
            }
        },
    )
}

@Composable
fun ExpressPickupPage(tab: String?, nav: PageNavigator) {
    val initial = tab?.let { name ->
        ExpressPickupTab.entries.firstOrNull { it.name == name }
    } ?: ExpressPickupTab.Parcels
    ExpressPickupScreen(
        onBack = { nav.back() },
        initialTab = initial,
    )
}

@Composable
fun LlmSettingsPage(nav: PageNavigator) {
    LlmSettingsScreen(onBack = { nav.back() })
}

@Composable
fun LlmEditorPage(configId: String?, nav: PageNavigator) {
    LlmEditorScreen(configId = configId, onBack = { nav.back() })
}

@Composable
fun DeepSeekLoginPage(nav: PageNavigator) {
    DeepSeekLoginScreen(onBack = { nav.back() })
}

@Composable
fun RatingCenterPage(nav: PageNavigator) {
    com.sdmu.guanlitong.ui.rating.RatingCenterScreen(
        onBack = { nav.back() },
        onOpenMyRatings = { nav.open(Routes.ratingHistory()) },
        onOpenCourse = { courseKey -> nav.open(Routes.ratingCourse(courseKey)) },
    )
}

@Composable
fun RatingCoursePage(courseKey: String, nav: PageNavigator) {
    com.sdmu.guanlitong.ui.rating.RatingCourseDetailScreen(
        courseKey = courseKey,
        onBack = { nav.back() },
        onOpenMyRatings = { nav.open(Routes.ratingHistory()) },
    )
}

@Composable
fun RatingHistoryPage(nav: PageNavigator) {
    com.sdmu.guanlitong.ui.rating.RatingHistoryScreen(
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.accountManagement()) },
        onOpenPrivacy = { nav.open(Routes.ratingPrivacy()) },
    )
}

@Composable
fun RatingPrivacyPage(nav: PageNavigator) {
    com.sdmu.guanlitong.ui.rating.RatingPrivacyScreen(onBack = { nav.back() })
}

@Composable
fun AccountPage(serviceId: String, returnAfterLogin: String?, nav: PageNavigator) {
    val ctx = pageContext(nav)
    val accounts by ctx.accounts.accounts.collectAsState()
    // 数据来源与地址都改为可观察：切换来源/改地址后本页立即重组，不用退出重进。
    val jwxtSource by ctx.repository.settings.jwxtSource.collectAsState()
    val urls by ctx.repository.settings.urls.collectAsState()
    val service = ServiceCatalog.byId(serviceId) ?: return
    val serviceUrl = urls[service.id]?.takeIf { it.isNotBlank() } ?: service.defaultUrl
    val grabUrl = ServiceCatalog.byId("grab")
        ?.let { grab -> urls[grab.id]?.takeIf { it.isNotBlank() } ?: grab.defaultUrl }
        .orEmpty()
    AccountScreen(
        service = service,
        account = accounts[service.id] ?: Account(serviceId = service.id),
        serviceUrl = serviceUrl,
        store = ctx.accounts,
        onBack = { nav.back() },
        onOpenWeb = { nav.open(Routes.serviceWeb(service.id, handle = "")) },
        onOpenTimetable = if (service.id == "jwxt") {
            { nav.open(Routes.jwxt(JwxtPage.Timetable)) }
        } else null,
        jwxtSource = jwxtSource,
        onSelectJwxtSource = if (service.id == "jwxt") {
            { source: JwxtSource -> ctx.repository.settings.setJwxtSource(source) }
        } else null,
        grabAccount = accounts["grab"],
        grabUrl = grabUrl,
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

private fun sportsyunWebWrapper(user: String, pass: String): String {
    val password = java.net.URLEncoder.encode(pass, "UTF-8")
    val name = java.net.URLEncoder.encode(user, "UTF-8")
    return """
<!DOCTYPE html><html><head><meta charset="utf-8">
<style>html,body{margin:0;height:100%;background:#fff}
#menu{position:fixed;left:0;top:0;width:150px;border:0}
#main{position:fixed;left:150px;top:0;border:0}</style>
</head><body>
<iframe id="menu" name="menuFrame" src="/student/common/left1.jsp?userName=$name&amp;passwd=$password"></iframe>
<iframe id="main" name="mainframe" src="/student/queryHealthInfo.jsp"></iframe>
<script>
function hookMenu(){try{var d=document.getElementById('menu').contentDocument;if(!d||d.__hooked)return;d.__hooked=true;
d.querySelectorAll('a').forEach(function(a){a.target='mainframe';});
d.addEventListener('click',function(e){var a=e.target&&e.target.closest?e.target.closest('a'):null;if(!a)return;
var href=a.getAttribute('href')||'';if(!href||href.indexOf('javascript:')===0)return;
e.preventDefault();document.getElementById('main').src=a.href;},true);}catch(e){}}
var menu=document.getElementById('menu');menu.addEventListener('load',hookMenu);hookMenu();
function sizeFrames(){var h=window.innerHeight,w=window.innerWidth;
document.getElementById('menu').style.height=h+'px';
var c=document.getElementById('main');c.style.height=h+'px';c.style.width=(w-150)+'px';}
window.addEventListener('resize',sizeFrames);sizeFrames();
</script></body></html>
""".trimIndent()
}

@Composable
fun ServiceWebPage(serviceId: String, handle: String, returnAfterLogin: Boolean, nav: PageNavigator) {
    val ctx = pageContext(nav)
    val service = ServiceCatalog.byId(serviceId) ?: return
    ReleasePayloadOnDestroy(handle.ifBlank { serviceId }) {
        if (handle.isNotBlank()) WebRequests.remove(handle)
    }
    // 体测网页必须用站点自己的登录表单建立会话；原生 JSESSIONID 对网页登录页无效，
    // 带着它提交反而会被判为过期，所以这里不带 Cookie，并在加载前清掉旧会话。
    val sessionCookies = emptyMap<String, String>()
    // 体测网页只认站点自己的表单登录；保存过密码时直接提交登录表单。
    val sportsyunCredentials: Pair<String, String>? = remember(service.id) {
        if (service.id == "sportsyun") {
            runCatching {
                val account = ctx.accounts.accountOf("sportsyun")
                val user = account.username
                val pass = ctx.accounts.passwordOf("sportsyun")
                if (user.isBlank() || pass.isNullOrBlank()) null else user to pass
            }.getOrNull()
        } else {
            null
        }
    }
    val sportsyunLoginPost: com.sdmu.guanlitong.ui.web.WebLoginPost? = remember(sportsyunCredentials) {
        sportsyunCredentials?.let { (user, pass) ->
            com.sdmu.guanlitong.ui.web.WebLoginPost(
                url = com.sdmu.guanlitong.data.sportsyun.SPORTSYUN_BASE_URL + "student/studentFrame.jsp",
                fields = linkedMapOf(
                    "operType" to "911",
                    "loginflag" to "0",
                    "loginType" to "1",
                    "userName" to user,
                    "passwd" to pass,
                ),
            )
        }
    }
    val sportsyunPostLoginHtml = remember(sportsyunCredentials) {
        sportsyunCredentials?.let { (user, pass) -> sportsyunWebWrapper(user, pass) }
    }
    ServiceWebScreen(
        service = service,
        startUrl = WebRequests.peek(handle) ?: ctx.repository.urlFor(service),
        loginPost = sportsyunLoginPost,
        clearCookiesBeforeLoad = service.id == "sportsyun",
        whiteBackground = service.id == "sportsyun",
        postLoginHtml = sportsyunPostLoginHtml,
        onBack = { nav.back() },
        sessionCookies = sessionCookies,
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
fun ZhsExamProgressPage(nav: PageNavigator) {
    ZhsExamProgressScreen(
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
    // 教务助手地址也是可观察设置：改地址后本页立即用新地址，不用退出重进。
    val urls by ctx.repository.settings.urls.collectAsState()
    val grabUrl = ServiceCatalog.byId("grab")
        ?.let { grab -> urls[grab.id]?.takeIf { it.isNotBlank() } ?: grab.defaultUrl }
        .orEmpty()
    val jwxtAccount = accounts["jwxt"] ?: Account(serviceId = "jwxt")
    // 主动退出后保留用户名、loggedIn=false；从没登录过的账号用户名为空，两者要分开。
    val activeAccount = accounts[if (access.source == JwxtSource.Grab) "grab" else "jwxt"]
    val signedOut = activeAccount?.let { it.username.isNotBlank() && !it.loggedIn } == true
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
            signedOut = signedOut,
            onLoginSuccess = saveJwxtLogin,
            onGrabLogin = openGrabLogin,
            onOpenAccount = { nav.open(Routes.account("jwxt")) },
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
                    grabUrl = grabUrl,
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
        SdgyPage.Dpxt -> DpxtEvalScreen(
            onBack = { nav.back() },
            onOpenAccount = { nav.open(Routes.account("sdgy")) },
            onOpenBrowser = { url ->
                // 复用山管内置网页页：换票地址作为目标，WebView 自带 webAuth 免登；expand 强制撑开题目容器。
                nav.open(
                    Routes.web(
                        title = "督评评教",
                        appId = "dpxt",
                        lx = "4",
                        handle = WebRequests.put(url),
                        expand = true,
                    ),
                )
            },
        )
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
fun WebPage(
    title: String,
    appId: String,
    lx: String,
    handle: String,
    nav: PageNavigator,
    expand: Boolean = false,
) {
    val url = WebRequests.peek(handle)
    if (url.isNullOrBlank()) {
        // 句柄丢失：不能拿空 URL 调 webAuth/springboard，回来源。
        LaunchedEffect(handle) { nav.back() }
        return
    }
    ReleasePayloadOnDestroy(handle) { WebRequests.remove(handle) }
    SdgyWebScreen(
        title = title,
        appId = appId,
        url = url,
        lx = lx,
        onBack = { nav.back() },
        forceExpand = expand,
    )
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
    // 收件箱详情改为独立 Activity：整条通知只进内存句柄，路由只带一次性 key。
    val openInboxDetail = { notice: CxNoticeEntity, courseName: String, activeName: String ->
        val handle = CxInboxDetailRequests.put(
            CxInboxDetailRequests.Payload(notice, courseName, activeName),
        )
        nav.open(Routes.cxInboxDetail(handle))
    }
    when (page) {
        CxPage.Courses, CxPage.CourseDetail, CxPage.Materials, CxPage.SelfTest ->
            CxCoursesScreen(
            onBack = { nav.back() },
            onOpenAccount = { nav.open(Routes.account("cx")) },
            onOpenCourse = openCourse,
            onOpenStudy = { nav.open(Routes.CX_STUDY) },
        )
        CxPage.Sign -> CxSignScreen(
            onBack = { nav.back() },
            onOpenAccount = { nav.open(Routes.account("cx")) },
            onOpenSettings = { nav.open(Routes.cx(CxPage.SignSettings)) },
            onOpenCourse = openCourse,
            onOpenNotice = openInboxDetail,
            onOpenGesture = { activeId, courseId, classId, courseName, activeName ->
                val handle = GestureSignRequests.put(courseName, activeName)
                nav.open(Routes.cxGesture(activeId, courseId, classId, handle))
            },
        )
        CxPage.SignSettings -> CxSignSettingsScreen(onBack = { nav.back() })
        CxPage.Inbox -> CxInboxScreen(
            onBack = { nav.back() },
            onOpenAccount = { nav.open(Routes.account("cx")) },
            onOpenNotice = openInboxDetail,
            onOpenGesture = { activeId, courseId, classId, courseName, activeName ->
                val handle = GestureSignRequests.put(courseName, activeName)
                nav.open(Routes.cxGesture(activeId, courseId, classId, handle))
            },
        )
    }
}

/** 收件箱详情独立页：优先从本地库按 id 取最新通知，签到页临时通知用快照兜底。 */
@Composable
fun CxInboxDetailPage(handle: String, nav: PageNavigator) {
    val payload = CxInboxDetailRequests.peek(handle)
    if (payload == null) {
        LaunchedEffect(handle) { nav.replace(Routes.cx(CxPage.Inbox)) }
        return
    }
    ReleasePayloadOnDestroy(handle) { CxInboxDetailRequests.remove(handle) }
    val context = LocalContext.current
    val session = remember(context) { CxCredStore(context.applicationContext).session }
    val accountKey = remember(session) { session?.let(::signAccountKey).orEmpty() }
    val notice = remember(payload, accountKey) {
        val stored = if (accountKey.isBlank()) {
            emptyList()
        } else {
            CxNoticeStore(context.applicationContext).notices(accountKey)
        }
        stored.firstOrNull { it.id == payload.snapshot.id } ?: payload.snapshot
    }
    CxInboxDetailScreen(
        notice = notice,
        courseName = payload.courseName,
        activeName = payload.activeName,
        onBack = {
            // 详情里可能刚手动签到：通知父列表回来重扫一次。
            CxInboxDetailRequests.notifyParentChanged()
            nav.back()
        },
        onOpenWork = { url, title -> nav.open(Routes.cxWork(WorkRequests.put(url, title))) },
        onOpenGesture = { activeId, courseId, classId, courseName, activeName ->
            val gestureHandle = GestureSignRequests.put(courseName, activeName)
            nav.open(Routes.cxGesture(activeId, courseId, classId, gestureHandle))
        },
    )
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
                CxPage.SelfTest -> nav.open(Routes.cxCourseSelfTest(courseId, clazzId))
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

@Composable
fun CxCourseSelfTestPage(courseId: String, clazzId: String, nav: PageNavigator) {
    val course = CxCourseIndex.peek(pageContext(nav).cxSession, courseId, clazzId)
    if (course == null) {
        LaunchedEffect(courseId, clazzId) { nav.replace(Routes.cx(CxPage.Courses)) }
        return
    }
    CxSelfTestScreen(
        course = course,
        onBack = { nav.back() },
        onCreate = { nav.open(Routes.cxSelfTestCreate(courseId, clazzId)) },
        onCaptcha = { url, cpi, examId, answerId ->
            val key = CxSelfTestRequests.putCaptcha(
                CxSelfTestRequests.Captcha(url, course, cpi, examId, answerId),
            )
            nav.open(Routes.cxSelfTestCaptcha(key))
        },
        onAnswer = { page, entryUrl, cpi, examId, answerId ->
            val key = CxSelfTestRequests.putAnswer(
                CxSelfTestRequests.Answer(course, page, entryUrl, cpi, examId, answerId),
            )
            nav.open(Routes.cxSelfTestAnswer(key))
        },
        onOpenExports = { nav.open(Routes.cxSelfTestExports()) },
    )
}

@Composable
fun CxSelfTestExportsPage(nav: PageNavigator) {
    CxSelfTestExportsScreen(
        onBack = { nav.back() },
        onOpen = { id -> nav.open(Routes.cxSelfTestExport(id)) },
    )
}

@Composable
fun CxSelfTestExportPage(exportId: String, nav: PageNavigator) {
    CxSelfTestExportDetailScreen(exportId = exportId, onBack = { nav.back() })
}

@Composable
fun CxSelfTestCreatePage(courseId: String, clazzId: String, nav: PageNavigator) {
    val course = CxCourseIndex.peek(pageContext(nav).cxSession, courseId, clazzId)
    if (course == null) {
        LaunchedEffect(courseId, clazzId) { nav.replace(Routes.cx(CxPage.Courses)) }
        return
    }
    val context = LocalContext.current
    val repository = remember(context) {
        CxSelfTestRepository(CxRepository(context.applicationContext))
    }
    var cpi by remember(courseId, clazzId) { mutableStateOf("") }
    LaunchedEffect(courseId, clazzId) {
        runCatching { repository.cpi(course) }
            .onSuccess { cpi = it }
            .onFailure { Toast.makeText(context, it.cxMessage(), Toast.LENGTH_SHORT).show() }
    }
    if (cpi.isBlank()) {
        CxColdStartLoading(text = "正在准备自测参数")
        return
    }
    CxSelfTestCreateScreen(
        course = course,
        cpi = cpi,
        onBack = {
            CxSelfTestRequests.bump()
            nav.back()
        },
        onCreated = {
            CxSelfTestRequests.bump()
            nav.back()
        },
    )
}

@Composable
fun CxSelfTestCaptchaPage(key: String, nav: PageNavigator) {
    val request = remember(key) { CxSelfTestRequests.captcha(key) }
    if (request == null) {
        LaunchedEffect(key) { nav.back() }
        return
    }
    val context = LocalContext.current
    val repository = remember(context) {
        CxSelfTestRepository(CxRepository(context.applicationContext))
    }
    val scope = rememberCoroutineScope()
    var session by remember(key) { mutableStateOf<com.sdmu.guanlitong.data.cx.CxSession?>(null) }
    var starting by remember(key) { mutableStateOf(false) }

    LaunchedEffect(key) {
        runCatching { repository.sessionSnapshot() }
            .onSuccess { session = it }
            .onFailure {
                Toast.makeText(context, it.cxMessage(), Toast.LENGTH_SHORT).show()
                nav.back()
            }
    }

    val current = session
    if (current == null) {
        CxColdStartLoading(text = "正在准备安全验证")
        return
    }
    CxSelfTestCaptchaDialog(
        url = request.url,
        session = current,
        onDismiss = { nav.back() },
        onValidate = { /* token 只用于让 WebView 继续进入答题页，原生层不再自己拼 enc */ },
        onPreviewUrl = { previewUrl ->
            if (!starting) {
                starting = true
                scope.launch {
                    try {
                        val page = repository.previewFromUrl(previewUrl)
                        CxSelfTestPreviewCache(context).save(
                            request.course.courseId,
                            request.course.clazzId,
                            request.examId,
                            previewUrl,
                        )
                        val answerKey = CxSelfTestRequests.putAnswer(
                            CxSelfTestRequests.Answer(
                                request.course,
                                page,
                                request.url,
                                request.cpi,
                                request.examId,
                                request.answerId,
                            ),
                        )
                        nav.replace(Routes.cxSelfTestAnswer(answerKey))
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Toast.makeText(context, e.cxMessage(), Toast.LENGTH_LONG).show()
                        nav.back()
                    } finally {
                        starting = false
                    }
                }
            }
        },
    )
}

@Composable
fun CxSelfTestAnswerPage(key: String, nav: PageNavigator) {
    val request = remember(key) { CxSelfTestRequests.answer(key) }
    if (request == null) {
        LaunchedEffect(key) { nav.back() }
        return
    }
    val context = LocalContext.current
    CxSelfTestAnswerScreen(
        course = request.course,
        page = request.page,
        onBack = { nav.back() },
        onFinished = {
            CxSelfTestRequests.bump()
            nav.back()
        },
        onRefresh = {
            if (request.entryUrl.isBlank()) {
                Toast.makeText(context, "缺少进入链接，无法刷新", Toast.LENGTH_SHORT).show()
            } else {
                val captchaKey = CxSelfTestRequests.putCaptcha(
                    CxSelfTestRequests.Captcha(
                        request.entryUrl,
                        request.course,
                        request.cpi,
                        request.examId,
                        request.answerId,
                    ),
                )
                nav.replace(Routes.cxSelfTestCaptcha(captchaKey))
            }
        },
    )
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

/**
 * 知到课程入口：先落到课程功能页，再按模块进入独立原生页。
 *
 * 课程直接从「我的课程」写入的缓存取，不重新请求；取不到就回课程列表。
 */
@Composable
fun ZhsCourseHomePage(courseId: Long, recruitId: Long, nav: PageNavigator) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhs(ZhsPage.Courses)) }
        return
    }
    ZhsCourseHomeScreen(
        course = course,
        onBack = { nav.back() },
        onOpenModule = { page ->
            when (page) {
                ZhsCoursePage.Chapters -> nav.open(Routes.zhsCourseChapters(courseId, recruitId))
                ZhsCoursePage.Homework -> nav.open(Routes.zhsCourseHomework(courseId, recruitId))
                ZhsCoursePage.Meet -> nav.open(Routes.zhsCourseMeet(courseId, recruitId))
                ZhsCoursePage.Report -> nav.open(Routes.zhsCourseReport(courseId, recruitId))
                ZhsCoursePage.Qa -> nav.open(Routes.zhsCourseQa(courseId, recruitId))
            }
        },
    )
}

@Composable
fun ZhsCourseChaptersPage(courseId: Long, recruitId: Long, nav: PageNavigator) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhs(ZhsPage.Courses)) }
        return
    }
    ZhsChaptersScreen(
        course = course,
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account(ZhsRepository.SERVICE_ID)) },
        onOpenProgress = { nav.open(Routes.ZHS_STUDY) },
    )
}

/**
 * 知到「作业考试」：单元测试列表 → 手动作答 / 一键刷分。
 *
 * 课程对象仍从「我的课程」缓存取，取不到回课程列表；作答页只带卷子的两个稳定 ID。
 */
@Composable
fun ZhsCourseHomeworkPage(courseId: Long, recruitId: Long, nav: PageNavigator) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhs(ZhsPage.Courses)) }
        return
    }
    ZhsCourseHomeworkScreen(
        course = course,
        onBack = { nav.back() },
        onOpenAnswer = { item ->
            nav.open(
                Routes.zhsCourseHomeworkAnswer(
                    courseId = courseId,
                    recruitId = recruitId,
                    stuExamId = item.id,
                    examId = item.examId,
                    title = item.title,
                    chapter = item.chapter,
                ),
            )
        },
        onOpenAccount = { nav.open(Routes.account(ZhsRepository.SERVICE_ID)) },
        onOpenProgress = { nav.open(Routes.zhsExamProgress()) },
    )
}

@Composable
fun ZhsMeetProgressPage(nav: PageNavigator) {
    ZhsMeetProgressScreen(onBack = { nav.back() })
}

@Composable
fun ZhsCourseMeetPage(courseId: Long, recruitId: Long, nav: PageNavigator) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhs(ZhsPage.Courses)) }
        return
    }
    ZhsMeetScreen(course = course, onBack = { nav.back() })
}

@Composable
fun ZhsExamAnswerPage(
    courseId: Long,
    recruitId: Long,
    stuExamId: String,
    examId: String,
    title: String,
    chapter: String,
    nav: PageNavigator,
) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhs(ZhsPage.Courses)) }
        return
    }
    ZhsExamAnswerScreen(
        course = course,
        item = ZhsExamItem(
            id = stuExamId,
            examId = examId,
            title = title.ifBlank { "单元测试" },
            chapter = chapter,
            score = null,
            state = ZhsExamItem.STATE_IN_PROGRESS,
            backNum = 0,
            totalScore = null,
        ),
        onBack = { nav.back() },
    )
}

@Composable
fun ZhsCourseReportPage(courseId: Long, recruitId: Long, nav: PageNavigator) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhs(ZhsPage.Courses)) }
        return
    }
    ZhsReportScreen(
        course = course,
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account(ZhsRepository.SERVICE_ID)) },
    )
}

@Composable
fun ZhsCourseQaPage(courseId: Long, recruitId: Long, nav: PageNavigator) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhs(ZhsPage.Courses)) }
        return
    }
    ZhsQaScreen(
        course = course,
        onBack = { nav.back() },
        onOpenAccount = { nav.open(Routes.account(ZhsRepository.SERVICE_ID)) },
        onOpenQuestion = { question ->
            // 问题正文走内存句柄，路由只带稳定 ID。
            ZhsQaAnswerRequests.put(question)
            nav.open(Routes.zhsCourseQaAnswer(courseId, recruitId, question.id))
        },
    )
}

/**
 * 知到问答回答详情：独立二级页，返回交给系统栈。
 *
 * 问题正文由回答接口带回（[com.sdmu.guanlitong.data.zhs.ZhsAnswerPage.questionContent]），
 * 路由只需要课程与问题的稳定 ID；课程对象仍从缓存恢复，取不到回问题列表。
 */
@Composable
fun ZhsCourseQaAnswerPage(
    courseId: Long,
    recruitId: Long,
    questionId: String,
    nav: PageNavigator,
) {
    val course = ZhsCourseCache.peek(pageContext(nav).zhsAccount, courseId, recruitId)
    if (course == null) {
        LaunchedEffect(courseId, recruitId) { nav.replace(Routes.zhsCourseQa(courseId, recruitId)) }
        return
    }
    val questionHint = ZhsQaAnswerRequests.peek(questionId)
    ZhsQaAnswerScreen(
        course = course,
        questionId = questionId,
        questionHint = questionHint,
        onBack = { nav.back() },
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
    val openWeb = { nav.open(Routes.serviceWeb("sportsyun", handle = "")) }
    when (page) {
        SportsyunPage.Current -> SportsyunCurrentScreen(
            repo, { nav.back() }, { openLogin(SportsyunPage.Current) }, openPassword,
            onOpenWeb = openWeb,
        )
        SportsyunPage.History -> SportsyunHistoryScreen(
            repo, { nav.back() }, { openLogin(SportsyunPage.History) }, openPassword,
            onOpenWeb = openWeb,
        )
        SportsyunPage.Prescription -> SportsyunPrescriptionScreen(
            repo, { nav.back() }, { openLogin(SportsyunPage.Prescription) }, openPassword,
            onOpenWeb = openWeb,
        )
        SportsyunPage.Standards -> SportsyunStandardsScreen(
            repo, { nav.back() }, { openLogin(SportsyunPage.Standards) }, openPassword,
            onOpenWeb = openWeb,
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
