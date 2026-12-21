package com.sdmu.guanlitong.ui.jwxt

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sdmu.guanlitong.data.jwxt.Course
import com.sdmu.guanlitong.data.jwxt.JcTime
import com.sdmu.guanlitong.data.jwxt.JwxtAccess
import com.sdmu.guanlitong.data.jwxt.JwxtCache
import com.sdmu.guanlitong.data.jwxt.JwxtException
import com.sdmu.guanlitong.data.jwxt.JwxtSemesters
import com.sdmu.guanlitong.data.jwxt.JwxtSessionExpiredException
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.WavyLoading
import com.sdmu.guanlitong.widget.refreshDesktopWidgets
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.jwxt.SelectOption
import com.sdmu.guanlitong.data.jwxt.Timetable
import com.sdmu.guanlitong.data.jwxt.WeekInfo
import com.sdmu.guanlitong.data.jwxt.ZcdParser
import com.sdmu.guanlitong.data.jwxt.parseWeekStart
import com.sdmu.guanlitong.data.rating.RatingCourseKey
import com.sdmu.guanlitong.data.rating.RatingCourseTarget
import com.sdmu.guanlitong.data.rating.RatingSource
import com.sdmu.guanlitong.ui.rating.RatingSheet
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.sdmu.guanlitong.data.sdgy.SdgyClassmate
import com.sdmu.guanlitong.data.sdgy.SdgyCourseSupplement
import com.sdmu.guanlitong.data.sdgy.SdgyRepository
import com.sdmu.guanlitong.data.sdgy.SdgyTimetableSource
import com.sdmu.guanlitong.ui.components.LoginRequired
import com.sdmu.guanlitong.ui.format.formatMonthDayTime
import com.sdmu.guanlitong.ui.format.semesterText
import java.time.LocalDate
import java.time.ZoneId

private sealed interface TimetableState {
    data object Loading : TimetableState
    data class Ready(
        val timetable: Timetable,
        val updatedAt: Long,
        val fromCache: Boolean,
        val needsLogin: Boolean = false,
        val notice: String? = null,
        /** 当前展示的是山管课表兜底数据，不是教务缓存。 */
        val fromSdgy: Boolean = false,
    ) : TimetableState

    data class Failed(val message: String, val sessionExpired: Boolean) : TimetableState
}

/**
 * 原生课表页。
 *
 * 登录态来自 WebView 的 Cookie：进入页面时读取一次，之后由 [JwxtClient] 直接请求教务系统。
 * 未登录/失效时不自动弹网页，而是给出「网页登录」入口，登录成功后由外层导航回到这里并刷新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JwxtScreen(
    access: JwxtAccess,
    refreshToken: Int,
    initialUsername: String,
    initialPassword: String,
    rememberInitial: Boolean,
    /** 用户主动退出过账号；与「会话失效」区分，后者才提示登录失效。 */
    signedOut: Boolean = false,
    onLoginSuccess: (username: String, password: String, remember: Boolean, cookies: String) -> Unit,
    onGrabLogin: () -> Unit,
    onOpenAccount: () -> Unit,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val origin = remember(access) { access.origin }
    val usingGrab = access.source == JwxtSource.Grab
    val loginName = if (usingGrab) "教务助手" else "教务系统"
    // 主动退出是用户操作，不是异常，不写「失效」。
    val fallbackNotice = if (signedOut) {
        "已退出$loginName，当前显示山管 App 课表"
    } else {
        "${loginName}登录状态暂时失效，当前显示山管 App 课表"
    }
    val coordinator = remember(context) { com.sdmu.guanlitong.data.refresh.CacheRefreshService.coordinator(context) }
    val cached = remember(origin, initialUsername) {
        coordinator.cached<Timetable>(com.sdmu.guanlitong.data.refresh.CacheRefreshService.TIMETABLE)
    }
    // 连教务数据都没有时，用山管课表撑起同一个页面；教务数据永远优先。
    // 本地没有山管缓存时，只要山管已登录，后面会现场拉一次课表。
    var sdgyFallback by remember { mutableStateOf(SdgyTimetableSource.toJwxtTimetable(context)) }
    val sdgyRepository = remember(context) { SdgyRepository(context) }

    var attempt by remember { mutableIntStateOf(0) }
    var forceRefresh by remember { mutableStateOf(false) }
    var entryConsumed by rememberSaveable { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var showLogin by remember { mutableStateOf(false) }
    // 评价目标只在当前页面实例内保存，sheet 关闭即丢弃。
    var ratingTarget by remember { mutableStateOf<RatingCourseTarget?>(null) }
    // 空串表示跟随接口的当前学期；有值时为「学年|学期」代码，来自接口真实下拉。
    var semester by rememberSaveable { mutableStateOf("") }
    var semesterOptions by remember(access) { mutableStateOf<List<SelectOption>>(emptyList()) }
    var state by remember(origin) {
        mutableStateOf<TimetableState>(
            cached?.let {
                TimetableState.Ready(
                    timetable = it.value,
                    updatedAt = it.savedAt,
                    fromCache = true,
                )
            } ?: sdgyFallback?.let {
                TimetableState.Ready(
                    timetable = it,
                    updatedAt = 0L,
                    fromCache = true,
                    fromSdgy = true,
                )
            } ?: TimetableState.Loading,
        )
    }

    fun fallbackState(notice: String, needsLogin: Boolean = false): TimetableState.Ready? =
        sdgyFallback?.let {
            TimetableState.Ready(
                timetable = it,
                updatedAt = 0L,
                fromCache = true,
                needsLogin = needsLogin,
                notice = notice,
                fromSdgy = true,
            )
        }

    /**
     * 教务进不去时兜底山管课表：本地没缓存就现场拉一次。
     * 只在山管已登录时成功；未登录或网络失败保持 null，由调用方决定是否提示登录。
     */
    suspend fun ensureSdgyFallback() {
        if (sdgyFallback != null) return
        sdgyFallback = withContext(Dispatchers.IO) {
            SdgyTimetableSource.ensureJwxtTimetable(context, sdgyRepository)
        }
    }

    val cookie = remember(access, refreshToken, attempt) { access.cookie() }
    val client = remember(access, cookie) { access.client(cookie) }

    LaunchedEffect(access, refreshToken, attempt, cookie, semester) {
        // 有缓存时保持课表可见，在后台刷新；没有缓存才显示整页加载
        val cachedState = state as? TimetableState.Ready
        val useFallback = semester.isBlank()
        val (xnm, xqm) = JwxtSemesters.query(semester)
        val firstEntry = com.sdmu.guanlitong.data.refresh.PageEntryPolicy.shouldForce(entryConsumed)
        entryConsumed = true
        val manual = forceRefresh
        forceRefresh = false
        if (cachedState == null) state = TimetableState.Loading
        refreshing = true
        if (useFallback && origin.isNotBlank()) {
            when (val result = coordinator.refresh<Timetable>(
                com.sdmu.guanlitong.data.refresh.CacheRefreshService.TIMETABLE,
                force = manual || firstEntry,
            )) {
                is com.sdmu.guanlitong.data.refresh.RefreshResult.Updated,
                is com.sdmu.guanlitong.data.refresh.RefreshResult.Fresh -> {
                    val cached = if (result is com.sdmu.guanlitong.data.refresh.RefreshResult.Updated) result.cached
                    else (result as com.sdmu.guanlitong.data.refresh.RefreshResult.Fresh).cached
                    semesterOptions = JwxtSemesters.mergeOptions(semesterOptions, cached.value.semesterOptions)
                    state = TimetableState.Ready(cached.value, cached.savedAt, result is com.sdmu.guanlitong.data.refresh.RefreshResult.Fresh)
                    if (result is com.sdmu.guanlitong.data.refresh.RefreshResult.Updated) refreshDesktopWidgets(context)
                }
                is com.sdmu.guanlitong.data.refresh.RefreshResult.Failed -> {
                    val reason = jwxtFailureMessage(result.error)
                    state = cachedState?.copy(notice = reason) ?: fallbackState("$reason，下面是山管 App 课表")
                        ?: TimetableState.Failed(reason, false)
                }
                com.sdmu.guanlitong.data.refresh.RefreshResult.NotLoggedIn -> {
                    ensureSdgyFallback()
                    val cachedJwxt = cachedState
                        ?.takeIf { !it.fromSdgy }
                        ?.copy(
                            needsLogin = true,
                            notice = if (signedOut) {
                                "已退出$loginName，下面是上次加载的课表"
                            } else {
                                "还没登录$loginName，下面是上次加载的课表"
                            },
                        )
                    state = cachedJwxt
                        ?: fallbackState(fallbackNotice, needsLogin = true)
                        ?: TimetableState.Failed(
                            if (signedOut) "已退出$loginName，登录后就能看课表" else "还没登录$loginName，登录后就能看课表",
                            true,
                        )
                }
            }
            refreshing = false
            return@LaunchedEffect
        }
        try {
            when {
                origin.isBlank() -> {
                    ensureSdgyFallback()
                    state = fallbackState("还没配置${access.source.label}地址，当前显示山管 App 课表")
                        ?: TimetableState.Failed("还没配置${access.source.label}地址", false)
                }

                cookie.isBlank() -> {
                    ensureSdgyFallback()
                    val notice = when {
                        cachedState?.fromSdgy == true -> fallbackNotice
                        signedOut -> "已退出$loginName，下面是上次加载的课表"
                        usingGrab -> "还没登录教务助手，下面是上次加载的课表"
                        else -> "还没登录教务系统，下面是上次加载的课表"
                    }
                    state = cachedState?.copy(
                        fromCache = true,
                        needsLogin = true,
                        notice = notice,
                    ) ?: fallbackState(fallbackNotice, needsLogin = true)
                        ?: TimetableState.Failed(
                            when {
                                signedOut -> "已退出$loginName，登录后就能看课表"
                                usingGrab -> "还没登录教务助手，先到「教务系统 → 数据来源」登录"
                                else -> "还没登录教务系统，登录后就能看课表"
                            },
                            true,
                        )
                }

                else -> {
                    state = try {
                        val timetable = client?.fetchTimetable(xnm, xqm)
                            ?: throw JwxtException("数据来源不可用")
                        // 历史学期的响应可能没带下拉选项：空就保留已有选项，
                        // 非空则合并，保证「本学期」和之前能选的学期都还在。
                        semesterOptions = JwxtSemesters.mergeOptions(
                            semesterOptions,
                            timetable.semesterOptions,
                        )
                        // 只有当前学期才写缓存和小组件，历史学期不能覆盖。
                        val savedAt = if (useFallback) {
                            JwxtCache.save(context, origin, timetable, initialUsername).savedAt.also {
                                refreshDesktopWidgets(context)
                            }
                        } else {
                            0L
                        }
                        TimetableState.Ready(
                            timetable = timetable,
                            updatedAt = savedAt,
                            fromCache = false,
                        )
                    } catch (e: JwxtSessionExpiredException) {
                        if (!useFallback) {
                            TimetableState.Failed("登录已失效，重新登录后就能看课表", true)
                        } else {
                            ensureSdgyFallback()
                            val cachedJwxt = cachedState
                                ?.takeIf { !it.fromSdgy }
                                ?.copy(
                                    fromCache = true,
                                    needsLogin = true,
                                    notice = "登录已失效，下面是上次加载的课表",
                                )
                            cachedJwxt
                                ?: fallbackState(
                                    "教务系统登录状态暂时失效，当前显示山管 App 课表",
                                    needsLogin = true,
                                )
                                ?: TimetableState.Failed("登录已失效，重新登录后就能看课表", true)
                        }
                    } catch (e: JwxtException) {
                        val reason = jwxtFailureMessage(e)
                        if (!useFallback) {
                            TimetableState.Failed(reason, false)
                        } else {
                            ensureSdgyFallback()
                            val cachedJwxt = cachedState
                                ?.takeIf { !it.fromSdgy }
                                ?.copy(fromCache = true, notice = "$reason，下面是上次加载的课表")
                            cachedJwxt
                                ?: fallbackState("$reason，当前显示山管 App 课表")
                                ?: TimetableState.Failed(reason, false)
                        }
                    } catch (e: Exception) {
                        val reason = jwxtFailureMessage(e)
                        if (!useFallback) {
                            TimetableState.Failed(reason, false)
                        } else {
                            ensureSdgyFallback()
                            val cachedJwxt = cachedState
                                ?.takeIf { !it.fromSdgy }
                                ?.copy(fromCache = true, notice = "$reason，下面是上次加载的课表")
                            cachedJwxt
                                ?: fallbackState("$reason，当前显示山管 App 课表")
                                ?: TimetableState.Failed(reason, false)
                        }
                    }
                }
            }
        } finally {
            refreshing = false
        }
    }

    val openLogin = {
        if (usingGrab) onGrabLogin() else showLogin = true
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("课表") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { forceRefresh = true; attempt++ },
                        enabled = state !is TimetableState.Loading && !refreshing,
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                    IconButton(onClick = onOpenWeb) {
                        Icon(
                            Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = "在浏览器打开",
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (val current = state) {
                TimetableState.Loading -> LoadingView()
                is TimetableState.Failed -> FailedView(
                    message = current.message,
                    sessionExpired = current.sessionExpired,
                    loginTitle = if (usingGrab) "教务助手" else "教务系统",
                    onNativeLogin = openLogin,
                    onOpenWeb = onOpenWeb,
                    onRetry = { attempt++ },
                )

                is TimetableState.Ready -> TimetableContent(
                    timetable = current.timetable,
                    updatedAt = current.updatedAt,
                    fromCache = current.fromCache,
                    fromSdgy = current.fromSdgy,
                    needsLogin = current.needsLogin,
                    notice = current.notice,
                    refreshing = refreshing,
                    semesterOptions = semesterOptions,
                    selectedSemester = semester,
                    onSelectSemester = { semester = it },
                    onRetry = { attempt++ },
                    onNativeLogin = openLogin,
                    ratingSource = if (current.fromSdgy) RatingSource.Sdgy else RatingSource.Jwxt,
                    onOpenRating = { ratingTarget = it },
                )
            }
        }
    }

    if (showLogin && !usingGrab) {
        JwxtLoginDialog(
            serviceUrl = access.officialUrl,
            initialUsername = initialUsername,
            initialPassword = initialPassword,
            rememberInitial = rememberInitial,
            onDismiss = { showLogin = false },
            onLoggedIn = { user, pwd, remember, cookies ->
                onLoginSuccess(user, pwd, remember, cookies)
                showLogin = false
            },
            onOpenWeb = {
                showLogin = false
                onOpenWeb()
            },
        )
    }

    ratingTarget?.let { target ->
        RatingSheet(
            target = target,
            onDismiss = { ratingTarget = null },
            onLogin = {
                ratingTarget = null
                onOpenAccount()
            },
        )
    }
}

@Composable
private fun LoadingView() {
    CenteredLoading(Modifier.fillMaxSize(), "正在加载课表…")
}

@Composable
private fun FailedView(
    message: String,
    sessionExpired: Boolean,
    loginTitle: String,
    onNativeLogin: () -> Unit,
    onOpenWeb: () -> Unit,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (sessionExpired) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LoginRequired(
                    onLogin = onNativeLogin,
                    supportingText = if (message.contains("已失效")) "登录已失效，请重新登录" else null,
                )
                TextButton(onClick = onOpenWeb) { Text("网页登录") }
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "课表没加载出来",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("重试")
                    }
                }
            }
        }
    }
}

@Composable
private fun TimetableContent(
    timetable: Timetable,
    updatedAt: Long,
    fromCache: Boolean,
    fromSdgy: Boolean,
    needsLogin: Boolean,
    notice: String?,
    refreshing: Boolean,
    semesterOptions: List<SelectOption>,
    selectedSemester: String,
    onSelectSemester: (String) -> Unit,
    onRetry: () -> Unit,
    onNativeLogin: () -> Unit,
    ratingSource: RatingSource,
    onOpenRating: (RatingCourseTarget) -> Unit,
) {
    val today = remember { LocalDate.now(ZoneId.of("Asia/Shanghai")) }
    // 按周次日期实时算当前周；null 表示当前不在教学周次内（学期前后/假期/周次表截断）。
    val currentWeek = remember(timetable, today) { timetable.weekOfOrNull(today) }
    val hasWeeks = timetable.weeks.isNotEmpty()
    var selectedWeek by remember(timetable) {
        mutableIntStateOf(if (hasWeeks) timetable.defaultWeekFor(today) else 0)
    }
    var detail by remember { mutableStateOf<Course?>(null) }

    val weekCourses = if (!hasWeeks || selectedWeek == 0) {
        timetable.courses
    } else {
        timetable.coursesInWeek(selectedWeek)
    }

    val weekStart = remember(timetable, selectedWeek) {
        timetable.weeks.getOrNull(selectedWeek - 1)?.let { parseWeekStart(it.zcrq) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        // 课表的空选中值表示「跟随接口的当前学期」，所以标签叫「本学期」；
        // 没有可选学期时也要留着这一枚，用户才能从历史学期切回来。
        JwxtSemesterTabs(
            options = semesterOptions,
            selected = selectedSemester,
            onSelect = onSelectSemester,
            horizontalPadding = 0.dp,
            allLabel = "本学期",
            showAllWhenEmpty = true,
            allIsCurrent = true,
        )
        Spacer(Modifier.height(4.dp))
        // 内容已在屏时原地刷新：顶部一条波浪进度条。
        if (refreshing) {
            Spacer(Modifier.height(8.dp))
            WavyLoading(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }

        if (notice != null || fromCache) {
            CacheNotice(
                notice = notice,
                updatedAt = updatedAt,
                fromSdgy = fromSdgy,
                refreshing = refreshing,
                needsLogin = needsLogin,
                onRetry = onRetry,
                onNativeLogin = onNativeLogin,
            )
            Spacer(Modifier.height(12.dp))
        } else {
            Spacer(Modifier.height(8.dp))
        }

        SemesterHeader(
            timetable = timetable,
            selectedWeek = selectedWeek,
            currentWeek = currentWeek,
        )

        if (hasWeeks) {
            Spacer(Modifier.height(12.dp))
            WeekSelector(
                weeks = timetable.weeks,
                selectedWeek = selectedWeek,
                currentWeek = currentWeek,
                onSelect = { selectedWeek = it },
            )
        }

        Spacer(Modifier.height(12.dp))
        TimetableGrid(
            timetable = timetable,
            courses = weekCourses,
            weekStart = weekStart,
            today = today,
            onCourseClick = { detail = it },
        )

        if (weekCourses.isEmpty()) {
            Text(
                text = if (hasWeeks) {
                    if (selectedWeek == currentWeek) "本周没有课" else "第 $selectedWeek 周没有课"
                } else {
                    "本学期还没有课程"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
            )
        }

        Spacer(Modifier.height(28.dp))
    }

    detail?.let { course ->
        CourseDetailDialog(
            course = course,
            jcTimes = timetable.jcTimes,
            week = if (selectedWeek > 0) selectedWeek else (currentWeek ?: timetable.currentWeek),
            onDismiss = { detail = null },
            onRate = {
                detail = null
                val teacher = RatingCourseKey.displayTeacher(course.teacher)
                onOpenRating(
                    RatingCourseTarget(
                        courseKey = RatingCourseKey.courseKey(
                            ratingSource,
                            course.code,
                            course.name,
                            course.teacher,
                        ),
                        courseName = course.name,
                        teacherName = teacher,
                        semester = RatingCourseKey.serverSemester(timetable.xnm, timetable.xqm),
                        source = ratingSource,
                    )
                )
            },
        )
    }
}

/** 课表顶部只保留学期和当前周次，不再占用一整张卡片。 */
@Composable
private fun SemesterHeader(
    timetable: Timetable,
    selectedWeek: Int,
    currentWeek: Int?,
) {
    val weekLabel = when {
        currentWeek == null && selectedWeek <= 0 -> null
        currentWeek == null -> "不在教学周"
        selectedWeek <= 0 -> null
        selectedWeek == currentWeek -> "本周"
        else -> "第 $selectedWeek 周"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.School,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = semesterLabel(timetable.xnm, timetable.xqm),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (weekLabel != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = weekLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/** 缓存/刷新状态条：显示上次更新时间，并给出更新或登录入口。 */
@Composable
private fun CacheNotice(
    notice: String?,
    updatedAt: Long,
    fromSdgy: Boolean,
    refreshing: Boolean,
    needsLogin: Boolean,
    onRetry: () -> Unit,
    onNativeLogin: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = notice ?: when {
                        fromSdgy -> "教务系统没有课表，下面是山管 App 课表"
                        refreshing -> "正在更新课表…"
                        else -> "下面是上次加载的课表"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                val meta = buildString {
                    if (updatedAt > 0L) {
                        append("更新于 ")
                        append(formatUpdatedAt(updatedAt))
                    }
                    if (refreshing) {
                        if (isNotEmpty()) append(" · ")
                        append("正在刷新…")
                    }
                }
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.75f),
                    )
                }
            }
            if (!refreshing) {
                TextButton(
                    onClick = if (needsLogin) onNativeLogin else onRetry,
                ) {
                    Text(if (needsLogin) "去登录" else "刷新")
                }
            }
        }
    }
}

private fun formatUpdatedAt(timestamp: Long): String =
    if (timestamp <= 0L) "时间未知" else formatMonthDayTime(timestamp)

@Composable
private fun WeekSelector(
    weeks: List<WeekInfo>,
    selectedWeek: Int,
    currentWeek: Int?,
    onSelect: (Int) -> Unit,
) {
    // 首帧直接从选中周附近开始布局，避免列表从第 0 项一路滑过来。
    // LazyListState 没有「居中锚点」配置，只有 initialFirstVisibleItemIndex/Offset；
    // 后者是像素偏移，首帧前拿不到项宽与视口宽，算不出精确的居中偏移，所以居中留到下面首帧补齐。
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedWeek - 1).coerceAtLeast(0),
    )
    // 只在本页面实例内记录「首帧是否已就位」。用 remember 而非 rememberSaveable：
    // 旋转/重建后会重新走一次无动画定位（列表状态本身由 rememberSaveable 恢复），
    // 若用 rememberSaveable 则会停在「已就位」，重建时对恢复出来的位置再做一次可见的动画滑动。
    var positionedOnce by remember { mutableStateOf(false) }
    LaunchedEffect(selectedWeek, weeks.size) {
        val index = (selectedWeek - 1).coerceAtLeast(0)
        if (index !in weeks.indices) return@LaunchedEffect

        // 等 LazyRow 完成首次测量：视口宽度和项尺寸都来自 layoutInfo，
        // 未测量时先返回，由 snapshotFlow 在下一次 layout 后继续，不用固定 delay。
        val layoutInfo = snapshotFlow { listState.layoutInfo }
            .first { info ->
                info.totalItemsCount > 0 &&
                    info.viewportEndOffset - info.viewportStartOffset > 0
            }
        val viewport = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        if (viewport <= 0) return@LaunchedEffect

        // 选中项可见时直接取实际宽度；不可见就先滚到起始边，再读一次测量结果。
        var itemSize = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size
        if (itemSize == null) {
            if (positionedOnce) {
                listState.animateScrollToItem(index)
            } else {
                listState.scrollToItem(index)
            }
            itemSize = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == index }?.size
        }
        val size = itemSize ?: return@LaunchedEffect

        // 居中算法：scrollOffset 表示内容向前滚动的像素数，首项起始边位置 = -scrollOffset，
        // 所以正值会把项推出起始边（LazyRow 中即向左滑出）。要让项中心对齐视口中心，
        // 项起始边应落在 (viewport - size) / 2 处，因此 scrollOffset = -(viewport - size) / 2
        // = (size - viewport) / 2。项比视口还宽时该值为正，项会略微向左露出，可接受。
        // 首尾周滚到内容尽头会被 LazyList 自动夹住，不做额外补位。
        val centeredOffset = (size - viewport) / 2
        if (positionedOnce) {
            listState.animateScrollToItem(index, scrollOffset = centeredOffset)
        } else {
            // 首帧：无动画直接定位到中间，之后选中周变化才走动画。
            listState.scrollToItem(index, scrollOffset = centeredOffset)
            positionedOnce = true
        }
    }

    // 这一排所在的父容器是 Scaffold 默认背景（Column 没有自绘背景），淡出色取 background，
    // 与周围同色才不会出现一条明显色带。derivedStateOf 让滚动标志只在真正翻转时触发重组。
    val canScrollBackward by remember { derivedStateOf { listState.canScrollBackward } }
    val canScrollForward by remember { derivedStateOf { listState.canScrollForward } }
    val fadeColor = MaterialTheme.colorScheme.background

    Box {
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            itemsIndexed(weeks) { index, week ->
                val number = index + 1
                ToggleButton(
                    checked = number == selectedWeek,
                    onCheckedChange = { checked ->
                        if (checked && number != selectedWeek) onSelect(number)
                    },
                    shapes = when {
                        weeks.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == weeks.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                ) {
                    if (number == currentWeek) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                // 跟随 ToggleButton 自身的文字色：选中/未选中容器色不同，
                                // 固定的 primary 会和选中周的浅蓝底撞在一起看不见。
                                .background(LocalContentColor.current),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(week.zs.ifBlank { number.toString() } + " 周")
                }
            }
        }
        // 边缘淡出提示：只有还能往那一侧滑时才画对应一侧的渐变，滑到头就消失。
        // 用 matchParentSize 覆盖整条（在 verticalScroll 里 fillMaxHeight 会退化为 0，不能用），
        // 只在两侧各画一条窄渐变；纯 draw 不注册任何 pointerInput，不拦截触摸。
        if (canScrollBackward || canScrollForward) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val fadeWidth = 28.dp.toPx().coerceAtMost(size.width / 2f)
                        if (canScrollBackward) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to fadeColor,
                                    1f to Color.Transparent,
                                    startX = 0f,
                                    endX = fadeWidth,
                                ),
                                size = Size(fadeWidth, size.height),
                            )
                        }
                        if (canScrollForward) {
                            val left = size.width - fadeWidth
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    1f to fadeColor,
                                    startX = left,
                                    endX = size.width,
                                ),
                                topLeft = Offset(left, 0f),
                                size = Size(fadeWidth, size.height),
                            )
                        }
                    },
            )
        }
    }
}

@Composable
private fun TimetableGrid(
    timetable: Timetable,
    courses: List<Course>,
    weekStart: LocalDate?,
    today: LocalDate,
    onCourseClick: (Course) -> Unit,
) {
    val periodCount = remember(timetable, courses) {
        maxOf(
            11,
            timetable.jcTimes.keys.maxOrNull() ?: 0,
            courses.maxOfOrNull { it.endPeriod } ?: 0,
        ).coerceAtMost(14)
    }
    val cellHeight = if (periodCount > 11) 48.dp else 52.dp
    // 手机上一列只有 40dp 左右，时间列和内外边距都要让给课程名。
    val timeWidth = 36.dp
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Row(modifier = Modifier.padding(horizontal = 4.dp)) {
                Spacer(Modifier.width(timeWidth))
                for (day in 1..7) {
                    DayHeader(
                        day = day,
                        start = weekStart,
                        fallbackLabel = timetable.headerDates[day],
                        today = today,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                color = gridColor,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .height(cellHeight * periodCount.toFloat()),
            ) {
                TimeColumn(
                    jcTimes = timetable.jcTimes,
                    periodCount = periodCount,
                    cellHeight = cellHeight,
                    width = timeWidth,
                    gridColor = gridColor,
                )
                for (day in 1..7) {
                    val placed = remember(courses, day) {
                        placeDay(courses.filter { it.dayOfWeek == day })
                    }
                    DayColumn(
                        placed = placed,
                        periodCount = periodCount,
                        cellHeight = cellHeight,
                        gridColor = gridColor,
                        onCourseClick = onCourseClick,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayHeader(
    day: Int,
    start: LocalDate?,
    fallbackLabel: String?,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    val date = start?.plusDays((day - 1).toLong())
    val isToday = date == today
    val label = when {
        date != null -> "${date.monthValue}.${date.dayOfMonth}"
        !fallbackLabel.isNullOrBlank() -> fallbackLabel
        else -> ""
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isToday) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = WEEKDAYS[day - 1],
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
        )
        if (label.isNotBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun TimeColumn(
    jcTimes: Map<Int, JcTime>,
    periodCount: Int,
    cellHeight: Dp,
    width: Dp,
    gridColor: Color,
) {
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .drawBehind {
                drawLine(
                    color = gridColor,
                    start = Offset(size.width, 0f),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1f,
                )
                for (period in 1 until periodCount) {
                    val y = cellHeight.toPx() * period
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (period in 1..periodCount) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cellHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = period.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
                jcTimes[period]?.start?.takeIf { it.isNotBlank() }?.let { start ->
                    Text(
                        text = start,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 8.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayColumn(
    placed: List<PlacedCourse>,
    periodCount: Int,
    cellHeight: Dp,
    gridColor: Color,
    onCourseClick: (Course) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    BoxWithConstraints(
        modifier = modifier.drawBehind {
            for (period in 1 until periodCount) {
                val y = cellHeight.toPx() * period
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
            }
        },
    ) {
        val columnWidth = maxWidth
        placed.forEach { item ->
            val course = item.course
            val span = course.periodSpan
            val cardWidth = columnWidth / item.lanes.toFloat()
            val accent = accentFor(course.name)
            // 多门课并排时列宽只剩一半，只保留课程名并收小字号
            val compact = item.lanes >= 2

            Row(
                modifier = Modifier
                    .offset(
                        x = cardWidth * item.lane.toFloat(),
                        y = cellHeight * (course.startPeriod - 1).toFloat(),
                    )
                    .width(cardWidth)
                    .height(cellHeight * span.toFloat())
                    // 7 列并排，卡片内只能留亚 4dp 的窄边：取整到 4dp 会把课程名挤没。
                    .padding(horizontal = 0.5.dp, vertical = 1.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(accent.copy(alpha = if (dark) 0.36f else 0.18f))
                    .border(
                        width = 1.dp,
                        color = accent.copy(alpha = if (dark) 0.35f else 0.22f),
                        shape = MaterialTheme.shapes.small,
                    )
                    .clickable { onCourseClick(course) },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (compact) 2.dp else 3.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = course.name,
                        fontSize = if (compact) 7.5.sp else 9.5.sp,
                        lineHeight = if (compact) 9.sp else 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = when {
                            compact -> 4
                            span <= 1 -> 2
                            else -> 3
                        },
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (compact && course.room.isNotBlank() && span >= 2) {
                        Text(
                            text = course.room,
                            fontSize = 7.sp,
                            lineHeight = 8.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!compact && course.room.isNotBlank()) {
                        Text(
                            text = course.room,
                            fontSize = 8.5.sp,
                            lineHeight = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!compact && span >= 3 && course.teacher.isNotBlank()) {
                        Text(
                            text = course.teacher,
                            fontSize = 8.5.sp,
                            lineHeight = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseDetailDialog(
    course: Course,
    jcTimes: Map<Int, JcTime>,
    week: Int,
    onDismiss: () -> Unit,
    onRate: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { SdgyRepository(context) }
    var supplement by remember(course.name, week) { mutableStateOf<SdgyCourseSupplement?>(null) }
    // null=关闭，"classmates"=上课人，"scores"=最高分名单
    var showNames by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(course.name, course.dayOfWeek, course.startPeriod, course.endPeriod, week) {
        supplement = SdgyTimetableSource.loadSupplement(
            context = context,
            repository = repository,
            courseName = course.name,
            teacher = course.teacher,
            day = course.dayOfWeek,
            start = course.startPeriod,
            end = course.endPeriod,
            week = week,
        )
    }

    val periodText = if (course.startPeriod == course.endPeriod) {
        "第 ${course.startPeriod} 节"
    } else {
        "第 ${course.startPeriod}-${course.endPeriod} 节"
    }
    val start = jcTimes[course.startPeriod]?.start.orEmpty()
    val end = jcTimes[course.endPeriod]?.end.orEmpty()
    val timeText = when {
        start.isNotBlank() && end.isNotBlank() -> "$start – $end"
        start.isNotBlank() -> "从 $start 开始"
        else -> ""
    }
    val weekText = when {
        course.weeksDesc.isNotBlank() -> "第 ${course.weeksDesc} 周"
        course.weeks.isNotEmpty() -> "第 ${ZcdParser.describe(course.weeks.toList())} 周"
        course.rawWeeks.isNotBlank() -> "第 ${course.rawWeeks} 周"
        else -> ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.School, contentDescription = null) },
        title = { Text(course.name) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (course.teacher.isNotBlank()) DetailRow("教师", course.teacher)
                if (course.room.isNotBlank()) DetailRow("教室", course.room)
                if (course.campus.isNotBlank()) DetailRow("校区", course.campus)
                if (weekText.isNotBlank()) DetailRow("周次", weekText)
                DetailRow("节次", periodText)
                if (timeText.isNotBlank()) DetailRow("时间", timeText)
                if (course.className.isNotBlank()) DetailRow("教学班", course.className)

                supplement?.let { s ->
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(
                        "山管统计",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    // 统计信息两列排布，避免详情弹窗被拉得过长。
                    StatRow(
                        "挂科率" to s.failureRate,
                        "平均分" to s.average,
                    )
                    StatRow(
                        "历史最高分" to s.highest,
                        "最高分未及格" to withUnit(s.maxFailCount, "人"),
                    )
                    StatRow(
                        "上课人数" to withUnit(s.studentCount, "人"),
                        "男/女" to s.genderRatio,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (s.classmates.isNotEmpty()) {
                            TextButton(
                                onClick = { showNames = "classmates" },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text("学生名单 ${s.classmates.size} 人", maxLines = 1)
                            }
                        }
                        if (s.topScorers.isNotEmpty()) {
                            TextButton(
                                onClick = { showNames = "scores" },
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text("最高分名单 ${s.topScorers.size} 人", maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRate) { Text("评价") }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )

    if (showNames != null) {
        supplement?.let { s ->
            val scores = showNames == "scores"
            SdgyNameListDialog(
                title = if (scores) {
                    "最高分名单（${s.topScorers.size} 人）"
                } else {
                    "学生名单（${s.classmates.size} 人）"
                },
                names = if (scores) s.topScorers else s.classmates,
                highlight = if (scores) s.topScore else "",
                onDismiss = { showNames = null },
            )
        }
    }
}

@Composable
private fun SdgyNameListDialog(
    title: String,
    names: List<SdgyClassmate>,
    highlight: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(names) { classmate ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            classmate.name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            val detail = listOfNotNull(
                                classmate.sex.takeIf { it.isNotBlank() },
                                classmate.className.takeIf { it.isNotBlank() },
                                classmate.studentId.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                            if (detail.isNotBlank()) {
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (highlight.isNotBlank()) {
                                Text(
                                    "$highlight 分",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 课程统计的两列单元格：左侧标签，右侧数值。 */
@Composable
private fun StatRow(vararg cells: Pair<String, String>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        cells.forEach { (label, value) ->
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        // 只有一列时占住另一半，保持两列对齐。
        if (cells.size == 1) Spacer(Modifier.weight(1f))
    }
}

private fun withUnit(value: String, unit: String): String =
    if (value.isBlank() || value == "--") "--" else "$value $unit"

// ── 布局工具 ──────────────────────────────────────────────

private data class PlacedCourse(val course: Course, val lane: Int, val lanes: Int)

/**
 * 同一天内时间重叠的课程并排显示。
 * 先把课程按节次分成「互相重叠的簇」，簇内按车道分配，簇的最大车道数决定宽度。
 */
private fun placeDay(courses: List<Course>): List<PlacedCourse> {
    if (courses.isEmpty()) return emptyList()
    val sorted = courses.sortedWith(compareBy({ it.startPeriod }, { it.endPeriod }))
    val result = mutableListOf<PlacedCourse>()

    var cluster = mutableListOf<Course>()
    var clusterEnd = 0

    fun flush() {
        if (cluster.isEmpty()) return
        val laneEnds = mutableListOf<Int>()
        val assignments = mutableListOf<Pair<Course, Int>>()
        for (course in cluster) {
            var lane = laneEnds.indexOfFirst { it < course.startPeriod }
            if (lane == -1) {
                lane = laneEnds.size
                laneEnds.add(course.endPeriod)
            } else {
                laneEnds[lane] = course.endPeriod
            }
            assignments.add(course to lane)
        }
        val lanes = laneEnds.size.coerceAtLeast(1)
        assignments.forEach { (course, lane) ->
            result.add(PlacedCourse(course = course, lane = lane, lanes = lanes))
        }
        cluster = mutableListOf()
        clusterEnd = 0
    }

    for (course in sorted) {
        if (cluster.isNotEmpty() && course.startPeriod > clusterEnd) {
            flush()
        }
        cluster.add(course)
        if (course.endPeriod > clusterEnd) clusterEnd = course.endPeriod
    }
    flush()

    return result
}

private fun semesterLabel(xnm: String, xqm: String): String =
    semesterText(xnm, xqm).ifBlank { "本学期" }

private val WEEKDAYS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

private fun jwxtFailureMessage(error: Throwable): String = when {
    error is JwxtSessionExpiredException -> "登录已过期，重新登录后就能看"
    error is UnknownHostException || error is ConnectException -> "网络没连上"
    error is SocketTimeoutException -> "连接超时了"
    error is IOException -> "网络没连上"
    error is JwxtException -> error.message
        ?.takeUnless { it.isBlank() || it.contains("HTTP") }
        ?: "暂时取不到数据"
    else -> "暂时取不到数据"
}

private val COURSE_COLORS = listOf(
    Color(0xFF4F7CF7),
    Color(0xFF16A085),
    Color(0xFFE8713A),
    Color(0xFF8E5BD9),
    Color(0xFF3AA76D),
    Color(0xFFD4517E),
    Color(0xFFB9880F),
    Color(0xFF3A86C8),
)

private fun accentFor(name: String): Color =
    COURSE_COLORS[(name.hashCode() and 0x7fffffff) % COURSE_COLORS.size]