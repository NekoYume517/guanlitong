package com.sdmu.guanlitong.ui.cx

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.cx.cxFormatDuration
import com.sdmu.guanlitong.service.CxCourseRunState
import com.sdmu.guanlitong.service.CxTaskService
import com.sdmu.guanlitong.service.CxTaskState
import com.sdmu.guanlitong.service.CxTaskStatus
import com.sdmu.guanlitong.ui.components.WavyProgress

/**
 * 刷课详情页：只读 [CxTaskStatus] 的实时状态，不发任何网络请求。
 *
 * 单课程时沿用原来的「课程名 + 阶段 + 当前任务点」卡片；多课程并发时固定展示
 * 8 个槽位（运行槽显示课程名/百分比/当前任务点并可单独取消，空槽灰色「空闲」），
 * 底部「取消全部」。结束后的终态如实展示 message 与错误，不把部分失败包装成成功。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxStudyDetailScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val state by CxTaskStatus.state.collectAsState()
    val multi = state.courses.isNotEmpty()
    val runningCount = state.courses.count { it.running }

    // 大标题在滚动时平滑收进标准标题栏；刷课进度随垂直滚动从顶栏下方滚过。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("刷课详情") },
                subtitle = {
                    Text(
                        if (multi) "正在刷 $runningCount/${CxTaskStatus.MAX_SLOTS} 门"
                        else state.courseName.ifBlank { "学习通" },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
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
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CxOverlaySwitchCard()

                if (multi) {
                    BatchSlots(state)
                } else {
                    if (state.running) RunningCard(state) else ResultCard(state)
                }
            }

            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Button(
                    onClick = { CxTaskService.cancel(context) },
                    enabled = state.running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Icon(
                        Icons.Outlined.Cancel,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        if (multi) "取消全部" else "取消刷课",
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

/** 固定 8 槽：运行/完成/取消/空闲都占位，用户一眼看到「N/8」。 */
@Composable
private fun BatchSlots(state: CxTaskState) {
    val bySlot = state.courses.associateBy { it.slot }
    Text(
        "正在刷 ${state.courses.count { it.running }}/${CxTaskStatus.MAX_SLOTS} 门",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    for (slot in 0 until CxTaskStatus.MAX_SLOTS) {
        CourseSlotRow(slot = slot, course = bySlot[slot])
    }
}

@Composable
private fun CourseSlotRow(slot: Int, course: CxCourseRunState?) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (course == null) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        if (course == null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "槽位 ${slot + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "空闲",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            return@Card
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    course.name.ifBlank { "学习通课程" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${course.percent}%",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            WavyProgress(
                progress = { course.percent / 100f },
                modifier = Modifier.fillMaxWidth(),
                waving = course.running,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    slotStatusText(course),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (course.error != null || course.incomplete != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (course.running) {
                    TextButton(onClick = { CxTaskService.cancelCourse(context, course.courseId) }) {
                        Text("取消")
                    }
                }
            }
            if (course.duration > 0 && course.running) {
                Text(
                    "${cxFormatDuration(course.position)}/${cxFormatDuration(course.duration)}" +
                        " · ${course.taskPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun slotStatusText(course: CxCourseRunState): String = when {
    course.error != null && course.incomplete != null ->
        "${course.message.ifBlank { "部分失败" }}（${course.incomplete}）"

    course.error != null -> course.message.ifBlank { "已中止：${course.error}" }
    course.running -> {
        val task = course.currentTask.ifBlank { course.phase.ifBlank { "正在准备" } }
        "${course.currentIndex}/${course.total} · $task"
    }
    course.message.startsWith("已取消") -> "已取消"
    course.finished -> course.message.ifBlank { "已结束" }
    else -> course.message.ifBlank { "准备中" }
}

@Composable
private fun RunningCard(state: CxTaskState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                state.courseName.ifBlank { "学习通课程" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    state.phase.ifBlank { "正在准备" },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "${state.currentIndex}/${state.total}",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            WavyProgress(
                progress = { state.overallPercent / 100f },
                modifier = Modifier.fillMaxWidth(),
                waving = state.running,
            )

            Text(
                "当前任务点",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                state.currentTask.ifBlank { "正在准备下一个任务点" },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.duration > 0) {
                Text(
                    "${cxFormatDuration(state.position)}/${cxFormatDuration(state.duration)}" +
                        " · ${state.taskPercent}%",
                    style = MaterialTheme.typography.bodySmall,
                )
                WavyProgress(
                    progress = { state.taskPercent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    waving = state.running,
                )
            } else {
                Text(
                    state.message.ifBlank { "正在准备…" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 结束后的结果：label 判类，message 原样展示，错误信息单独标红。 */
private data class StudyOutcome(
    val label: String,
    val isProblem: Boolean,
)

private fun outcomeOf(state: CxTaskState): StudyOutcome = when {
    state.fatalError != null && state.incomplete != null ->
        StudyOutcome("部分失败（已中止）", true)

    state.fatalError != null -> StudyOutcome("已中止", true)
    state.incomplete != null -> StudyOutcome("部分失败", true)
    state.message.startsWith("已取消") -> StudyOutcome("已取消", false)
    state.message.startsWith("完成") -> StudyOutcome("成功", false)
    state.message.isNotBlank() -> StudyOutcome("已结束", false)
    else -> StudyOutcome("未开始", false)
}

@Composable
private fun ResultCard(state: CxTaskState) {
    val outcome = outcomeOf(state)
    val accent = if (outcome.isProblem) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                outcome.label,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
            )
            if (state.courseName.isNotBlank()) {
                Text(
                    state.courseName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                state.message.ifBlank { "当前没有正在进行的刷课任务" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.fatalError?.let { error ->
                Text(
                    "中止原因：$error",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            state.incomplete?.let { incomplete ->
                Text(
                    "结果不可信：$incomplete",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
