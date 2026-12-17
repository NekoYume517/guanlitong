package com.sdmu.guanlitong.ui.dpxt

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.dpxt.DpxtClient
import com.sdmu.guanlitong.data.dpxt.DpxtCourse
import com.sdmu.guanlitong.data.dpxt.DpxtException
import com.sdmu.guanlitong.data.dpxt.DpxtScoring
import com.sdmu.guanlitong.data.dpxt.DpxtSemester
import com.sdmu.guanlitong.data.dpxt.DpxtTask
import com.sdmu.guanlitong.data.jwxt.SelectOption
import com.sdmu.guanlitong.data.sdgy.SdgyWebAuth
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.CenteredMessage
import com.sdmu.guanlitong.ui.components.LoginRequired
import com.sdmu.guanlitong.ui.jwxt.JwxtSemesterTabs
import com.sdmu.guanlitong.ui.sdgy.SdgyScaffold
import com.sdmu.guanlitong.ui.sdgy.rememberSdgyRepository
import com.sdmu.guanlitong.ui.sdgy.sdgyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * 督评评教原生页。
 *
 * 流程：山管免密登录 → springboard("dpxt") 换票 → 无界面 WebView 拦 `/api/yidongduan`
 * 拿 JWT → 拉任务/课程 → 选课 + 评分 → 二次确认后逐门提交并回报结果。
 *
 * 未登录山管时走统一登录门；督评系统在校园内网，连不上时明确提示连接校园网。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DpxtEvalScreen(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    /** 打开内置网页页（复用山管 WebView 免登），参数为换票地址。 */
    onOpenBrowser: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = rememberSdgyRepository()
    val accountStore = remember(context) { AccountStore(context) }
    val accounts by accountStore.accounts.collectAsState()
    val loggedIn = accounts["sdgy"]?.loggedIn == true
    val scope = rememberCoroutineScope()

    var semester by rememberSaveable { mutableStateOf(DpxtSemester.current()) }
    var jwt by remember { mutableStateOf<String?>(null) }
    var springboardUrl by remember { mutableStateOf("") }
    var catcher by remember { mutableStateOf<CatcherRequest?>(null) }
    var acquiring by remember { mutableStateOf(false) }
    var acquireError by remember { mutableStateOf<String?>(null) }
    var tokenRetry by remember { mutableIntStateOf(0) }

    var tasks by remember { mutableStateOf<List<DpxtTask>>(emptyList()) }
    var selectedTaskId by remember { mutableStateOf<String?>(null) }
    var courses by remember { mutableStateOf<List<DpxtCourse>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(false) }
    var loadingCourses by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    var scoringDraft by remember { mutableStateOf<List<Int>?>(null) }
    var confirming by remember { mutableStateOf<List<Int>?>(null) }
    var batch by remember { mutableStateOf<BatchState?>(null) }
    var resultDialog by remember { mutableStateOf<List<BatchItem>?>(null) }

    // 退出登录后清空所有会话态。
    LaunchedEffect(loggedIn) {
        if (!loggedIn) {
            jwt = null
            catcher = null
            acquiring = false
            acquireError = null
            batch = null
        }
    }

    // 登录后用山管免密换票，准备无界面 WebView 去拿 JWT。
    LaunchedEffect(loggedIn, tokenRetry) {
        if (!loggedIn) return@LaunchedEffect
        acquiring = true
        acquireError = null
        catcher = null
        try {
            val request = withContext(Dispatchers.IO) {
                repository.call(forceCheck = true) { client ->
                    CatcherRequest(
                        springboardUrl = client.springboardUrl("dpxt"),
                        auth = client.webAuth(),
                    )
                }
            }
            springboardUrl = request.springboardUrl
            catcher = request
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            acquireError = e.sdgyMessage()
            acquiring = false
        }
    }

    // JWT 就绪后拉任务。
    LaunchedEffect(jwt, semester, reload) {
        val token = jwt ?: return@LaunchedEffect
        loading = true
        error = null
        try {
            val list = withContext(Dispatchers.IO) { DpxtClient(token).tasks(semester) }
            tasks = list
            selectedTaskId = list.firstOrNull { it.pending > 0 }?.taskId
                ?: list.firstOrNull()?.taskId
        } catch (e: CancellationException) {
            throw e
        } catch (e: DpxtException) {
            if (e.kind == DpxtException.Kind.TokenExpired) {
                jwt = null
                tokenRetry++
            } else {
                error = e.dpxtMessage()
            }
        } catch (e: Throwable) {
            error = e.dpxtMessage()
        } finally {
            loading = false
        }
    }

    // 选中任务后拉课程，默认勾选全部未评课程。
    LaunchedEffect(jwt, semester, selectedTaskId, reload) {
        val token = jwt ?: return@LaunchedEffect
        val taskId = selectedTaskId ?: return@LaunchedEffect
        loadingCourses = true
        error = null
        try {
            val list = withContext(Dispatchers.IO) { DpxtClient(token).courses(taskId, semester) }
            courses = list
            selected = list.filter { !it.rated }.map { it.xspjId }.toSet()
        } catch (e: CancellationException) {
            throw e
        } catch (e: DpxtException) {
            if (e.kind == DpxtException.Kind.TokenExpired) {
                jwt = null
                tokenRetry++
            } else {
                error = e.dpxtMessage()
            }
        } catch (e: Throwable) {
            error = e.dpxtMessage()
        } finally {
            loadingCourses = false
        }
    }

    /** 从当前进度继续提交；暂停后再次调用即可继续剩余课程。 */
    fun launchBatch() {
        val token = jwt ?: return
        val current = batch ?: return
        if (current.running) return
        batch = current.copy(running = true, pauseRequested = false)
        scope.launch {
            val api = DpxtClient(token)
            while (true) {
                val state = batch ?: return@launch
                if (state.pauseRequested) break
                val course = state.remaining.firstOrNull() ?: break
                val scores = state.scores
                val (item, expired) = withContext(Dispatchers.IO) {
                    try {
                        val ok = api.submit(course, scores, semester)
                        BatchItem(
                            course,
                            if (ok) BatchOutcome.Success else BatchOutcome.Failed,
                        ) to false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DpxtException) {
                        if (e.kind == DpxtException.Kind.TokenExpired) {
                            BatchItem(course, BatchOutcome.NotSubmitted) to true
                        } else {
                            BatchItem(course, BatchOutcome.Failed) to false
                        }
                    } catch (e: Throwable) {
                        BatchItem(course, BatchOutcome.Failed) to false
                    }
                }
                val latest = batch ?: return@launch
                batch = latest.copy(
                    results = latest.results + item,
                    tokenExpired = latest.tokenExpired || expired,
                )
                if (expired) break
            }
            val finalState = batch ?: return@launch
            when {
                finalState.tokenExpired -> {
                    resultDialog = finalState.courses.map { course ->
                        finalState.results.firstOrNull { it.course.xspjId == course.xspjId }
                            ?: BatchItem(course, BatchOutcome.NotSubmitted)
                    }
                    batch = null
                    jwt = null
                    tokenRetry++
                    acquireError = "提交时登录态失效，剩余课程请重试"
                }

                finalState.remaining.isEmpty() -> {
                    resultDialog = finalState.courses.map { course ->
                        finalState.results.first { it.course.xspjId == course.xspjId }
                    }
                    batch = null
                    reload++
                }

                // 用户点了暂停：保留进度与选择，等待「继续提交」。
                else -> batch = finalState.copy(running = false, pauseRequested = false)
            }
        }
    }

    fun startNewBatch(scores: List<Int>) {
        val target = courses.filter { !it.rated && it.xspjId in selected }
        if (target.isEmpty() || batch != null) return
        batch = BatchState(scores = scores, courses = target)
        launchBatch()
    }

    fun stopBatch() {
        val current = batch ?: return
        if (current.running) return
        resultDialog = current.courses.map { course ->
            current.results.firstOrNull { it.course.xspjId == course.xspjId }
                ?: BatchItem(course, BatchOutcome.NotSubmitted)
        }
        batch = null
        reload++
    }

    val submitting = batch?.running == true

    SdgyScaffold(
        title = "督评评教",
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(
                onClick = {
                    val target = springboardUrl
                    if (target.isNotBlank()) onOpenBrowser(target)
                },
                enabled = springboardUrl.isNotBlank(),
            ) {
                Icon(Icons.Outlined.OpenInBrowser, contentDescription = "浏览器打开")
            }
            if (jwt != null) {
                IconButton(onClick = { reload++ }, enabled = !loading && batch == null) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                !loggedIn -> LoginRequired(
                    onLogin = onOpenAccount,
                    modifier = Modifier.fillMaxSize(),
                    serviceId = "sdgy",
                )

                jwt == null -> {
                    catcher?.let { request ->
                        DpxtTokenCatcher(
                            springboardUrl = request.springboardUrl,
                            auth = request.auth,
                            onToken = {
                                jwt = it
                                catcher = null
                                acquiring = false
                            },
                            onError = {
                                acquireError = it
                                catcher = null
                                acquiring = false
                            },
                        )
                    }
                    if (acquireError != null) {
                        CenteredMessage(
                            text = acquireError.orEmpty(),
                            modifier = Modifier.fillMaxSize(),
                            onRetry = {
                                acquireError = null
                                catcher = null
                                tokenRetry++
                            },
                        )
                    } else {
                        CenteredLoading(Modifier.fillMaxSize(), "正在获取督评登录态…")
                    }
                }

                else -> DpxtBody(
                    semester = semester,
                    onSemesterChange = { semester = it },
                    tasks = tasks,
                    selectedTaskId = selectedTaskId,
                    onTaskSelect = { selectedTaskId = it },
                    courses = courses,
                    selected = selected,
                    onToggleCourse = { id ->
                        selected = if (id in selected) selected - id else selected + id
                    },
                    toggleEnabled = batch == null,
                    loading = loading || loadingCourses,
                    error = error,
                    onRetry = { error = null; reload++ },
                    batch = batch,
                    onPauseBatch = { batch = batch?.copy(pauseRequested = true) },
                    onResumeBatch = { launchBatch() },
                    onStopBatch = { stopBatch() },
                    onSubmitClick = { scoringDraft = DpxtScoring.full() },
                )
            }
        }
    }

    // 评分策略弹层。
    scoringDraft?.let { initial ->
        DpxtScoringSheet(
            initial = initial,
            courseCount = courses.count { !it.rated && it.xspjId in selected },
            onDismiss = { scoringDraft = null },
            onConfirm = { scores ->
                scoringDraft = null
                confirming = scores
            },
        )
    }

    // 二次确认后才能提交（写操作）。
    confirming?.let { scores ->
        val count = courses.count { !it.rated && it.xspjId in selected }
        val total = DpxtScoring.total(scores)
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text("确认提交评教") },
            text = {
                Text(
                    "将给 $count 门课程提交评教，每门总分 $total/${DpxtScoring.FULL_SCORE} 分。\n提交后不可修改，请确认。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val scoresToSubmit = scores
                        confirming = null
                        startNewBatch(scoresToSubmit)
                    },
                ) { Text("确认提交") }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("取消") } },
        )
    }

    resultDialog?.let { list ->
        DpxtResultDialog(list = list, onDismiss = { resultDialog = null })
    }
}

private data class CatcherRequest(
    val springboardUrl: String,
    val auth: SdgyWebAuth,
)

private enum class BatchOutcome { Success, Failed, NotSubmitted }

private data class BatchItem(val course: DpxtCourse, val outcome: BatchOutcome)

/** 一次批量提交的进度；暂停后保留 results，可继续提交剩余课程。 */
private data class BatchState(
    val scores: List<Int>,
    val courses: List<DpxtCourse>,
    val results: List<BatchItem> = emptyList(),
    val running: Boolean = false,
    val pauseRequested: Boolean = false,
    val tokenExpired: Boolean = false,
) {
    val total: Int get() = courses.size
    val done: Int get() = results.size
    val remaining: List<DpxtCourse>
        get() {
            val finished = results.map { it.course.xspjId }.toSet()
            return courses.filterNot { it.xspjId in finished }
        }
    val paused: Boolean get() = !running && !tokenExpired && remaining.isNotEmpty()
}

@Composable
private fun DpxtBody(
    semester: String,
    onSemesterChange: (String) -> Unit,
    tasks: List<DpxtTask>,
    selectedTaskId: String?,
    onTaskSelect: (String) -> Unit,
    courses: List<DpxtCourse>,
    selected: Set<String>,
    onToggleCourse: (String) -> Unit,
    toggleEnabled: Boolean,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    batch: BatchState?,
    onPauseBatch: () -> Unit,
    onResumeBatch: () -> Unit,
    onStopBatch: () -> Unit,
    onSubmitClick: () -> Unit,
) {
    val unrated = courses.count { !it.rated }
    // 统一学期控件：以真实当前学期为锚点，包含前后若干学期。
    val semesterOptions = remember(semester) {
        val base = DpxtSemester.optionsAround(DpxtSemester.current())
            .map { (code, label) -> SelectOption(code, label) }
        if (base.any { it.value == semester }) {
            base
        } else {
            listOf(SelectOption(semester, DpxtSemester.label(semester))) + base
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            JwxtSemesterTabs(
                options = semesterOptions,
                selected = semester,
                onSelect = onSemesterChange,
                allLabel = "选择学期",
                allowAll = false,
            )
            if (tasks.size > 1) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        "评教任务",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tasks.forEach { task ->
                            AssistChip(
                                onClick = { onTaskSelect(task.taskId) },
                                label = {
                                    Text(
                                        "${task.name.ifBlank { "评教任务" }} · 未评 ${task.pending}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingIcon = if (task.taskId == selectedTaskId) {
                                    { Text("✓") }
                                } else null,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        when {
            loading && courses.isEmpty() -> CenteredLoading(Modifier.fillMaxSize(), "正在加载评教任务…")
            error != null && courses.isEmpty() -> CenteredMessage(
                text = error,
                modifier = Modifier.fillMaxSize(),
                onRetry = onRetry,
            )
            tasks.isEmpty() -> CenteredMessage(
                text = "这个学期没有评教任务",
                modifier = Modifier.fillMaxSize(),
            )
            else -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "共 ${courses.size} 门 · 待评 $unrated 门",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (error != null) {
                        Text(
                            error,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(courses, key = { it.xspjId }) { course ->
                        DpxtCourseCard(
                            course = course,
                            checked = course.xspjId in selected,
                            enabled = toggleEnabled,
                            onToggle = { onToggleCourse(course.xspjId) },
                        )
                    }
                }
                when {
                    batch != null -> DpxtBatchPanel(
                        batch = batch,
                        onPause = onPauseBatch,
                        onResume = onResumeBatch,
                        onStop = onStopBatch,
                    )
                    unrated > 0 -> Surface(
                        tonalElevation = 3.dp,
                        shadowElevation = 8.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("已选 ${selected.size} 门", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "评分策略自选 · 提交前二次确认",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(onClick = onSubmitClick, enabled = selected.isNotEmpty()) {
                                Text("评分并提交")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DpxtBatchPanel(
    batch: BatchState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        batch.running && batch.pauseRequested -> "正在暂停…"
                        batch.running -> "正在提交…"
                        batch.paused -> "已暂停"
                        else -> "提交中"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text("已完成 ${batch.done} / ${batch.total}", style = MaterialTheme.typography.labelLarge)
            }
            LinearProgressIndicator(
                progress = { if (batch.total == 0) 0f else batch.done.toFloat() / batch.total },
                modifier = Modifier.fillMaxWidth(),
            )
            if (batch.paused) {
                Text(
                    "剩余 ${batch.remaining.size} 门未提交，可继续提交或结束并查看结果。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (batch.running) {
                    TextButton(onClick = onPause, enabled = !batch.pauseRequested) {
                        Text(if (batch.pauseRequested) "暂停中…" else "暂停")
                    }
                } else if (batch.paused) {
                    TextButton(onClick = onStop) { Text("结束") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onResume) { Text("继续提交") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DpxtCourseCard(
    course: DpxtCourse,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Card(
        onClick = { if (!course.rated && enabled) onToggle() },
        modifier = Modifier.fillMaxWidth(),
        enabled = !course.rated && enabled,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (course.rated) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    course.name.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (course.teacher.isNotBlank()) {
                    Text(
                        course.teacher,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (course.rated) {
                Text(
                    "已评 ${course.totalScore} 分",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Text(
                    "未评",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                Checkbox(
                    checked = checked,
                    onCheckedChange = { if (enabled) onToggle() },
                    enabled = enabled,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DpxtScoringSheet(
    initial: List<Int>,
    courseCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (List<Int>) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember { mutableIntStateOf(0) }
    var customTotal by remember { mutableIntStateOf(DpxtScoring.FULL_SCORE) }
    var manual by remember { mutableStateOf(initial) }
    val oneFour = remember { DpxtScoring.oneFour(Random(System.nanoTime())) }
    val customScores = remember(customTotal) { DpxtScoring.forTotal(customTotal, Random(customTotal)) }
    val scores = when (mode) {
        0 -> DpxtScoring.full()
        1 -> oneFour
        2 -> customScores
        else -> manual
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("评分策略", style = MaterialTheme.typography.titleLarge)
            Text(
                "每项 1-5 分，总分 = Σ 分数 × 2（满分 ${DpxtScoring.FULL_SCORE}）。共 ${courseCount} 门待提交。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("全满分", "随机一项 4 分", "自定义总分", "逐项手动").forEachIndexed { index, label ->
                    FilterChip(
                        selected = mode == index,
                        onClick = { mode = index },
                        label = { Text(label) },
                    )
                }
            }

            when (mode) {
                2 -> Column {
                    Text(
                        "目标总分：$customTotal（实际 ${DpxtScoring.total(customScores)}）",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = customTotal.toFloat(),
                        onValueChange = { value ->
                            customTotal = ((value / 2f).toInt() * 2).coerceIn(0, DpxtScoring.FULL_SCORE)
                        },
                        valueRange = 0f..DpxtScoring.FULL_SCORE.toFloat(),
                    )
                }
                3 -> Column(Modifier.height(260.dp).verticalScroll(rememberScrollState())) {
                    DpxtScoring.ITEMS.forEachIndexed { index, text ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(onClick = {
                                manual = manual.toMutableList().also {
                                    it[index] = (it[index] - 1).coerceAtLeast(1)
                                }
                            }) { Icon(Icons.Outlined.Remove, contentDescription = "减分") }
                            Text("${manual[index]}", style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = {
                                manual = manual.toMutableList().also {
                                    it[index] = (it[index] + 1).coerceAtMost(5)
                                }
                            }) { Icon(Icons.Outlined.Add, contentDescription = "加分") }
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("总分", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(
                        "${DpxtScoring.total(scores)} / ${DpxtScoring.FULL_SCORE}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onConfirm(scores) }) { Text("下一步") }
            }
        }
    }
}

@Composable
private fun DpxtResultDialog(
    list: List<BatchItem>,
    onDismiss: () -> Unit,
) {
    val ok = list.count { it.outcome == BatchOutcome.Success }
    val failed = list.count { it.outcome == BatchOutcome.Failed }
    val skipped = list.count { it.outcome == BatchOutcome.NotSubmitted }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提交结果 · 成功 $ok/${list.size}") },
        text = {
            Column(Modifier.height(300.dp).verticalScroll(rememberScrollState())) {
                if (failed > 0 || skipped > 0) {
                    Text(
                        "失败 $failed · 未提交 $skipped",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                list.forEach { (course, outcome) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(
                            when (outcome) {
                                BatchOutcome.Success -> "✅"
                                BatchOutcome.Failed -> "❌"
                                BatchOutcome.NotSubmitted -> "⏸"
                            },
                            modifier = Modifier.width(28.dp),
                        )
                        Text(
                            course.name.ifBlank { "未命名课程" } +
                                if (outcome == BatchOutcome.NotSubmitted) "（未提交）" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (outcome == BatchOutcome.NotSubmitted) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
    )
}

/** 把督评异常翻译成可操作提示，绝不把原始异常或协议细节交给用户。 */
private fun Throwable.dpxtMessage(): String = when {
    this is DpxtException && kind == DpxtException.Kind.NeedCampusNetwork ->
        "打不开，请连接校园网后重试"
    this is DpxtException && kind == DpxtException.Kind.TokenExpired ->
        "督评登录态已失效，请重试"
    this is DpxtException -> "督评系统暂时用不了，请稍后重试"
    else -> "操作没成功，请稍后重试"
}
