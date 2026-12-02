package com.sdmu.guanlitong.ui.cx

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxCourseIndex
import com.sdmu.guanlitong.data.cx.CxCredStore
import com.sdmu.guanlitong.data.cx.CxRepository
import com.sdmu.guanlitong.data.cx.cxMessage
import com.sdmu.guanlitong.service.CxNotifySchedule
import com.sdmu.guanlitong.service.CxSignRecovery
import com.sdmu.guanlitong.service.CxTaskService
import com.sdmu.guanlitong.service.CxTaskStatus
import com.sdmu.guanlitong.ui.components.LoginRequired
import com.sdmu.guanlitong.ui.components.rememberRemoteIcon
import com.sdmu.guanlitong.ui.sdgy.SdgyMessage
import com.sdmu.guanlitong.ui.sdgy.hasPermission
import com.sdmu.guanlitong.ui.sdgy.rememberPermissionRequester
import kotlinx.coroutines.CancellationException

/** 学习通图片 CDN 不带 Referer 一律 403，课程封面必须带教务域。 */
private const val IMAGE_REFERER = "https://mooc1.chaoxing.com/"

/**
 * 学习通「我的课程」。
 *
 * 只展示课程封面、课程名与教师；点击进入占位详情，
 * 章节 / 任务点 / 签到 / 考试 / 刷课 / 题库 / AI 都不在第一期范围。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxCoursesScreen(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenCourse: (CxCourse) -> Unit,
    onOpenStudy: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repo = remember(context) { CxRepository(context.applicationContext) }
    val requestPermission = rememberPermissionRequester { }
    val batteryGate = rememberCxBatteryGate()
    val overlayPrompt = rememberCxOverlayPrompt()
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var courses by remember { mutableStateOf<List<CxCourse>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    // 会话状态不是 Snapshot 状态；页面登录状态由当前账号仓库提供。
    val loggedIn = repo.loggedIn

    // 自动签到开关还开着、进程被杀过的话，进学习通页面时把前台服务拉回来。
    LaunchedEffect(Unit) { CxSignRecovery.ensureRunning(context) }

    // 收件箱/提醒的周期任务：开关开着就确保已入队（幂等），全关则取消。
    LaunchedEffect(Unit) { CxNotifySchedule.ensure(context) }

    val coordinator = remember(context) { com.sdmu.guanlitong.data.refresh.CacheRefreshService.coordinator(context) }
    var entryConsumed by rememberSaveable { mutableStateOf(false) }
    var forceRefresh by remember { mutableStateOf(false) }
    LaunchedEffect(refreshKey, loggedIn) {
        if (!loggedIn) return@LaunchedEffect
        if (refreshKey == 0) {
            courses = coordinator.cached<List<CxCourse>>(com.sdmu.guanlitong.data.refresh.CacheRefreshService.CX_COURSES)?.value
        }
        val firstEntry = com.sdmu.guanlitong.data.refresh.PageEntryPolicy.shouldForce(entryConsumed)
        entryConsumed = true
        val manual = forceRefresh
        forceRefresh = false
        loading = true
        when (val result = coordinator.refresh<List<CxCourse>>(
            com.sdmu.guanlitong.data.refresh.CacheRefreshService.CX_COURSES,
            force = manual || firstEntry,
        )) {
            is com.sdmu.guanlitong.data.refresh.RefreshResult.Updated -> { courses = result.cached.value; error = null }
            is com.sdmu.guanlitong.data.refresh.RefreshResult.Fresh -> { courses = result.cached.value; error = null }
            is com.sdmu.guanlitong.data.refresh.RefreshResult.Failed -> {
                result.cached?.let { courses = it.value }
                error = result.error.cxMessage()
            }
            com.sdmu.guanlitong.data.refresh.RefreshResult.NotLoggedIn -> error = "请先登录学习通"
        }
        loading = false
    }

    fun courseKey(course: CxCourse): String = "${course.courseId}-${course.clazzId}"

    fun toggleSelection(course: CxCourse) {
        val key = courseKey(course)
        selectedIds = if (key in selectedIds) {
            selectedIds - key
        } else if (selectedIds.size >= CxTaskStatus.MAX_SLOTS) {
            Toast.makeText(context, "最多同时刷 ${CxTaskStatus.MAX_SLOTS} 门课程", Toast.LENGTH_SHORT).show()
            selectedIds
        } else {
            selectedIds + key
        }
    }

    fun startBatch() {
        val chosen = courses.orEmpty()
            .filter { courseKey(it) in selectedIds }
            .take(CxTaskStatus.MAX_SLOTS)
        if (chosen.isEmpty()) return
        batteryGate.require {
            overlayPrompt.require {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
                ) {
                    requestPermission(Manifest.permission.POST_NOTIFICATIONS)
                }
                CxTaskService.startMulti(context, chosen)
                selecting = false
                selectedIds = emptySet()
                onOpenStudy()
            }
        }
    }

    // 大标题在滚动时平滑收进标准标题栏；课程列表从顶栏下方滚过。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("我的课程") },
                subtitle = { Text("学习通") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (loggedIn) {
                        if (selecting) {
                            TextButton(onClick = {
                                selecting = false
                                selectedIds = emptySet()
                            }) { Text("取消") }
                            TextButton(
                                onClick = { startBatch() },
                                enabled = selectedIds.isNotEmpty(),
                            ) { Text("开始刷课(${selectedIds.size})") }
                        } else {
                            if (!courses.isNullOrEmpty()) {
                                TextButton(onClick = { selecting = true }) { Text("批量刷课") }
                            }
                            IconButton(onClick = { forceRefresh = true; refreshKey++ }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            when {
                !loggedIn -> LoginRequired(onLogin = onOpenAccount, serviceId = "cx")

                loading && courses == null -> CxColdStartLoading(
                    text = "正在读取课程列表",
                    resetKey = refreshKey,
                    onRetry = { forceRefresh = true; refreshKey++ },
                )

                error != null && courses == null -> SdgyMessage(
                    text = error.orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    onRetry = { forceRefresh = true; refreshKey++ },
                )

                courses.isNullOrEmpty() -> SdgyMessage(
                    text = "还没有加入任何课程",
                    modifier = Modifier.fillMaxSize(),
                    onRetry = { forceRefresh = true; refreshKey++ },
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 24.dp + padding.calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!selecting) {
                        item { CxWorkAiCard() }
                    }
                    error?.let { text ->
                        item {
                            Text(
                                "刷新失败：$text",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                    if (selecting) {
                        item {
                            Text(
                                "已选 ${selectedIds.size}/${CxTaskStatus.MAX_SLOTS} 门 · 最多同时刷 " +
                                    "${CxTaskStatus.MAX_SLOTS} 门，超出无法再选",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                    items(courses.orEmpty(), key = { "${it.courseId}-${it.clazzId}" }) { course ->
                        CxCourseCard(
                            course = course,
                            selecting = selecting,
                            selected = courseKey(course) in selectedIds,
                            onClick = { onOpenCourse(course) },
                            onToggle = { toggleSelection(course) },
                        )
                    }
                }
            }
        }
    }

    CxBatteryGateDialog(batteryGate)
    CxOverlayPromptDialog(overlayPrompt)
}

@Composable
private fun CxCourseCard(
    course: CxCourse,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onToggle: () -> Unit,
) {
    val cover = rememberRemoteIcon(course.coverUrl, referer = IMAGE_REFERER)
    Card(
        onClick = { if (selecting) onToggle() else onClick() },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (selecting && selected) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                Checkbox(checked = selected, onCheckedChange = null)
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (cover != null) {
                    Image(
                        bitmap = cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    course.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    course.teacher.ifBlank { "暂无教师信息" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}