package com.sdmu.guanlitong.ui.jwxt

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.jwxt.AcademicCourse
import com.sdmu.guanlitong.data.jwxt.AcademicStatus
import com.sdmu.guanlitong.data.jwxt.CreditNode
import com.sdmu.guanlitong.data.jwxt.JwxtAccess
import com.sdmu.guanlitong.data.jwxt.JwxtAcademicParsing
import com.sdmu.guanlitong.data.jwxt.JwxtDataSource
import com.sdmu.guanlitong.data.jwxt.JwxtException
import com.sdmu.guanlitong.data.jwxt.JwxtFilters
import com.sdmu.guanlitong.data.jwxt.JwxtSemesters
import com.sdmu.guanlitong.data.jwxt.JwxtSessionExpiredException
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.jwxt.RetakeCourse
import com.sdmu.guanlitong.data.jwxt.RetakeOptions
import com.sdmu.guanlitong.data.jwxt.SelectOption
import com.sdmu.guanlitong.data.jwxt.StudentProfile
import com.sdmu.guanlitong.data.jwxt.TeachingPlanCourse
import com.sdmu.guanlitong.data.jwxt.TeachingPlanDetail
import com.sdmu.guanlitong.data.jwxt.TeachingPlanItem
import com.sdmu.guanlitong.data.jwxt.TextbookItem
import com.sdmu.guanlitong.data.jwxt.TextbookOptions
import com.sdmu.guanlitong.data.jwxt.WarningCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 教务二级页共用的登录参数，由 AppRoot 统一传入。 */
internal data class JwxtPageLogin(
    val refreshToken: Int,
    val initialUsername: String,
    val initialPassword: String,
    val rememberInitial: Boolean,
    val onLoginSuccess: (String, String, Boolean, String) -> Unit,
    val onGrabLogin: () -> Unit,
)

/**
 * 一个数据页的通用外壳：加载、失败重试、登录引导和登录弹窗都走这里，
 * 页面只负责在 [content] 里渲染已经拿到的数据。
 */
@Composable
internal fun <T> SimpleJwxtPage(
    title: String,
    access: JwxtAccess,
    login: JwxtPageLogin,
    state: DataState<T>,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val usingGrab = access.source == JwxtSource.Grab
    val snackbar = remember { SnackbarHostState() }
    var showLogin by remember { mutableStateOf(false) }
    val args = JwxtPageArgs(
        login.refreshToken, login.initialUsername, login.initialPassword, login.rememberInitial,
        login.onLoginSuccess, onBack, onOpenWeb,
    )
    val openLogin = { if (usingGrab) login.onGrabLogin() else showLogin = true }

    JwxtPageScaffold(
        args = args,
        title = title,
        refreshing = refreshing,
        onRefresh = onRefresh,
        snackbar = snackbar,
    ) { padding ->
        Box(modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                DataState.Loading -> LoadingBox()
                is DataState.Failed -> if (current.message.contains("登录")) {
                    LoginRequired(args, current.message, onLogin = openLogin)
                } else {
                    ErrorBox(current.message, onRetry = onRefresh)
                }
                is DataState.Ready -> content(current.data)
            }
        }
    }

    if (showLogin && !usingGrab) {
        JwxtLoginDialog(
            serviceUrl = access.officialUrl,
            initialUsername = login.initialUsername,
            initialPassword = login.initialPassword,
            rememberInitial = login.rememberInitial,
            onDismiss = { showLogin = false },
            onLoggedIn = { user, password, remember, cookies ->
                showLogin = false
                login.onLoginSuccess(user, password, remember, cookies)
            },
            onOpenWeb = { showLogin = false; onOpenWeb() },
        )
    }
}

/** 页面进入时的通用装载：来源缺失和未登录都给出可读的失败原因。 */
@Composable
private fun <T> LoadPage(
    access: JwxtAccess,
    refreshToken: Int,
    attempt: Int,
    hint: String,
    onState: (DataState<T>) -> Unit,
    onRefreshing: (Boolean) -> Unit,
    load: suspend (JwxtDataSource) -> T,
) {
    val origin = remember(access) { access.origin }
    val usingGrab = access.source == JwxtSource.Grab
    val cookie = remember(access, refreshToken, attempt) { access.cookie() }
    val client = remember(access, cookie) { access.client(cookie) }

    LaunchedEffect(access, refreshToken, attempt, cookie) {
        if (origin.isBlank()) {
            onState(DataState.Failed("这个数据来源暂时用不了"))
            return@LaunchedEffect
        }
        if (cookie.isBlank()) {
            onState(DataState.Failed(if (usingGrab) "还没登录抢课助手" else "还没登录教务系统"))
            return@LaunchedEffect
        }
        onRefreshing(true)
        onState(DataState.Loading)
        onState(
            try {
                val data = client?.let { load(it) } ?: throw JwxtException("数据来源不可用")
                DataState.Ready(data)
            } catch (e: CancellationException) {
                throw e
            } catch (e: JwxtSessionExpiredException) {
                DataState.Failed("登录已过期")
            } catch (e: Exception) {
                DataState.Failed(jwxtDataMessage(e, hint))
            },
        )
        onRefreshing(false)
    }
}

// ── 学业进度 ────────────────────────────────────────────────

@Composable
internal fun JwxtAcademicScreen(
    access: JwxtAccess,
    login: JwxtPageLogin,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var state by remember(access) { mutableStateOf<DataState<AcademicStatus>>(DataState.Loading) }
    var warningAttempt by remember { mutableIntStateOf(0) }
    var warnings by remember(access) { mutableStateOf<DataState<List<WarningCategory>>>(DataState.Loading) }
    // 刷新后旧明细不能继续展示，缓存跟着这次装载的源和轮次重建。
    val courses = remember(access, attempt) { mutableStateMapOf<String, DataState<List<AcademicCourse>>>() }
    val studentId = login.initialUsername

    LoadPage(access, login.refreshToken, attempt, "学业情况没加载出来",
        onState = { state = it }, onRefreshing = { refreshing = it }) {
        it.fetchAcademicStatus(studentId)
    }

    // 预警是附加信息：失败只在页面下方提示，不影响上面的学业数据。
    LaunchedEffect(access, login.refreshToken, warningAttempt, attempt) {
        warnings = DataState.Loading
        warnings = try {
            val client = access.client(access.cookie()) ?: throw JwxtException("数据来源不可用")
            DataState.Ready(withContext(Dispatchers.IO) { client.fetchAcademicWarning(studentId) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DataState.Failed(jwxtDataMessage(e, "学业预警没加载出来"))
        }
    }

    SimpleJwxtPage(
        title = "学业进度",
        access = access,
        login = login,
        state = state,
        refreshing = refreshing,
        onRefresh = { attempt++ },
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        modifier = modifier,
    ) { status ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { AcademicHeader(status, studentId) }
            item { SectionTitle("培养方案完成度") }
            items(status.nodes) { node ->
                CreditNodeCard(
                    node = node,
                    depth = 0,
                    courses = courses,
                    loadCourses = { target ->
                        if (courses[target.id] !is DataState.Loading) {
                            courses[target.id] = DataState.Loading
                            scope.launch {
                                courses[target.id] = try {
                                    val client = access.client(access.cookie())
                                        ?: throw JwxtException("数据来源不可用")
                                    DataState.Ready(
                                        withContext(Dispatchers.IO) {
                                            client.fetchAcademicCourses(studentId, target.id).courses
                                        },
                                    )
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    DataState.Failed(jwxtDataMessage(e, "课程明细没加载出来"))
                                }
                            }
                        }
                    },
                )
            }
            item { SectionTitle("学业预警") }
            item { WarningSection(warnings, onRetry = { warningAttempt++ }) }
        }
    }
}

@Composable
private fun AcademicHeader(status: AcademicStatus, studentId: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    )) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    status.studentName.ifBlank { "学业情况" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                if (studentId.isNotBlank()) {
                    Text(
                        JwxtAcademicParsing.maskId(studentId),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "GPA ${status.gpa.ifBlank { "--" }}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(12.dp))
            val ratio = if (status.totalRequired > 0) {
                (status.totalEarned / status.totalRequired).toFloat().coerceIn(0f, 1f)
            } else 0f
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            )
            Spacer(Modifier.height(8.dp))
            Row {
                Text(
                    "已获 ${formatCredit(status.totalEarned)} / 要求 ${formatCredit(status.totalRequired)} 学分",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${(ratio * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (status.statTime.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "统计时间 ${status.statTime}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CreditNodeCard(
    node: CreditNode,
    depth: Int,
    courses: MutableMap<String, DataState<List<AcademicCourse>>>,
    loadCourses: (CreditNode) -> Unit,
) {
    var expanded by rememberSaveable(node.id) { mutableStateOf(false) }
    val ratio = if (node.required > 0) (node.earned / node.required).toFloat().coerceIn(0f, 1f) else 0f
    Card(
        Modifier.fillMaxWidth().padding(start = (depth * 14).dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable {
                    expanded = !expanded
                    if (expanded && node.id !in courses) loadCourses(node)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(node.name, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "已获 ${formatCredit(node.earned)} / 要求 ${formatCredit(node.required)} · ${(ratio * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.outline,
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
            if (expanded) {
                node.children.forEach { child ->
                    Spacer(Modifier.height(8.dp))
                    CreditNodeCard(child, depth + 1, courses, loadCourses)
                }
                Spacer(Modifier.height(8.dp))
                when (val detail = courses[node.id]) {
                    null, DataState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("正在加载课程", style = MaterialTheme.typography.bodySmall)
                    }
                    is DataState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            detail.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { courses.remove(node.id); loadCourses(node) }) { Text("重试") }
                    }
                    is DataState.Ready -> if (detail.data.isEmpty()) {
                        Text(
                            "这个类别还没有课程",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        detail.data.forEach { AcademicCourseRow(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AcademicCourseRow(course: AcademicCourse) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                course.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(course.nature, course.credit.takeIf { it.isNotBlank() }?.let { "$it 学分" }, course.semester)
                    .filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            course.score.ifBlank { "--" },
            style = MaterialTheme.typography.bodyMedium,
            color = if (course.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun WarningSection(state: DataState<List<WarningCategory>>, onRetry: () -> Unit) {
    when (state) {
        DataState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("正在加载预警", style = MaterialTheme.typography.bodySmall)
        }
        is DataState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                state.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) { Text("重试") }
        }
        is DataState.Ready -> if (state.data.isEmpty()) {
            Text(
                "没有学业预警",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.data.forEach { category ->
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    )) {
                        Column(Modifier.padding(14.dp)) {
                            Text(category.name, style = MaterialTheme.typography.bodyLarge)
                            if (category.requiredCredit.isNotBlank()) {
                                Text(
                                    "要求学分 ${category.requiredCredit}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            category.courses.forEach { course ->
                                Spacer(Modifier.height(6.dp))
                                Row {
                                    Text(
                                        course.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        listOf(course.status, course.score.takeIf { it.isNotBlank() }?.let { "$it 分" })
                                            .filterNotNull().filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── 重修课程 ────────────────────────────────────────────────

@Composable
internal fun JwxtRetakeScreen(
    access: JwxtAccess,
    login: JwxtPageLogin,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var options by remember(access) { mutableStateOf(RetakeOptions()) }
    var items by remember(access) { mutableStateOf<List<RetakeCourse>>(emptyList()) }
    var total by remember(access) { mutableIntStateOf(0) }
    var page by remember(access) { mutableIntStateOf(1) }
    var loadingMore by remember(access) { mutableStateOf(false) }
    var state by remember(access) { mutableStateOf<DataState<Unit>>(DataState.Loading) }
    var year by rememberSaveable { mutableStateOf("") }
    var term by rememberSaveable { mutableStateOf("") }
    var department by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("") }

    val origin = remember(access) { access.origin }
    val usingGrab = access.source == JwxtSource.Grab

    LaunchedEffect(access, login.refreshToken, attempt) {
        if (origin.isBlank()) { state = DataState.Failed("这个数据来源暂时用不了"); return@LaunchedEffect }
        if (access.cookie().isBlank()) {
            state = DataState.Failed(if (usingGrab) "还没登录抢课助手" else "还没登录教务系统")
            return@LaunchedEffect
        }
        refreshing = true
        state = DataState.Loading
        state = try {
            val client = access.client(access.cookie()) ?: throw JwxtException("数据来源不可用")
            // 每次刷新都重新取当前页；只有服务端给了选项的维度才带上参数，其余维度留给本地筛选。
            val (fetchedOptions, first) = withContext(Dispatchers.IO) {
                val fetchedOptions = client.fetchRetakeOptions()
                val query = JwxtFilters.retakeQuery(year, term, department, category, fetchedOptions)
                fetchedOptions to client.fetchRetakeCourses(
                    query.year, query.term, query.department, query.category, 1,
                )
            }
            options = fetchedOptions
            items = first.items
            total = first.total
            page = 1
            DataState.Ready(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: JwxtSessionExpiredException) {
            DataState.Failed("登录已过期")
        } catch (e: Exception) {
            DataState.Failed(jwxtDataMessage(e, "重修课程没加载出来"))
        } finally {
            refreshing = false
        }
    }

    SimpleJwxtPage(
        title = "重修课程",
        access = access,
        login = login,
        state = state,
        refreshing = refreshing,
        onRefresh = { attempt++ },
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        modifier = modifier,
    ) {
        val years = JwxtFilters.retakeYears(options, items)
        val terms = JwxtFilters.retakeTerms(options, items)
        val departments = JwxtFilters.retakeDepartments(options, items)
        val categories = JwxtFilters.retakeCategories(options, items)
        val shown = items.filter {
            JwxtFilters.retakeMatches(it, year, term, department, category, options)
        }
        // 只有来源真的给了服务端选项才重新查询；本地回退的显示值不能当 xnm/xqm 发给服务端。
        fun reselect(serverSide: Boolean, change: () -> Unit) {
            change()
            if (serverSide) attempt++
        }
        Column(Modifier.fillMaxSize()) {
            FilterRow("学年", years, year) { reselect(options.years.isNotEmpty()) { year = it } }
            FilterRow("学期", terms, term) { reselect(options.terms.isNotEmpty()) { term = it } }
            FilterRow("开课部门", departments, department) {
                reselect(options.departments.isNotEmpty()) { department = it }
            }
            FilterRow("课程类别", categories, category) {
                reselect(options.categories.isNotEmpty()) { category = it }
            }
            Text(
                "只读查询，报名请到教务系统",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (shown.isEmpty()) {
                    item {
                        Text(
                            "没有符合条件的重修课程",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                } else {
                    items(shown) { RetakeCard(it) }
                }
                // 本地筛选把当前页筛空时，只要服务端还有数据就仍然可以继续加载。
                if (JwxtFilters.canLoadMore(items.size, total)) {
                    item {
                        TextButton(onClick = { if (!loadingMore) loadingMore = true }) {
                            Text("加载更多")
                        }
                    }
                }
            }
            LaunchedEffect(loadingMore) {
                if (!loadingMore) return@LaunchedEffect
                try {
                    val client = access.client(access.cookie()) ?: return@LaunchedEffect
                    val next = withContext(Dispatchers.IO) {
                        // 加载更多和首次查询用同一套映射：没有服务端选项的维度不传参数。
                        val query = JwxtFilters.retakeQuery(year, term, department, category, options)
                        client.fetchRetakeCourses(
                            query.year, query.term, query.department, query.category, page + 1,
                        )
                    }
                    items = items + next.items
                    total = next.total
                    page += 1
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 加载更多失败保留已有结果，用户可以再点一次。
                } finally {
                    loadingMore = false
                }
            }
        }
    }
}

@Composable
private fun FilterRow(
    label: String,
    options: List<com.sdmu.guanlitong.data.jwxt.SelectOption>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    if (options.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            FilterChip(selected = selected.isBlank(), onClick = { onSelect("") }, label = { Text("全部") })
        }
        items(options) { option ->
            FilterChip(
                selected = selected == option.value,
                onClick = { onSelect(option.value) },
                label = { Text(option.label) },
            )
        }
    }
}

@Composable
private fun RetakeCard(course: RetakeCourse) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    )) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    course.name.ifBlank { course.code },
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                if (course.credit.isNotBlank()) {
                    Text(course.credit + " 学分", style = MaterialTheme.typography.labelMedium)
                }
            }
            val meta = listOf(
                course.code.takeIf { it.isNotBlank() }?.let { "课程号 $it" },
                course.department.ifBlank { null },
                course.category.ifBlank { null },
                course.term.ifBlank { null },
            ).filterNotNull()
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    meta.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val schedule = listOf(course.teacher, course.time, course.place).filter { it.isNotBlank() }
            if (schedule.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(schedule.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
            if (course.status.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(course.status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

// ── 教学计划 ────────────────────────────────────────────────

@Composable
internal fun JwxtTeachingPlanScreen(
    access: JwxtAccess,
    login: JwxtPageLogin,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var state by remember(access) { mutableStateOf<DataState<List<TeachingPlanItem>>>(DataState.Loading) }
    // 刷新后重新取明细，避免同一个计划 ID 一直显示上次的内容。
    val details = remember(access, attempt) {
        mutableStateMapOf<String, DataState<TeachingPlanDetail>>()
    }

    LoadPage(access, login.refreshToken, attempt, "教学计划没加载出来",
        onState = { state = it }, onRefreshing = { refreshing = it }) {
        it.fetchTeachingPlans()
    }

    SimpleJwxtPage(
        title = "教学计划",
        access = access,
        login = login,
        state = state,
        refreshing = refreshing,
        onRefresh = { attempt++ },
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        modifier = modifier,
    ) { plans ->
        if (plans.isEmpty()) {
            Text(
                "没有查到执行计划",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
            return@SimpleJwxtPage
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(plans) { plan ->
                TeachingPlanCard(
                    plan = plan,
                    detail = details[plan.id],
                    onExpand = {
                        if (details[plan.id] == null || details[plan.id] is DataState.Failed) {
                            details[plan.id] = DataState.Loading
                            scope.launch {
                                details[plan.id] = try {
                                    val client = access.client(access.cookie())
                                        ?: throw JwxtException("数据来源不可用")
                                    DataState.Ready(
                                        withContext(Dispatchers.IO) { client.fetchTeachingPlanDetail(plan.id) },
                                    )
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    DataState.Failed(jwxtDataMessage(e, "教学计划明细没加载出来"))
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TeachingPlanCard(
    plan: TeachingPlanItem,
    detail: DataState<TeachingPlanDetail>?,
    onExpand: () -> Unit,
) {
    var expanded by rememberSaveable(plan.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    )) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable {
                    expanded = !expanded
                    if (expanded) onExpand()
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        plan.major.ifBlank { "执行计划" },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    val meta = listOf(
                        plan.grade.takeIf { it.isNotBlank() }?.let { "$it 级" },
                        plan.years.takeIf { it.isNotBlank() }?.let { "$it 年" },
                        plan.courseCount.takeIf { it.isNotBlank() }?.let { "$it 门课" },
                        plan.majorNo.takeIf { it.isNotBlank() },
                    ).filterNotNull()
                    if (meta.isNotEmpty()) {
                        Text(
                            meta.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.outline,
                )
            }
            if (!expanded) return@Column
            Spacer(Modifier.height(8.dp))
            when (detail) {
                null, DataState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("正在加载执行计划", style = MaterialTheme.typography.bodySmall)
                }
                is DataState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        detail.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onExpand) { Text("重试") }
                }
                is DataState.Ready -> {
                    if (detail.data.requirements.isNotEmpty()) {
                        Text("课程要求", style = MaterialTheme.typography.labelLarge)
                        detail.data.requirements.forEach { PlanRequirement(it, 0) }
                        Spacer(Modifier.height(8.dp))
                    }
                    // 执行计划里的课程自带教学学年/学期，按它们筛出某一学期要上的课。
                    var yearFilter by rememberSaveable(plan.id) { mutableStateOf("") }
                    var termFilter by rememberSaveable(plan.id + "term") { mutableStateOf("") }
                    val years = detail.data.courses.map { it.year }.filter { it.isNotBlank() }.distinct()
                    val terms = detail.data.courses.map { it.term }.filter { it.isNotBlank() }.distinct()
                    val shownCourses = detail.data.courses.filter { course ->
                        (yearFilter.isBlank() || course.year == yearFilter) &&
                            (termFilter.isBlank() || course.term == termFilter)
                    }
                    if (years.isNotEmpty()) {
                        FilterRow("学年", years.map { SelectOption(it, it) }, yearFilter) { yearFilter = it }
                    }
                    if (terms.isNotEmpty()) {
                        FilterRow("学期", terms.map { SelectOption(it, it) }, termFilter) { termFilter = it }
                    }
                    Text(
                        "课程列表（${shownCourses.size}）",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    shownCourses.forEach { PlanCourseRow(it) }
                }
            }
        }
    }
}

@Composable
private fun PlanRequirement(node: CreditNode, depth: Int) {
    Column(Modifier.padding(start = (depth * 12).dp, top = 4.dp)) {
        Text(
            "${node.name}：${formatCredit(node.earned)} / ${formatCredit(node.required)} 学分",
            style = MaterialTheme.typography.bodySmall,
        )
        node.children.forEach { PlanRequirement(it, depth + 1) }
    }
}

@Composable
private fun PlanCourseRow(course: TeachingPlanCourse) {
    Column(Modifier.padding(vertical = 5.dp)) {
        Row {
            Text(
                course.name.ifBlank { course.code },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (course.credit.isNotBlank()) {
                Text(course.credit + " 学分", style = MaterialTheme.typography.labelSmall)
            }
        }
        val meta = listOf(
            course.nature, course.category, course.department,
            listOf(course.year, course.term).filter { it.isNotBlank() }.joinToString(" "),
        ).filter { it.isNotBlank() }
        if (meta.isNotEmpty()) {
            Text(
                meta.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        course.extras.take(4).forEach { (label, value) ->
            Text(
                "$label：$value",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ── 教材明细 ────────────────────────────────────────────────

@Composable
internal fun JwxtTextbookScreen(
    access: JwxtAccess,
    login: JwxtPageLogin,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var options by remember(access) { mutableStateOf(TextbookOptions()) }
    var items by remember(access) { mutableStateOf<List<TextbookItem>>(emptyList()) }
    var total by remember(access) { mutableIntStateOf(0) }
    var page by remember(access) { mutableIntStateOf(1) }
    var loadingMore by remember(access) { mutableStateOf(false) }
    var state by remember(access) { mutableStateOf<DataState<Unit>>(DataState.Loading) }
    var year by rememberSaveable { mutableStateOf("") }
    var term by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }

    val origin = remember(access) { access.origin }
    val usingGrab = access.source == JwxtSource.Grab

    LaunchedEffect(access, login.refreshToken, attempt) {
        if (origin.isBlank()) { state = DataState.Failed("这个数据来源暂时用不了"); return@LaunchedEffect }
        if (access.cookie().isBlank()) {
            state = DataState.Failed(if (usingGrab) "还没登录抢课助手" else "还没登录教务系统")
            return@LaunchedEffect
        }
        refreshing = true
        state = DataState.Loading
        state = try {
            val client = access.client(access.cookie()) ?: throw JwxtException("数据来源不可用")
            val (fetchedOptions, first) = withContext(Dispatchers.IO) {
                client.fetchTextbookOptions() to client.fetchTextbooks(year, term, status, 1)
            }
            options = fetchedOptions
            items = first.items
            total = first.total
            page = 1
            DataState.Ready(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: JwxtSessionExpiredException) {
            DataState.Failed("登录已过期")
        } catch (e: Exception) {
            DataState.Failed(jwxtDataMessage(e, "教材明细没加载出来"))
        } finally {
            refreshing = false
        }
    }

    SimpleJwxtPage(
        title = "教材明细",
        access = access,
        login = login,
        state = state,
        refreshing = refreshing,
        onRefresh = { attempt++ },
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        modifier = modifier,
    ) {
        val years = JwxtFilters.textbookYears(options, items)
        val terms = JwxtFilters.textbookTerms(options, items)
        val semesterOptions = JwxtSemesters.optionsOf(years, terms)
        val selectedSemester =
            if (year.isBlank() && term.isBlank()) "" else JwxtSemesters.key(year, term)
        val shown = items.filter { JwxtFilters.textbookMatches(it, year, term, status, options) }
        Column(Modifier.fillMaxSize()) {
            // 学年与学期合成一个学期控件；有服务端选项时切换重新查询，本地回退只筛不发参数。
            JwxtSemesterTabs(
                options = semesterOptions,
                selected = selectedSemester,
                onSelect = { value ->
                    val (newYear, newTerm) = JwxtSemesters.query(value)
                    year = newYear
                    term = newTerm
                    if (options.years.isNotEmpty()) attempt++
                },
            )
            // 选用状态是两种来源都支持的接口参数，任何时候改都重新查询。
            FilterRow(
                "选用状态",
                listOf(SelectOption("1", "已选"), SelectOption("0", "未选")),
                status,
            ) { newStatus -> status = newStatus; attempt++ }
            Text(
                "只读查询，选教材请到教务系统",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (shown.isEmpty()) {
                    item {
                        Text(
                            "没有符合条件的教材",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                } else {
                    items(shown) { TextbookCard(it) }
                }
                // 本地筛选把当前页筛空时，服务端还有数据就仍然可以继续加载。
                if (JwxtFilters.canLoadMore(items.size, total)) {
                    item {
                        TextButton(onClick = { if (!loadingMore) loadingMore = true }) { Text("加载更多") }
                    }
                }
            }
            LaunchedEffect(loadingMore) {
                if (!loadingMore) return@LaunchedEffect
                try {
                    val client = access.client(access.cookie()) ?: return@LaunchedEffect
                    val next = withContext(Dispatchers.IO) {
                        client.fetchTextbooks(year, term, status, page + 1)
                    }
                    items = items + next.items
                    total = next.total
                    page += 1
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 保留已有结果，用户可以再点一次。
                } finally {
                    loadingMore = false
                }
            }
        }
    }
}

@Composable
private fun TextbookCard(item: TextbookItem) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    )) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.name.ifBlank { "未命名教材" },
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                if (item.selected.isNotBlank()) {
                    Text(
                        item.selected,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            val meta = listOf(item.author, item.publisher, item.edition).filter { it.isNotBlank() }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    meta.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val detail = listOf(
                item.course.takeIf { it.isNotBlank() }?.let { "课程 $it" },
                item.isbn.takeIf { it.isNotBlank() }?.let { "ISBN $it" },
                item.price.takeIf { it.isNotBlank() }?.let { "¥$it" },
            ).filterNotNull()
            if (detail.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(detail.joinToString(" · "), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

// ── 个人信息 ────────────────────────────────────────────────

@Composable
internal fun JwxtProfileScreen(
    access: JwxtAccess,
    login: JwxtPageLogin,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var state by remember(access) { mutableStateOf<DataState<StudentProfile>>(DataState.Loading) }

    LoadPage(access, login.refreshToken, attempt, "个人信息没加载出来",
        onState = { state = it }, onRefreshing = { refreshing = it }) {
        it.fetchStudentProfile()
    }

    SimpleJwxtPage(
        title = "个人信息",
        access = access,
        login = login,
        state = state,
        refreshing = refreshing,
        onRefresh = { attempt++ },
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        modifier = modifier,
    ) { profile ->
        if (profile.groups.isEmpty()) {
            Text(
                "教务系统没有返回个人信息",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
            return@SimpleJwxtPage
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(profile.groups) { group ->
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )) {
                    Column(Modifier.padding(14.dp)) {
                        Text(group.title, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        group.fields.forEach { field ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text(
                                    field.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(96.dp),
                                )
                                Text(
                                    field.value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── 小工具 ──────────────────────────────────────────────────

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
}

private fun formatCredit(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format("%.1f", value)
