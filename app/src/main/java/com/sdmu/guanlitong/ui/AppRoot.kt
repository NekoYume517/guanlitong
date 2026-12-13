package com.sdmu.guanlitong.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.BuildConfig
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.AccountDefaults
import com.sdmu.guanlitong.data.AppRepository
import com.sdmu.guanlitong.data.CookieUtils
import com.sdmu.guanlitong.data.CxPage
import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.JwxtPage
import com.sdmu.guanlitong.data.OnboardingPrefs
import com.sdmu.guanlitong.data.PuPage
import com.sdmu.guanlitong.data.SdgyPage
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.data.SportsyunPage
import com.sdmu.guanlitong.data.ZhsPage
import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxCourseIndex
import com.sdmu.guanlitong.data.cx.CxCredStore
import com.sdmu.guanlitong.data.cx.CxProgressStore
import com.sdmu.guanlitong.data.cx.CxRepository
import com.sdmu.guanlitong.data.cx.CxSignStore
import com.sdmu.guanlitong.data.express.ExpressLauncher
import com.sdmu.guanlitong.data.express.ExpressLinks
import com.sdmu.guanlitong.data.jwxt.JwxtAccess
import com.sdmu.guanlitong.data.jwxt.JwxtCache
import com.sdmu.guanlitong.data.jwxt.JwxtOrigin
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.jwxt.JwxtTeachingPlanCache
import com.sdmu.guanlitong.data.jwxt.SessionRelogin
import com.sdmu.guanlitong.data.pu.PuCredStore
import com.sdmu.guanlitong.data.rating.RatingCourseTarget
import com.sdmu.guanlitong.data.rating.RatingIdlePrompt
import com.sdmu.guanlitong.data.sdgy.SdgySessionStore
import com.sdmu.guanlitong.data.sportsyun.SportsyunRepository
import com.sdmu.guanlitong.data.update.UpdateCheckError
import com.sdmu.guanlitong.data.update.UpdateCheckResult
import com.sdmu.guanlitong.data.update.UpdateClient
import com.sdmu.guanlitong.data.update.UpdateInfo
import com.sdmu.guanlitong.data.update.UpdatePrefs
import com.sdmu.guanlitong.data.zhs.ZhsAuthCenter
import com.sdmu.guanlitong.data.zhs.ZhsCourseCache
import com.sdmu.guanlitong.data.zhs.ZhsProgressStore
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.data.zhs.ZhsSessionStore
import com.sdmu.guanlitong.data.zhs.ZhsStoredAccountProvider
import com.sdmu.guanlitong.service.CxKeepAlive
import com.sdmu.guanlitong.service.CxSignManualNotify
import com.sdmu.guanlitong.service.CxTaskService
import com.sdmu.guanlitong.ui.account.AccountScreen
import com.sdmu.guanlitong.ui.account.GrabLoginCard
import com.sdmu.guanlitong.ui.components.BrushBallHost
import com.sdmu.guanlitong.ui.components.BrushBallOpenGuard
import com.sdmu.guanlitong.ui.components.brushTaskRoute
import com.sdmu.guanlitong.ui.cx.CxKeepAliveGuideDialog
import com.sdmu.guanlitong.ui.features.FeaturesScreen
import com.sdmu.guanlitong.ui.mine.MineScreen
import com.sdmu.guanlitong.ui.navigation.GestureSignRequests
import com.sdmu.guanlitong.ui.navigation.RootTabHost
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.navigation.WebRequests
import com.sdmu.guanlitong.ui.page.PageActivity
import com.sdmu.guanlitong.ui.overview.OverviewScreen
import com.sdmu.guanlitong.ui.rating.RatingIdleCard
import com.sdmu.guanlitong.ui.rating.RatingSheet
import com.sdmu.guanlitong.ui.update.UpdateDialog
import com.sdmu.guanlitong.ui.update.UpdateState
import com.sdmu.guanlitong.ui.update.shouldPromptAutoUpdate
import com.sdmu.guanlitong.ui.update.updateCheckFailureMessage
import com.sdmu.guanlitong.ui.zhs.ZhsReloginDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 主界面保留三个同级 Tab，其余全屏页面进入系统 Activity 栈。
 *
 * - 根 Tab 保存选中状态和页面状态，切换只做同级淡入淡出；
 * - 账号、引导、网页和全屏列表/详情各用独立 PageActivity 实例；
 * - 敏感参数（会话 URL、作业入口、教室上下文）走内存暂存，路由只带稳定 ID/句柄。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppRoot(repository: AppRepository) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val accounts by repository.accounts.accounts.collectAsState()

    val startWithGuide = remember {
        OnboardingPrefs.shouldShow(context) && accounts.values.none { it.loggedIn }
    }

    val jwxtSource by repository.settings.jwxtSource.collectAsState()
        val jwxtService = ServiceCatalog.byId("jwxt")!!
    val grabService = ServiceCatalog.byId("grab")
    val jwxtServiceUrl = remember(jwxtService) { repository.urlFor(jwxtService) }
    val grabUrl = remember(grabService) {
        grabService?.let { repository.urlFor(it) }.orEmpty()
    }
    val sessionRelogin = remember { SessionRelogin(repository.accounts) }
    val access = remember(jwxtSource, jwxtServiceUrl, grabUrl) {
        JwxtAccess(jwxtSource, jwxtServiceUrl, grabUrl) {
            sessionRelogin.relogin(jwxtSource, jwxtServiceUrl, grabUrl)
        }
    }
    val jwxtBaseUrl = access.origin

    // 学习通/知到课程名片按「当前登录账号」在内存里恢复：换账号即失效。
    val cxSession = remember(accounts["cx"]?.username, accounts["cx"]?.loggedIn) {
        CxCredStore(appContext).session
    }
    val zhsAccount = remember(accounts[ZhsRepository.SERVICE_ID]?.username) {
        ZhsSessionStore(appContext).account
    }
    // 账号被登出（账号页/重登/退出全部）时，进程内课程名片立即失效，下一路由回落到列表。
    val cxLoggedIn = accounts["cx"]?.loggedIn == true && cxSession != null
    LaunchedEffect(cxLoggedIn) {
        if (!cxLoggedIn) {
            CxCourseIndex.clear()
            CxProgressStore.clear(appContext)
        }
    }
    LaunchedEffect(zhsAccount) {
        if (zhsAccount.isNullOrBlank()) {
            ZhsCourseCache.clear()
            ZhsProgressStore.clear(appContext)
        }
    }

    // 根 Tab 状态保存在根组合中，配置变化后同一页立即恢复，不再等待 NavController 首帧。
    var currentPattern by rememberSaveable { mutableStateOf(Routes.OVERVIEW) }
    fun selectRoot(route: String) {
        if (route !in Routes.roots) return
        if (currentPattern == route) return
        currentPattern = route
    }
    val isRootPage = currentPattern in Routes.roots

    // 引导不遮根底栏，与旧实现一致：引导本身没有底栏。
    val showBottomBar = isRootPage
    var rootBottomBarHeightPx by remember { mutableIntStateOf(0) }

    // ── 评价提示 ─────────────────────────────────────────────
    // 冷启动后立即取当天最近的一节课提示一次（轻提醒，不拦截操作）。
    // 从后台切回、旋转、进入二级页都不重复检查；同一天同一节课忽略过也不会再弹。
    val foregroundForRating = isForegroundActivity()
    var idleRatingTarget by remember { mutableStateOf<RatingCourseTarget?>(null) }
    var ratingSheetTarget by remember { mutableStateOf<RatingCourseTarget?>(null) }

    LaunchedEffect(foregroundForRating) {
        // 首帧可能还没 resume（owner 为空），等它成为前台的那次重组再检查。
        if (RatingIdleLaunch.checked) return@LaunchedEffect
        if (!foregroundForRating || ratingSheetTarget != null) return@LaunchedEffect
        RatingIdleLaunch.checked = true
        val next = withContext(Dispatchers.IO) {
            runCatching { RatingIdlePrompt.pick(context) }.getOrNull()
        }
        if (next != null) idleRatingTarget = next
    }
    // 根 Tab 的 edge-to-edge 顶部安全区：状态栏 + 横向 displayCutout。
    // 二级页（教务/山管/账号/网页/详情）用自己的 Scaffold 处理状态栏，不再额外加；
    // 引导页已自行 statusBarsPadding。这里只作用于三个根 Tab。
    val rootTopPadding = WindowInsets.statusBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    // 从「课表未登录」打开网页时，登录成功要回原生课表；从账号页打开则留在网页。
    // 功能页选中服务与搜索词提权到 NavHost 外，保证跨目的地恢复一致。
    var featureServiceId by rememberSaveable {
        mutableStateOf(ServiceCatalog.featureServices.first().id)
    }
    var featureQuery by rememberSaveable { mutableStateOf("") }
    // 功能页各服务面板与搜索结果滚动位置：跨 Tab 切换仍保留。
    val featureScrollStates = remember { mutableMapOf<String, androidx.compose.foundation.ScrollState>() }
    val featureSearchScrollState = remember { androidx.compose.foundation.ScrollState(0) }
    val featureSdgyListState = remember { androidx.compose.foundation.lazy.LazyListState() }

    // ── 应用内更新 ────────────────────────────────────────────
    val currentVersion = BuildConfig.VERSION_NAME
    val updateScope = rememberCoroutineScope()
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var checkJob by remember { mutableStateOf<Job?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    // 请求序号：旧请求完成后不再写回状态，避免关闭弹窗后又被旧结果弹出来。
    var checkGeneration by remember { mutableIntStateOf(0) }
    var downloadGeneration by remember { mutableIntStateOf(0) }
    var dismissedVersion by remember { mutableStateOf<String?>(null) }
    // 用户本次进程内主动关过一次更新弹窗后，自动检查不再打扰。
    var autoUpdateSuppressed by remember { mutableStateOf(false) }
    var keepAliveGuideVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        ZhsAuthCenter.bindProvider(ZhsStoredAccountProvider(appContext))
    }

    fun checkForUpdate(showUpToDate: Boolean, auto: Boolean = false) {
        if (updateState is UpdateState.Downloading) return
        // 自动检查不抢用户正在进行的检查，也不覆盖已经弹出的结果。
        if (auto && updateState != UpdateState.Idle) return
        checkJob?.cancel()
        val generation = ++checkGeneration
        if (!auto || updateState is UpdateState.Idle) {
            updateState = UpdateState.Checking
        }
        checkJob = updateScope.launch {
            // 手动检查超过 8 秒仍无结果时先给超时反馈；旧请求返回后按序号丢弃。
            val watchdog = if (auto) null else launch {
                delay(8_000)
                if (generation == checkGeneration && updateState is UpdateState.Checking) {
                    checkGeneration++
                    updateState = UpdateState.Failed(
                        updateCheckFailureMessage(UpdateCheckError.TIMEOUT),
                        kind = UpdateCheckError.TIMEOUT,
                    )
                }
            }
            val result = UpdateClient.fetchLatest()
            watchdog?.cancel()
            if (generation != checkGeneration) return@launch
            UpdatePrefs.markChecked(context)
            updateState = when (result) {
                is UpdateCheckResult.Failure -> if (auto) {
                    UpdateState.Idle
                } else {
                    UpdateState.Failed(updateCheckFailureMessage(result.kind), kind = result.kind)
                }
                is UpdateCheckResult.Success -> {
                    val info = result.info
                    when {
                        info == null -> if (auto) {
                            UpdateState.Idle
                        } else {
                            UpdateState.Failed(
                                updateCheckFailureMessage(UpdateCheckError.NO_RELEASE),
                                kind = UpdateCheckError.NO_RELEASE,
                            )
                        }
                        UpdateClient.isNewer(info.version, currentVersion) -> {
                            if (auto &&
                                (autoUpdateSuppressed || !shouldPromptAutoUpdate(info.version, dismissedVersion))
                            ) {
                                UpdateState.Idle
                            } else {
                                UpdateState.Available(info)
                            }
                        }
                        showUpToDate -> UpdateState.UpToDate
                        else -> UpdateState.Idle
                    }
                }
            }
        }
    }

    fun downloadUpdate(info: UpdateInfo) {
        downloadJob?.cancel()
        val generation = ++downloadGeneration
        updateState = UpdateState.Downloading(info, 0, info.apkSize)
        var lastPercent = -1
        downloadJob = updateScope.launch {
            try {
                val apk = UpdateClient.download(context, info) { downloaded, total ->
                    // 用户取消后旧下载的回调不得再把进度写回界面。
                    if (generation != downloadGeneration) return@download
                    val percent = if (total > 0) ((downloaded * 100) / total).toInt() else 0
                    if (percent != lastPercent) {
                        lastPercent = percent
                        updateState = UpdateState.Downloading(info, downloaded, total)
                    }
                }
                if (generation != downloadGeneration) return@launch
                val needsPermission = !UpdateClient.canInstall(context)
                updateState = UpdateState.Ready(info, apk, needsPermission)
                if (!needsPermission) UpdateClient.install(context, apk)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                if (generation != downloadGeneration) return@launch
                updateState = UpdateState.Failed(
                    "下载失败，请检查网络后重试",
                    downloadFailure = true,
                    kind = UpdateCheckError.NETWORK,
                )
            }
        }
    }

    fun installUpdate() {
        val ready = updateState as? UpdateState.Ready ?: return
        if (UpdateClient.canInstall(context)) {
            UpdateClient.install(context, ready.apk)
            updateState = UpdateState.Idle
        } else {
            UpdateClient.openInstallPermissionSettings(context)
        }
    }

    LaunchedEffect(Unit) {
        if (!UpdatePrefs.shouldAutoCheck(context)) return@LaunchedEffect
        delay(1200)
        // 自动检查只更新行内状态；失败静默，是否弹窗由 checkForUpdate 内部策略决定。
        checkForUpdate(showUpToDate = false, auto = true)
    }

    LaunchedEffect(jwxtSource, jwxtServiceUrl, grabUrl) {
        sessionRelogin.ensure(jwxtSource, jwxtServiceUrl, grabUrl)
    }

    // 首启：引导是独立 Activity，完成/跳过即 finish，回到主 Activity 的概览。
    LaunchedEffect(Unit) {
        if (startWithGuide) PageActivity.start(context, Routes.ONBOARDING)
    }

    // ── 导航原语 ──────────────────────────────────────────────
    /**
     * 全屏页面交给系统 task/Activity 栈：每次打开一个 PageActivity 实例，
     * 返回手势与窗口动画由 Android 自己绘制。
     * 同一深链路由的重复交付（连续点同一条通知）在极短时间内只开一次，
     * 正常从功能页反复进入同一页面不受限制。
     * 引导同样是独立 Activity；NavHost 只承载三根 Tab。
     */
    var lastOpenedRoute: String? = null
    var lastOpenedAt = 0L
    fun goForward(route: String) {
        val now = android.os.SystemClock.uptimeMillis()
        if (route == lastOpenedRoute && now - lastOpenedAt < 600L) return
        lastOpenedRoute = route
        lastOpenedAt = now
        // 插件页由宿主预声明的 PluginPageActivity/PluginWebActivity 承载，
        // 每个页面仍是独立 Activity，系统返回栈自然逐层退。
        if (com.sdmu.guanlitong.plugin.PluginNavigator.open(context, route)) return
        PageActivity.start(context, route)
    }

    fun openAccount(serviceId: String) = goForward(Routes.account(serviceId))

    fun openCxCourse(course: CxCourse) {
        // 名片只存内存并绑定当前账号；路由只带 courseId/clazzId。
        CxCourseIndex.save(cxSession, listOf(course))
        goForward(Routes.cxCourseHome(course.courseId, course.clazzId))
    }

    fun openCxGesture(
        activeId: String,
        courseId: String,
        classId: String,
        courseName: String,
        activeName: String,
    ) {
        val handle = GestureSignRequests.put(courseName, activeName)
        goForward(Routes.cxGesture(activeId, courseId, classId, handle))
    }

    fun openFeature(feature: ServiceFeature) {
        // 一次入口调用只在真正发起导航或外部跳转时记一次，内部二级页面不重复计数。
        fun opened() = repository.recentFeatures.record(feature.id)
        when (val action = feature.action) {
            is FeatureAction.SdgyApp -> {
                val web = action.action
                when {
                    web.opensExternalApp -> runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web.url)))
                    }.onSuccess { opened() }.onFailure {
                        Toast.makeText(context, "没有能打开「${web.title}」的应用", Toast.LENGTH_SHORT).show()
                    }
                    web.isAppInternal ->
                        Toast.makeText(context, "这个功能暂时不能在管院通里打开", Toast.LENGTH_SHORT).show()
                    accounts["sdgy"]?.loggedIn != true -> openAccount("sdgy")
                    else -> {
                        opened()
                        goForward(Routes.web(web.title, web.appId, web.lx, WebRequests.put(web.url)))
                    }
                }
            }

            is FeatureAction.External -> {
                val packageName = ServiceCatalog.byId(action.serviceId)?.externalPackage
                val intent = packageName?.let { context.packageManager.getLaunchIntentForPackage(it) }
                if (intent != null) {
                    context.startActivity(intent)
                    opened()
                } else {
                    opened()
                    goForward(Routes.serviceWeb(action.serviceId, handle = ""))
                }
            }

            is FeatureAction.Web -> {
                opened()
                val handle = action.url?.takeIf { it.isNotBlank() }?.let { WebRequests.put(it) }.orEmpty()
                goForward(Routes.serviceWeb(action.serviceId, handle))
            }

            // 快递助手：直接拉起目标 App 的身份码页，不经过路由表，也不需要登录态。
            is FeatureAction.Express -> {
                val platform = ExpressLinks.byId(action.platformId)
                if (platform != null && ExpressLauncher.open(context, platform)) {
                    opened()
                } else {
                    Toast.makeText(
                        context,
                        "没有能打开「${platform?.name ?: "这个平台"}」的应用",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }

            else -> {
                val route = Routes.routeOf(action) ?: return
                opened()
                goForward(route)
            }
        }
    }

    // 通知 / 冷启动深链：MainActivity 只在真正新交付的 Intent 时写 pending，这里消费一次就置空。
    // 长生命周期 collector 通过 rememberUpdatedState 读最新的账号/来源/导航闭包，
    // 热启动深链不会用首轮组合的旧状态，「最近使用」也恰好记一次。
    val handleCxDeepLink by rememberUpdatedState(newValue = { route: CxRoute ->
        when (route) {
            CxRoute.Inbox -> goForward(Routes.cx(CxPage.Inbox))
            CxRoute.Sign -> goForward(Routes.cx(CxPage.Sign))
            is CxRoute.Gesture -> openCxGesture(
                route.activeId,
                route.courseId,
                route.classId,
                route.courseName,
                route.activeName,
            )
        }
    })
    val handleFeatureDeepLink by rememberUpdatedState(newValue = { featureId: String ->
        FeatureCatalog.byId(featureId)?.let { openFeature(it) }
    })
    val handleZhsDeepLink by rememberUpdatedState(newValue = { goForward(Routes.ZHS_STUDY) })

    LaunchedEffect(Unit) {
        CxDeepLink.pending.collect { route ->
            if (route == null) return@collect
            CxDeepLink.pending.value = null
            handleCxDeepLink(route)
        }
    }

    LaunchedEffect(Unit) {
        FeatureDeepLink.pending.collect { featureId ->
            if (featureId == null) return@collect
            FeatureDeepLink.pending.value = null
            handleFeatureDeepLink(featureId)
        }
    }

    LaunchedEffect(Unit) {
        ZhsDeepLink.pending.collect { wanted ->
            if (!wanted) return@collect
            ZhsDeepLink.pending.value = false
            handleZhsDeepLink()
        }
    }

    // 签到轮询与保活链：已登录且监控默认开时确保在跑。
    LaunchedEffect(Unit) {
        val cxStore = CxSignStore(appContext)
        if (!cxStore.settings().monitorEnabled) return@LaunchedEffect
        if (!CxRepository(appContext).loggedIn) return@LaunchedEffect
        CxTaskService.startSign(appContext)
        CxKeepAlive.enable(appContext)
        if (!cxStore.hasShownKeepAliveGuide()) keepAliveGuideVisible = true
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(Modifier.fillMaxSize()) {
            // NavHost 铺满全屏；底栏在它外面，页面转场时底栏不参与动画、不跳动。
            // 根 Tab 只在同一 Activity 内平滑切换，不触发首屏退出或额外的 Activity 动画。
            RootTabHost(
                route = currentPattern,
                onSelectRoot = ::selectRoot,
                modifier = Modifier.fillMaxSize(),
            ) { route ->
                when (route) {
                    Routes.OVERVIEW -> {
                    OverviewScreen(
                        // 概览页自己处理状态栏：标题随内容滚走后，内容能贴到状态栏下方。
                        modifier = Modifier.fillMaxSize(),
                        accounts = accounts,
                        dashboard = repository.dashboard,
                        quickActions = repository.quickActions,
                        recentFeatures = repository.recentFeatures,
                        jwxtBaseUrl = jwxtBaseUrl,
                        onOpenFeature = { openFeature(it) },
                        onOpenTimetable = {
                            FeatureCatalog.byId("jwxt.timetable")?.let(::openFeature)
                        },
                        onOpenAccount = { openAccount(it.id) },
                        onOpenMine = { selectRoot(Routes.ME) },
                        jwxtSource = jwxtSource,
                        bottomBarHeight = with(LocalDensity.current) { rootBottomBarHeightPx.toDp() },
                    )
                }

                    "features" -> {
                    FeaturesScreen(
                        // 功能页自己处理状态栏：标题随滚动收起后，内容能贴到状态栏下方。
                        modifier = Modifier.fillMaxSize(),
                        accounts = accounts,
                        selectedServiceId = featureServiceId,
                        onSelectService = { featureServiceId = it },
                        query = featureQuery,
                        onQueryChange = { featureQuery = it },
                        onOpenFeature = { openFeature(it) },
                        onOpenAccount = { openAccount(it.id) },
                        onOpenSdgyNative = { goForward(Routes.sdgy(it)) },
                        onOpenSdgyWeb = { title, appId, url, lx ->
                            goForward(Routes.web(title, appId, lx, WebRequests.put(url)))
                        },
                        scrollStates = featureScrollStates,
                        searchScrollState = featureSearchScrollState,
                        sdgyListState = featureSdgyListState,
                        dataSourceLabel = jwxtSource
                            .takeIf { it != JwxtSource.Official }
                            ?.label,
                        statusAccount = accounts[
                            if (jwxtSource == JwxtSource.Grab) "grab" else "jwxt"
                        ],
                        grabSource = jwxtSource == JwxtSource.Grab,
                        favorites = repository.favorites,
                        recentFeatures = repository.recentFeatures,
                        bottomBarHeight = with(LocalDensity.current) {
                            rootBottomBarHeightPx.toDp()
                        },
                    )
                }

                    "me" -> {
                    MineScreen(
                        modifier = Modifier.windowInsetsPadding(rootTopPadding),
                        accounts = accounts,
                        onOpenAccount = { openAccount(it.id) },
                        onClearAll = {
                            repository.accounts.clearAll()
                            CookieUtils.clearAll()
                            JwxtCache.clear(context)
                            JwxtTeachingPlanCache.clear(context)
                            SdgySessionStore(context).clear()
                            PuCredStore(context).clear()
                            CxCredStore(context).clear()
                            CxCourseIndex.clear()
                            ZhsSessionStore(context).clear()
                            ZhsCourseCache.clear()
                            com.sdmu.guanlitong.data.rating.RatingRepository(context).clearLocal()
                            // 清理本轮新增过的两个课程名片偏好（只清这两个文件，不动其它缓存）。
                            context.getSharedPreferences("cx_course_index", android.content.Context.MODE_PRIVATE)
                                .edit().clear().apply()
                            context.getSharedPreferences("zhs_course_cache", android.content.Context.MODE_PRIVATE)
                                .edit().clear().apply()
                        },
                        jwxtSource = jwxtSource,
                        versionName = currentVersion,
                        updateState = updateState,
                        onCheckUpdate = { checkForUpdate(showUpToDate = true) },
                        onShowOnboarding = { goForward(Routes.ONBOARDING) },
                        onOpenAccountManagement = {
                            PageActivity.start(context, Routes.accountManagement())
                        },
                        onOpenLlmSettings = {
                            PageActivity.start(context, Routes.llmSettings())
                        },
                        onOpenPluginManager = {
                            PageActivity.start(context, Routes.pluginManager())
                        },
                        onOpenRatingHistory = {
                            PageActivity.start(context, Routes.ratingCenter())
                        },
                        onOpenAbout = {
                            PageActivity.start(context, Routes.about())
                        },
                        onOpenAppIcon = {
                            PageActivity.start(context, Routes.appIcon())
                        },
                    )
                }
                    else -> Unit
                }
            }

            // 根底栏：只在根 Tab 显示，对齐底部；二级页不预留空间，与旧实现一致。
            if (showBottomBar) {
                ShortNavigationBar(
                    modifier = Modifier
                        .align(androidx.compose.ui.Alignment.BottomCenter)
                        .onSizeChanged { rootBottomBarHeightPx = it.height },
                ) {
                    ShortNavigationBarItem(
                        selected = currentPattern == Routes.OVERVIEW,
                        onClick = { selectRoot(Routes.OVERVIEW) },
                        icon = { Icon(Icons.Outlined.Dashboard, contentDescription = null) },
                        label = { Text("概览") },
                    )
                    ShortNavigationBarItem(
                        selected = currentPattern == Routes.FEATURES,
                        onClick = { selectRoot(Routes.FEATURES) },
                        icon = { Icon(Icons.Outlined.Apps, contentDescription = null) },
                        label = { Text("功能") },
                    )
                    ShortNavigationBarItem(
                        selected = currentPattern == Routes.ME,
                        onClick = { selectRoot(Routes.ME) },
                        icon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                        label = { Text("我的") },
                    )
                }
            }

            // 刷课浮球：任务没在跑时组件自身不画球、也不拦截手势。
            val density = LocalDensity.current
            val safeBottomPx = WindowInsets.safeDrawing.getBottom(density)
            val ballBottomAvoid = if (isRootPage && rootBottomBarHeightPx > 0) {
                with(density) {
                    (rootBottomBarHeightPx - safeBottomPx).coerceAtLeast(0).toDp()
                }
            } else {
                0.dp
            }
            // 统一宿主：只有当前 resume 的 Activity 渲染这个球，PageActivity 也会挂同一个。
            BrushBallHost(
                onOpenTask = { task ->
                    // 连点防抖；根页是否已在任务页由 goForward 的 600ms 同路由去重兜底。
                    brushTaskRoute(context, task)?.let { target ->
                        if (BrushBallOpenGuard.allow(android.os.SystemClock.uptimeMillis())) {
                            goForward(target)
                        }
                    }
                },
                bottomAvoid = ballBottomAvoid,
            )

            // 空闲提示卡：只在根页面、App 前台时出现，不自动弹全屏。
            RatingIdleCard(
                target = idleRatingTarget,
                onDismiss = { idleRatingTarget = null },
                onEvaluate = { target ->
                    idleRatingTarget = null
                    ratingSheetTarget = target
                },
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .padding(
                        bottom = if (isRootPage) {
                            with(density) { rootBottomBarHeightPx.toDp() } + 16.dp
                        } else {
                            24.dp
                        },
                    ),
            )

            if (isForegroundActivity()) {
                UpdateDialog(
                    state = updateState,
                    onDownload = { (updateState as? UpdateState.Available)?.let { downloadUpdate(it.info) } },
                    onInstall = ::installUpdate,
                    onRetry = { checkForUpdate(showUpToDate = true) },
                    onOpenReleases = { UpdateClient.openReleasesPage(context) },
                    onDismiss = {
                        checkJob?.cancel()
                        downloadJob?.cancel()
                        checkGeneration++
                        downloadGeneration++
                        autoUpdateSuppressed = true
                        (updateState as? UpdateState.Available)?.info?.version?.let { dismissedVersion = it }
                        (updateState as? UpdateState.Downloading)?.info?.version?.let { dismissedVersion = it }
                        (updateState as? UpdateState.Ready)?.info?.version?.let { dismissedVersion = it }
                        updateState = UpdateState.Idle
                    },
                )

                ZhsReloginDialog()

                if (keepAliveGuideVisible) {
                    CxKeepAliveGuideDialog(
                        onDismiss = {
                            CxSignStore(appContext).markKeepAliveGuideShown()
                            keepAliveGuideVisible = false
                        },
                        onOpenSettings = {
                            CxSignStore(appContext).markKeepAliveGuideShown()
                            keepAliveGuideVisible = false
                            goForward(Routes.cx(CxPage.SignSettings))
                        },
                    )
                }
            }

            ratingSheetTarget?.let { target ->
                RatingSheet(
                    target = target,
                    onDismiss = { ratingSheetTarget = null },
                    onLogin = {
                        ratingSheetTarget = null
                        val serviceId = if (SdgySessionStore(context).load()?.hasSession == true) {
                            "sdgy"
                        } else {
                            "jwxt"
                        }
                        PageActivity.start(context, Routes.account(serviceId))
                    },
                )
            }
        }
    }
}

/** 进程级标记：评价主动弹窗一次冷启动最多检查一次，旋转/切前后台不重复。 */
private object RatingIdleLaunch {
    @Volatile
    var checked = false
}
