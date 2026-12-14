package com.sdmu.guanlitong.ui.jwxt

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.sdmu.guanlitong.data.CompletionRules
import com.sdmu.guanlitong.data.RecentCompletionSummary
import com.sdmu.guanlitong.data.RecentFeatureStore
import com.sdmu.guanlitong.data.jwxt.*
import com.sdmu.guanlitong.ui.components.TabGroup
import com.sdmu.guanlitong.ui.components.connectSnackbar
import com.sdmu.guanlitong.ui.components.rememberTransientFeedbackState
import com.sdmu.guanlitong.ui.theme.Dimens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun JwxtSelectionScreen(
    access: JwxtAccess,
    refreshToken: Int,
    initialUsername: String,
    initialPassword: String,
    rememberInitial: Boolean,
    onLoginSuccess: (String, String, Boolean, String) -> Unit,
    onGrabLogin: () -> Unit,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
    grabLoginContent: (@Composable () -> Unit)? = null,
) {
    val cookie = access.cookie()
    // Cookie 只作为内存会话身份，不进入持久化、路由或日志。
    key(access.source, access.origin, cookie, refreshToken, initialUsername) {
        SelectionContent(access, cookie, refreshToken, initialUsername, initialPassword,
            rememberInitial, onLoginSuccess, onGrabLogin, onBack, onOpenWeb, modifier, grabLoginContent)
    }
}

private data class SelectionAction(
    val kind: String,
    val course: SelectionCourse? = null,
    val klass: TeachingClass? = null,
    val chosen: ChosenCourse? = null,
)

@Composable
private fun SelectionContent(
    access: JwxtAccess,
    cookie: String,
    refreshToken: Int,
    initialUsername: String,
    initialPassword: String,
    rememberInitial: Boolean,
    onLoginSuccess: (String, String, Boolean, String) -> Unit,
    onGrabLogin: () -> Unit,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier,
    grabLoginContent: (@Composable () -> Unit)?,
) {
    val client = remember(access, cookie) { access.client(cookie) }
    val usingGrab = access.source == JwxtSource.Grab
    val args = JwxtPageArgs(refreshToken, initialUsername, initialPassword, rememberInitial,
        onLoginSuccess, onBack, onOpenWeb)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val feedback = rememberTransientFeedbackState()
    feedback.connectSnackbar(snackbar)
    val searchGate = remember { SelectionRequestGate() }
    val chosenGate = remember { SelectionRequestGate() }
    val operations = remember { SelectionOperationLock() }
    var active by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        onDispose {
            active = false
            searchGate.invalidate()
            chosenGate.invalidate()
        }
    }
    var loginRequired by remember { mutableStateOf(client == null) }
    var showLogin by remember { mutableStateOf(false) }
    var view by remember { mutableIntStateOf(0) }
    var keyword by remember { mutableStateOf("") }
    var tabs by remember { mutableStateOf(emptyList<SelectionTab>()) }
    var selectedTab by remember { mutableStateOf<SelectionTab?>(null) }
    var lines by remember { mutableStateOf(SelectionLines()) }
    var initialized by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf<DataState<SelectionStatus>>(DataState.Loading) }
    var chosen by remember { mutableStateOf<DataState<List<ChosenCourse>>>(DataState.Loading) }
    val collapsed = remember { mutableStateMapOf<List<String>, Boolean>() }
    var pending by remember { mutableStateOf<SelectionAction?>(null) }

    fun clearCourses() {
        searchGate.invalidate()
        search = DataState.Loading
        collapsed.clear()
        pending = null
        loading = false
    }

    suspend fun loadChosen() {
        val c = client ?: return
        val ticket = chosenGate.invalidate()
        try {
            val result = c.fetchChosen()
            if (active && chosenGate.current(ticket)) chosen = DataState.Ready(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (active && chosenGate.current(ticket)) {
                if (e is JwxtSessionExpiredException) loginRequired = true
                chosen = DataState.Failed(jwxtDataMessage(e, "已选课程没加载出来"))
            }
        }
    }

    suspend fun query(more: Boolean = false) {
        val c = client ?: return
        val previous: SelectionStatus? = (search as? DataState.Ready<SelectionStatus>)?.data
        if (more && (loading || previous?.hasMore != true)) return
        val page = if (more) previous!!.page + 1 else 1
        val requestedTab = selectedTab
        val requestedKeyword = keyword
        val ticket = searchGate.invalidate()
        loading = true
        if (!more) {
            search = DataState.Loading
            collapsed.clear()
        }
        try {
            var result = c.queryCourses(requestedKeyword.trim(), requestedTab, page)
            // 官方来源仍按原协议逐门取教学班；单门失败只影响该课，不拖垮整页。
            if (!usingGrab && result.courses.isNotEmpty()) {
                var failed = 0
                val detailed = result.courses.map { course ->
                    runCatching { c.classes(course) }.fold(
                        onSuccess = { course.copy(classes = it) },
                        onFailure = { e ->
                            if (e is CancellationException) throw e
                            failed++
                            course
                        },
                    )
                }
                result = result.copy(
                    courses = detailed,
                    message = if (failed > 0) {
                        result.message + "，$failed 门课教学班暂未加载"
                    } else {
                        result.message
                    },
                )
            }
            if (!active || !searchGate.current(ticket)) return
            search = DataState.Ready(if (more) result.copy(
                courses = mergeSelectionCourses(previous!!.courses, result.courses),
            ) else result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (active && searchGate.current(ticket)) {
                if (e is JwxtSessionExpiredException) loginRequired = true
                if (more && previous != null) {
                    search = DataState.Ready(previous)
                    feedback.show(jwxtDataMessage(e, "下一页没加载出来"))
                } else search = DataState.Failed(jwxtDataMessage(e, "课程没查出来"))
            }
        } finally {
            if (active && searchGate.current(ticket)) loading = false
        }
    }

    suspend fun initialize() {
        val c = client ?: return
        // 下拉刷新/重新进入时丢弃旧的入口页与 Display 上下文，避免沿用上一批次的开关字段。
        c.refreshSelectionContext()
        initialized = false
        clearCourses()
        chosenGate.invalidate()
        chosen = DataState.Loading
        tabs = emptyList()
        selectedTab = null
        try {
            val availableTabs = c.selectionTabs()
            val availableLines = c.selectionLines()
            if (!active) return
            tabs = availableTabs
            selectedTab = availableTabs.firstOrNull()
            lines = availableLines
            initialized = true
            query()
            loadChosen()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (active) {
                if (e is JwxtSessionExpiredException) loginRequired = true
                search = DataState.Failed(jwxtDataMessage(e, "选课信息没加载出来"))
            }
        }
    }

    fun switchLine(line: String) {
        if (working || loading || !initialized) return
        working = true
        pending = null
        scope.launch {
            try {
                operations.run {
                    val result = client?.selectLine(line) ?: return@run
                    if (!active) return@run
                    feedback.show(result.message)
                    if (result.success) {
                        clearCourses()
                        chosenGate.invalidate()
                        chosen = DataState.Loading
                        lines = SelectionLines()
                        initialize()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (active) {
                    if (e is JwxtSessionExpiredException) loginRequired = true
                    feedback.show(jwxtDataMessage(e, "线路没切换成功"))
                }
            } finally {
                if (active) working = false
            }
        }
    }

    fun perform(action: SelectionAction) {
        if (working || loading || !initialized) return
        working = true
        pending = null
        scope.launch {
            try {
                operations.run {
                    val c = client ?: return@run
                    val result = when (action.kind) {
                        "选课" -> c.choose(action.course!!, action.klass!!)
                        "退课" -> c.drop(action.chosen!!)
                        else -> c.createTask(action.course!!, action.klass!!)
                    }
                    if (!active) return@run
                    feedback.show(result.message)
                    if (CompletionRules.actionSucceeded(result.success)) {
                        val summary = when (action.kind) {
                            "选课" -> RecentCompletionSummary.JWXT_COURSE_CHOSEN
                            "退课" -> RecentCompletionSummary.JWXT_COURSE_DROPPED
                            else -> null
                        }
                        if (summary != null) RecentFeatureStore.get(context).recordCompletion(summary)
                        loadChosen()
                        query()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (active) {
                    if (e is JwxtSessionExpiredException) loginRequired = true
                    feedback.show(jwxtDataMessage(e, "${action.kind}失败"))
                }
            } finally {
                if (active) working = false
            }
        }
    }

    LaunchedEffect(client) { initialize() }
    JwxtPageScaffold(args, "选课", loading || working || !initialized,
        onRefresh = { if (!working) scope.launch { initialize() } }, snackbar = snackbar) { padding ->
        Column(modifier.fillMaxSize().padding(padding)) {
            if (loginRequired) {
                LoginRequired(args, if (usingGrab) "还没登录教务助手" else "还没登录教务系统",
                    onLogin = { if (usingGrab) onGrabLogin() else showLogin = true },
                    loginLabel = if (usingGrab) "登录教务助手" else "登录教务系统",
                    extra = if (usingGrab) grabLoginContent else null)
            } else {
                TabGroup(listOf("可选课程", "已选课程"), view, { view = it },
                    Modifier.padding(horizontal = Dimens.ScreenPadding), enabled = !working)
                if (lines.enabled) {
                    val options = listOf("auto") + lines.lines.map { it.tag }.distinct().filter { it != "auto" }
                    val current = lines.myLine.ifBlank { "auto" }
                    TabGroup(options.map { if (it == "auto") "自动线路" else it },
                        options.indexOf(current), { switchLine(options[it]) },
                        Modifier.padding(horizontal = Dimens.ScreenPadding, vertical = Dimens.SpaceSmall),
                        enabled = initialized && !working && !loading, scrollable = true)
                }
                if (view == 0) {
                    if (tabs.isNotEmpty()) TabGroup(tabs.map { it.name }, tabs.indexOf(selectedTab), { index ->
                        if (selectedTab != tabs[index]) {
                            selectedTab = tabs[index]
                            clearCourses()
                            scope.launch { query() }
                        }
                    }, Modifier.padding(horizontal = Dimens.ScreenPadding, vertical = Dimens.SpaceSmall),
                        enabled = !working && initialized, scrollable = true)
                    Row(Modifier.padding(Dimens.ScreenPadding), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSmall)) {
                        OutlinedTextField(keyword, {
                            // 输入时不立刻清空列表，点「查询」或切类型时才重置，避免列表变空白。
                            keyword = it
                        }, Modifier.weight(1f), enabled = !working && initialized,
                            label = { Text("课程名称或课程号") }, singleLine = true,
                            shape = MaterialTheme.shapes.large)
                        FilledTonalButton(onClick = { scope.launch { query() } },
                            enabled = initialized && !working) { Text("查询") }
                    }
                    when (val state = search) {
                        DataState.Loading -> if (loading || !initialized) LoadingBox(Modifier.weight(1f))
                        is DataState.Failed -> ErrorBox(state.message, {
                            scope.launch { if (initialized) query() else initialize() }
                        }, Modifier.weight(1f))
                        is DataState.Ready -> LazyColumn(Modifier.weight(1f),
                            contentPadding = PaddingValues(Dimens.ScreenPadding),
                            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceMedium)) {
                            if (state.data.message.isNotBlank()) item { Text(state.data.message) }
                            items(state.data.courses, key = { it.identity }) { course ->
                                SelectionCourseCard(course, collapsed[course.identity] != true,
                                    { collapsed[course.identity] = collapsed[course.identity] != true },
                                    enabled = !working && !loading && state.data.open,
                                    usingGrab = usingGrab,
                                    onChoose = { pending = SelectionAction("选课", course, it) },
                                    onTask = { pending = SelectionAction("创建抢课任务", course, it) })
                            }
                            if (state.data.hasMore) item {
                                FilledTonalButton(onClick = { scope.launch { query(true) } },
                                    enabled = !loading && !working) { Text("加载更多") }
                            }
                            if (loading) item { LoadingBox() }
                        }
                    }
                } else when (val state = chosen) {
                    DataState.Loading -> LoadingBox(Modifier.weight(1f))
                    is DataState.Failed -> ErrorBox(state.message, { scope.launch { loadChosen() } }, Modifier.weight(1f))
                    is DataState.Ready -> LazyColumn(Modifier.weight(1f),
                        contentPadding = PaddingValues(Dimens.ScreenPadding),
                        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceMedium)) {
                        if (state.data.isEmpty()) item { Text("还没有已选课程") }
                        items(state.data) { course ->
                            OutlinedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(Dimens.ScreenPadding)) {
                                    Text(course.name, style = MaterialTheme.typography.titleMedium)
                                    Text(listOf(course.time, course.place, course.teacher)
                                        .filter { it.isNotBlank() && it != "--" }.joinToString("\n"),
                                        style = MaterialTheme.typography.bodyMedium)
                                    TextButton(onClick = { pending = SelectionAction("退课", chosen = course) },
                                        enabled = !working && !loading && initialized) { Text("退课") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pending?.let { action ->
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text("${action.kind}？") },
            text = { Text(listOfNotNull(action.course?.name ?: action.chosen?.name,
                action.klass?.time, action.klass?.place,
                if (action.kind == "创建抢课任务") "任务将立即开始尝试选课，可在抢课任务中取消。" else null)
                .joinToString("\n")) },
            confirmButton = { TextButton(onClick = { perform(action) }, enabled = !working) { Text(action.kind) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("取消") } })
    }
    if (showLogin && !usingGrab) JwxtLoginDialog(access.officialUrl, initialUsername,
        initialPassword, rememberInitial, onDismiss = { showLogin = false },
        onLoggedIn = { user, password, remember, cookies ->
            showLogin = false
            onLoginSuccess(user, password, remember, cookies)
        }, onOpenWeb = { showLogin = false; onOpenWeb() })
}

@Composable
private fun SelectionCourseCard(
    course: SelectionCourse,
    expanded: Boolean,
    onExpand: () -> Unit,
    enabled: Boolean,
    usingGrab: Boolean,
    onChoose: (TeachingClass) -> Unit,
    onTask: (TeachingClass) -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(Dimens.ScreenPadding), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceSmall)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = onExpand), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(course.name, style = MaterialTheme.typography.titleMedium)
                    Text(listOf(course.code, course.credit.takeIf { it.isNotBlank() }?.let { "$it 学分" })
                        .filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall)
                }
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (expanded) "收起教学班" else "展开教学班")
            }
            if (expanded) {
                if (course.classes.isEmpty()) Text("没有可用教学班", style = MaterialTheme.typography.bodyMedium)
                course.classes.forEach { klass ->
                    HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
                        val details = listOf(klass.name, klass.teacher, klass.time, klass.place,
                            klass.campus, klass.weeks, klass.examTime.takeIf { it.isNotBlank() }?.let { "考试 $it" }.orEmpty(),
                            klass.teachingMode, klass.type, klass.nature)
                            .filter { it.isNotBlank() && it != "--" }.distinct()
                        details.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Text(when {
                            klass.capacity == 0 -> "不限额"
                            klass.selected != null && klass.capacity != null -> "${klass.selected}/${klass.capacity} 人"
                            else -> "人数未知"
                        }, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSmall),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (klass.canSelect) {
                                FilledTonalButton(onClick = { onChoose(klass) }, enabled = enabled) { Text("选课") }
                            } else {
                                Text("已满", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (usingGrab) {
                                    TextButton(onClick = { onTask(klass) }, enabled = enabled) { Text("创建抢课任务") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
