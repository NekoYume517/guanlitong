package com.sdmu.guanlitong.ui.dpxt

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.dpxt.DpxtClient
import com.sdmu.guanlitong.data.dpxt.DpxtCourse
import com.sdmu.guanlitong.data.dpxt.DpxtException
import com.sdmu.guanlitong.data.dpxt.DpxtScoring
import com.sdmu.guanlitong.data.dpxt.DpxtSemester
import com.sdmu.guanlitong.data.dpxt.DpxtTask
import com.sdmu.guanlitong.data.sdgy.SdgyWebAuth
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.CenteredMessage
import com.sdmu.guanlitong.ui.components.LoginRequired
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
 * 未登录山管时走统一登录门；督评系统在校园内网，连不上时提示「可能需要校园网」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DpxtEvalScreen(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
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
    var submitting by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Pair<DpxtCourse, Boolean>>?>(null) }

    // 退出登录后清空所有会话态。
    LaunchedEffect(loggedIn) {
        if (!loggedIn) {
            jwt = null
            catcher = null
            acquiring = false
            acquireError = null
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

    fun submit(scores: List<Int>) {
        val token = jwt ?: return
        val target = courses.filter { !it.rated && it.xspjId in selected }
        if (target.isEmpty()) return
        submitting = true
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val api = DpxtClient(token)
                val list = mutableListOf<Pair<DpxtCourse, Boolean>>()
                var expired = false
                for (index in target.indices) {
                    val course = target[index]
                    try {
                        list += course to api.submit(course, scores, semester)
                    } catch (e: DpxtException) {
                        if (e.kind == DpxtException.Kind.TokenExpired) {
                            for (rest in index until target.size) list += target[rest] to false
                            expired = true
                            break
                        }
                        list += course to false
                    }
                }
                list to expired
            }
            submitting = false
            results = outcome.first
            if (outcome.second) {
                jwt = null
                tokenRetry++
                acquireError = "提交时登录态失效，剩余课程请重试"
            } else {
                reload++
            }
        }
    }

    SdgyScaffold(
        title = "督评评教",
        onBack = onBack,
        modifier = modifier,
        actions = {
            if (jwt != null) {
                IconButton(onClick = { reload++ }, enabled = !loading && !submitting) {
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
                    loading = loading || loadingCourses,
                    error = error,
                    onRetry = { error = null; reload++ },
                    submitting = submitting,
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
                        submit(scoresToSubmit)
                    },
                ) { Text("确认提交") }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("取消") } },
        )
    }

    results?.let { list ->
        DpxtResultDialog(list = list, onDismiss = { results = null })
    }
}

private data class CatcherRequest(
    val springboardUrl: String,
    val auth: SdgyWebAuth,
)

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
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    submitting: Boolean,
    onSubmitClick: () -> Unit,
) {
    val unrated = courses.count { !it.rated }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DpxtSemester.options(semester).forEach { (code, label) ->
                    FilterChip(
                        selected = code == semester,
                        onClick = { onSemesterChange(code) },
                        label = { Text(label) },
                    )
                }
            }
            if (tasks.size > 1) {
                Text("评教任务", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            onToggle = { onToggleCourse(course.xspjId) },
                        )
                    }
                }
                if (unrated > 0) {
                    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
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
                            Button(
                                onClick = onSubmitClick,
                                enabled = selected.isNotEmpty() && !submitting,
                            ) {
                                Text(if (submitting) "提交中…" else "评分并提交")
                            }
                        }
                    }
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
    onToggle: () -> Unit,
) {
    Card(
        onClick = { if (!course.rated) onToggle() },
        modifier = Modifier.fillMaxWidth(),
        enabled = !course.rated,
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
                Checkbox(checked = checked, onCheckedChange = { onToggle() })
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
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
    list: List<Pair<DpxtCourse, Boolean>>,
    onDismiss: () -> Unit,
) {
    val ok = list.count { it.second }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提交结果 · 成功 $ok/${list.size}") },
        text = {
            Column(Modifier.height(280.dp).verticalScroll(rememberScrollState())) {
                list.forEach { (course, success) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(
                            if (success) "✅" else "❌",
                            modifier = Modifier.width(28.dp),
                        )
                        Text(
                            course.name.ifBlank { "未命名课程" },
                            style = MaterialTheme.typography.bodyMedium,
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
        "连不上督评系统，可能需要校园网：请连接校园 Wi-Fi 后重试"
    this is DpxtException && kind == DpxtException.Kind.TokenExpired ->
        "督评登录态已失效，请重试"
    this is DpxtException -> "督评系统暂时用不了，请稍后重试"
    else -> "操作没成功，请稍后重试"
}
