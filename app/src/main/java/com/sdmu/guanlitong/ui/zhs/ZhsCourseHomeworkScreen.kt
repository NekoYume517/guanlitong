package com.sdmu.guanlitong.ui.zhs

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sdmu.guanlitong.data.llm.LlmAssistant
import com.sdmu.guanlitong.data.zhs.ZhsAuthCenter
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsErrorKind
import com.sdmu.guanlitong.data.zhs.ZhsExamAiSettings
import com.sdmu.guanlitong.data.zhs.ZhsExamItem
import com.sdmu.guanlitong.data.zhs.ZhsException
import com.sdmu.guanlitong.data.zhs.ZhsExamTaskController
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.data.zhs.zhsMessage
import com.sdmu.guanlitong.service.ZhsExamTaskService
import com.sdmu.guanlitong.ui.cx.CxColdStartLoading
import com.sdmu.guanlitong.ui.sdgy.SdgyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 知到「作业考试」列表：未做排在上面，已做的在右侧显示分数。
 *
 * 两个动作都要二次确认，因为它们都会写数据：
 * - 点卡片 → 已提交的先申请重做（会用掉一次重做机会），再进作答页；
 * - 点「刷」→ 自动重做、作答、提交，直到满分或用满轮数。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhsCourseHomeworkScreen(
    course: ZhsCourse,
    onBack: () -> Unit,
    onOpenAnswer: (ZhsExamItem) -> Unit,
    onOpenAccount: () -> Unit,
    onOpenProgress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repo = remember(context) { ZhsRepository(context.applicationContext) }
    val aiSettings = remember(context) { ZhsExamAiSettings(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val refreshVersion by ZhsExamRequests.version.collectAsState()
    val authGeneration by ZhsAuthCenter.generation.collectAsState()
    val task by ZhsExamTaskController.state.collectAsState()

    // 从设置页配好模型再回来时要能看到开关变化，不能只 remember 一次。
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val hasModel = remember(resumeTick) { LlmAssistant.hasConfiguredModel(context) }

    var items by remember(course) { mutableStateOf<List<ZhsExamItem>?>(null) }
    var loading by remember(course) { mutableStateOf(true) }
    var error by remember(course) { mutableStateOf<String?>(null) }
    var refreshKey by remember(course) { mutableIntStateOf(0) }
    var entryLoading by remember { mutableStateOf(false) }
    var aiEnabled by remember(resumeTick) { mutableStateOf(aiSettings.enabled(hasModel)) }

    var confirmOpen by remember { mutableStateOf<ZhsExamItem?>(null) }
    var confirmBrush by remember { mutableStateOf<ZhsExamItem?>(null) }
    var brushRedoNum by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(refreshKey, refreshVersion, authGeneration) {
        loading = true
        error = null
        try {
            items = repo.exams(course)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.zhsMessage()
            if ((e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED) {
                ZhsAuthCenter.requestRelogin()
            }
        } finally {
            loading = false
        }
    }

    fun enter(item: ZhsExamItem) {
        if (entryLoading) return
        scope.launch {
            entryLoading = true
            try {
                if (item.submitted) {
                    if (!repo.examRedo(course, item)) {
                        Toast.makeText(context, "申请重做失败，可能已没有重做机会", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                }
                onOpenAnswer(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Toast.makeText(context, e.zhsMessage(), Toast.LENGTH_SHORT).show()
                if ((e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED) {
                    ZhsAuthCenter.requestRelogin()
                }
            } finally {
                entryLoading = false
            }
        }
    }

    /**
     * 刷分交给进程内控制器 + 前台服务：离开列表页、锁屏都继续跑，
     * 页面只负责发起和跳到独立进度页。
     */
    fun startBrush(item: ZhsExamItem) {
        if (ZhsExamTaskController.state.value?.running == true) {
            Toast.makeText(context, "已有刷分任务在跑", Toast.LENGTH_SHORT).show()
            return
        }
        ZhsExamTaskController.start(context, course, item, aiEnabled)
        try {
            ZhsExamTaskService.start(context)
        } catch (e: Throwable) {
            // 前台服务被系统拒绝时任务仍在进程内跑，只是没有常驻通知。
            Toast.makeText(context, "无法启动后台通知，离开页面可能中断", Toast.LENGTH_SHORT).show()
        }
        onOpenProgress()
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("作业考试", maxLines = 1) },
                subtitle = { Text(course.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { refreshKey++ }, enabled = !loading) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("刷分用 AI", style = MaterialTheme.typography.titleSmall)
                    Text(
                        when {
                            !hasModel -> "还没有模型配置，关闭时随机作答"
                            aiEnabled -> "题干与选项会发给你配置的模型；会避开已判错的组合"
                            else -> "随机作答，答对的题会记住，下轮不再改"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!hasModel) {
                    TextButton(onClick = onOpenAccount) { Text("去配置") }
                }
                Switch(
                    checked = aiEnabled && hasModel,
                    enabled = hasModel,
                    onCheckedChange = {
                        aiEnabled = it
                        aiSettings.setEnabled(it)
                    },
                )
            }

            val runningTask = task?.takeIf { it.running }
            val list = items
            when {
                list == null && loading -> CxColdStartLoading(
                    text = "正在读取作业考试",
                    resetKey = refreshKey,
                    onRetry = { refreshKey++ },
                )

                list == null -> SdgyMessage(
                    text = error ?: "读取作业考试失败",
                    onRetry = { refreshKey++ },
                )

                list.isEmpty() -> SdgyMessage(
                    text = error ?: "这门课还没有单元测试",
                    onRetry = { refreshKey++ },
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 24.dp + padding.calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (error != null) {
                        item(key = "error") {
                            Text(
                                "刷新失败：$error",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    items(list, key = { it.id }) { item ->
                        ExamCard(
                            item = item,
                            brushing = runningTask?.itemId == item.id,
                            onOpen = {
                                if (item.submitted) {
                                    confirmOpen = item
                                } else {
                                    enter(item)
                                }
                            },
                            onBrush = {
                                if (runningTask != null) {
                                    Toast.makeText(context, "已有刷分任务在跑", Toast.LENGTH_SHORT).show()
                                    return@ExamCard
                                }
                                confirmBrush = item
                                brushRedoNum = null
                                scope.launch {
                                    brushRedoNum = runCatching {
                                        repo.examRedoNum(course, item)
                                    }.getOrDefault(0)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    confirmOpen?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmOpen = null },
            title = { Text("重新作答") },
            text = {
                Text(
                    "「${item.title}」已提交（${scoreLabel(item)}）。" +
                        "进入作答会先申请重做，新成绩会覆盖当前分数。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmOpen = null
                    enter(item)
                }) { Text("申请重做并进入") }
            },
            dismissButton = { TextButton(onClick = { confirmOpen = null }) { Text("取消") } },
        )
    }

    confirmBrush?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmBrush = null },
            title = { Text("刷到满分") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("「${item.title}」会被反复重做、作答并提交，直到满分或用满轮数。")
                    Text(
                        "模式：" + if (aiEnabled && hasModel) "AI 作答" else "随机作答",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        when {
                            item.submitted -> "当前 ${scoreLabel(item)}" +
                                (brushRedoNum?.let { "，剩余重做机会 $it 次" } ?: "，正在读取剩余次数")
                            item.inProgress -> "这份卷子已经在作答中"
                            else -> "这份卷子还没做过，会直接开始"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "开始后会跳到刷分进度页，离开页面或锁屏也会继续。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBrush = null
                    startBrush(item)
                }) { Text("开始刷") }
            },
            dismissButton = { TextButton(onClick = { confirmBrush = null }) { Text("取消") } },
        )
    }

    if (entryLoading) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("进入作答") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(10.dp))
                    Text("正在准备试卷…")
                }
            },
            confirmButton = {},
        )
    }

    }

/** 卡片与弹窗共用的分数文案：有总分就显示「19 / 21」。 */
private fun scoreLabel(item: ZhsExamItem): String =
    if (item.totalScore != null && item.totalScore > 0) {
        "${item.score ?: 0} / ${item.totalScore} 分"
    } else {
        "${item.score ?: 0} 分"
    }

@Composable
private fun ExamCard(
    item: ZhsExamItem,
    brushing: Boolean,
    onOpen: () -> Unit,
    onBrush: () -> Unit,
) {
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(item.chapter.ifBlank { "单元测试" })
                        when {
                            item.inProgress -> append(" · 作答中")
                            item.submitted -> {
                                append(" · 已提交")
                                if (item.backNum > 0) append(" · 可重做 ${item.backNum} 次")
                            }

                            else -> append(" · 未做")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (item.score != null) {
                Text(
                    if (item.totalScore != null && item.totalScore > 0) {
                        "${item.score} / ${item.totalScore}"
                    } else {
                        "${item.score} 分"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (item.score >= (item.totalScore ?: 100)) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            FilledTonalButton(onClick = onBrush, enabled = !brushing) {
                Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(4.dp))
                Text(if (brushing) "刷分中" else "刷")
            }
        }
    }
}
