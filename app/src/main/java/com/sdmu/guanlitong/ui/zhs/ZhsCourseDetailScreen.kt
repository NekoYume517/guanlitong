package com.sdmu.guanlitong.ui.zhs

import android.Manifest
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.zhs.ZhsAnswer
import com.sdmu.guanlitong.data.zhs.ZhsAnswerPage
import com.sdmu.guanlitong.data.zhs.ZhsChapter
import com.sdmu.guanlitong.data.zhs.ZhsAuthCenter
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsCourseDetail
import com.sdmu.guanlitong.data.zhs.ZhsErrorKind
import com.sdmu.guanlitong.data.zhs.ZhsExam
import com.sdmu.guanlitong.data.zhs.ZhsFlatItem
import com.sdmu.guanlitong.data.zhs.ZhsException
import com.sdmu.guanlitong.data.zhs.ZhsHabit
import com.sdmu.guanlitong.data.zhs.ZhsLesson
import com.sdmu.guanlitong.data.zhs.ZhsQaAi
import com.sdmu.guanlitong.data.zhs.ZhsQaStat
import com.sdmu.guanlitong.data.zhs.ZhsQuestion
import com.sdmu.guanlitong.data.zhs.ZhsReport
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.data.zhs.ZhsSpeedChoice
import com.sdmu.guanlitong.data.zhs.ZhsStudyProgress
import com.sdmu.guanlitong.data.zhs.ZhsStudyStatus
import com.sdmu.guanlitong.data.zhs.ZhsTaskController
import com.sdmu.guanlitong.data.zhs.ZhsTaskMode
import com.sdmu.guanlitong.data.zhs.ZhsTaskState
import com.sdmu.guanlitong.data.zhs.formatSpan
import com.sdmu.guanlitong.data.zhs.ZhsSummary
import com.sdmu.guanlitong.data.zhs.ZhsVideo
import com.sdmu.guanlitong.data.zhs.progressPercent
import com.sdmu.guanlitong.ui.components.BrushBackgroundCard
import com.sdmu.guanlitong.ui.sdgy.hasPermission
import com.sdmu.guanlitong.ui.sdgy.rememberPermissionRequester
import com.sdmu.guanlitong.data.zhs.zhsMessage
import com.sdmu.guanlitong.data.llm.LlmAssistant
import com.sdmu.guanlitong.data.llm.LlmStreamEvent
import com.sdmu.guanlitong.ui.cx.CxColdStartLoading
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.page.PageActivity
import com.sdmu.guanlitong.ui.sdgy.SdgyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** AI 自动操作每一步之间的间隔，避免连续写请求触发风控。 */
private const val AI_PUBLISH_INTERVAL_MS = 1_500L

/** 知到问答 AI 生成的整体超时；超过后保留草稿并提示重试，避免界面一直转圈。 */
private const val AI_ANSWER_TIMEOUT_MS = 30_000L

// ---------------------------------------------------------------- 通用状态

/** 一个懒加载结果：数据、加载中、错误、是否过期、待加载与重试计数。 */
internal class Loader<T> {
    var data by mutableStateOf<T?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var expired by mutableStateOf(false)
    var pending by mutableStateOf(true)
    var retryKey by mutableIntStateOf(0)

    fun retry() {
        if (loading) return
        pending = true
        retryKey++
    }
}

internal class QaState {
    var newest by mutableStateOf(false)
    var questions by mutableStateOf<List<ZhsQuestion>?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var expired by mutableStateOf(false)
    var pending by mutableStateOf(true)
    var retryKey by mutableIntStateOf(0)

    // 网页同款：顶部「提问 / AI」入口与折叠表单。
    var askFormOpen by mutableStateOf(false)
    var askDraft by mutableStateOf("")
    var askPublishing by mutableStateOf(false)
    var askError by mutableStateOf<String?>(null)
    var askNotice by mutableStateOf<String?>(null)

    var aiDialogOpen by mutableStateOf(false)
    // 输入中间态保留原始文本（可为空/越界），开始执行时再校验。
    var aiAskCountText by mutableStateOf(AI_ASK_DEFAULT.toString())
    var aiAnswerCountText by mutableStateOf(AI_ANSWER_DEFAULT.toString())
    var aiConfigError by mutableStateOf<String?>(null)
    var aiOrderNewest by mutableStateOf(false)
    var aiPanelRunning by mutableStateOf(false)
    var aiPanelJob: Job? = null
    var aiLogs by mutableStateOf<List<String>>(emptyList())

    // 弹窗「当前任务」：输入上下文与流式输出（照旧项目 输入/输出 两段）。
    var aiCurrentLabel by mutableStateOf("")
    var aiCurrentInput by mutableStateOf("")
    var aiCurrentOutput by mutableStateOf("")
    var aiCurrentStatus by mutableStateOf("")

    companion object {
        const val AI_ASK_DEFAULT = 3
        const val AI_ASK_MAX = 20
        const val AI_ANSWER_DEFAULT = 5
        const val AI_ANSWER_MAX = 50
    }

    // AI 生成：产出文本后按网页逻辑直接发布。
    var aiQuestion by mutableStateOf("")
    var aiQuestionLoading by mutableStateOf(false)
    var aiQuestionError by mutableStateOf<String?>(null)
    var aiQuestionNotice by mutableStateOf<String?>(null)
    var aiQuestionJob: Job? = null

    fun cancelAiQuestion() {
        aiQuestionJob?.cancel()
        aiQuestionJob = null
        aiQuestionLoading = false
    }

    fun switchMode(newestMode: Boolean) {
        if (newest == newestMode) return
        newest = newestMode
        questions = null
        error = null
        expired = false
        pending = true
        retryKey++
    }

    fun retry() {
        if (loading) return
        pending = true
        retryKey++
    }
}

/** 首次进入或重试时加载；同一结果不会被重复请求。 */
@Composable
internal fun <T> AutoLoad(active: Boolean, loader: Loader<T>, call: suspend () -> T) {
    val authGeneration by ZhsAuthCenter.generation.collectAsState()
    var seenGeneration by remember { mutableIntStateOf(authGeneration) }
    LaunchedEffect(active, loader.retryKey, authGeneration) {
        if (!active) return@LaunchedEffect
        // 自动重登成功一代 +1：即使数据已在，也强制重新拉一次。
        val force = authGeneration != seenGeneration
        seenGeneration = authGeneration
        if (!loader.pending && !force) return@LaunchedEffect
        loader.pending = false
        loader.loading = true
        loader.error = null
        loader.expired = false
        val generationAtStart = authGeneration
        try {
            loader.data = call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            loader.error = e.zhsMessage()
            loader.expired = (e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED
            // 失败在自动重登成功之后才回来时，不要用旧请求再拉起一次弹窗。
            if (loader.expired && authGeneration == generationAtStart) {
                ZhsAuthCenter.requestRelogin()
            }
        } finally {
            loader.loading = false
        }
    }
}

/** 问答列表加载（问题列表与 [QaState] 的其他字段共用 pending/retry）。 */
@Composable
internal fun AutoLoadQuestions(qa: QaState, call: suspend () -> List<ZhsQuestion>) {
    val authGeneration by ZhsAuthCenter.generation.collectAsState()
    var seenGeneration by remember { mutableIntStateOf(authGeneration) }
    LaunchedEffect(qa.retryKey, authGeneration) {
        // 自动重登成功后强制重拉，即使问题列表已经在。
        val force = authGeneration != seenGeneration
        seenGeneration = authGeneration
        if (!qa.pending && !force) return@LaunchedEffect
        qa.pending = false
        qa.loading = true
        qa.error = null
        qa.expired = false
        val generationAtStart = authGeneration
        try {
            qa.questions = call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            qa.error = e.zhsMessage()
            qa.expired = (e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED
            if (qa.expired && authGeneration == generationAtStart) {
                ZhsAuthCenter.requestRelogin()
            }
        } finally {
            qa.loading = false
        }
    }
}

// ---------------------------------------------------------------- 章节

/**
 * 章节页的刷课选择（分钟数、倍速）。任务本身由 [ZhsTaskController] 进程内单例持有：
 * 切 tab、离开页面、点通知回来都不影响后台任务；运行中的实时进度从它的 StateFlow 读。
 */
internal class BrushState {
    /** 定时刷课的本次目标分钟数：中间态直接存文本，开始时再校验 1–600。 */
    var minutesText by mutableStateOf("25")

    /** 分钟数校验失败时的提示。 */
    var minutesError by mutableStateOf<String?>(null)

    /** 开始前选的倍速；运行中以控制器里的档位为准。 */
    var speed by mutableStateOf(ZhsTaskController.speedChoice)
}

@Composable
internal fun ChaptersContent(
    course: ZhsCourse,
    loader: Loader<ZhsCourseDetail>,
    brush: BrushState,
    onOpenProgress: () -> Unit,
    onOpenAccount: () -> Unit,
    bottomPadding: Dp,
) {
    val detail = loader.data
    val chapters = detail?.chapters.orEmpty()
    val context = LocalContext.current
    val task by ZhsTaskController.state.collectAsState()
    val running = task.running
    // Android 13+ 没有通知权限时前台服务仍会跑，但通知栏看不到进度与终态；
    // 这里先申请一次，拒绝就明说影响，任务照常开始，不阻断流程。
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    val requestPermission = rememberPermissionRequester { granted ->
        if (!granted) {
            permissionNotice = "未授予通知权限：刷课仍会继续，但通知栏看不到进度和结果。"
        }
    }
    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            requestPermission(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // 本课程的刷课结束（含单节）后刷新章节学时，和旧项目「结束刷新列表」一致。
    var wasRunning by remember { mutableStateOf(false) }
    LaunchedEffect(task.running, task.courseId) {
        if (wasRunning && !task.running && task.courseId == course.courseId) loader.retry()
        wasRunning = task.running
    }
    when {
        loader.loading && detail == null -> CxColdStartLoading(
            text = "正在读取章节与学习进度",
            resetKey = loader.retryKey,
            onRetry = loader::retry,
        )

        loader.error != null && detail == null -> ErrorOrExpired(
            message = loader.error.orEmpty(),
            expired = loader.expired,
            onOpenAccount = onOpenAccount,
            onRetry = loader::retry,
        )

        detail == null || chapters.isEmpty() -> SdgyMessage(
            text = "这门课暂时没有章节数据",
            modifier = Modifier.fillMaxSize(),
            onRetry = loader::retry,
        )

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 24.dp + bottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "summary") { SummaryCard(course, detail.summary) }
            item(key = "background") { BrushBackgroundCard() }
            item(key = "brush") {
                BrushCard(
                    state = brush,
                    task = task,
                    courseId = course.courseId,
                    onStart = {
                        val minutes = brush.minutesText.trim().toIntOrNull()
                        if (minutes == null || minutes !in 1..600) {
                            brush.minutesError = "请输入 1–600 分钟"
                        } else {
                            brush.minutesError = null
                            ensureNotificationPermission()
                            ZhsTaskController.startBatch(
                                context = context,
                                course = course,
                                chapters = chapters,
                                minutes = minutes,
                                choice = brush.speed,
                            )
                            onOpenProgress()
                        }
                    },
                    onOpenProgress = onOpenProgress,
                    onOpenAccount = onOpenAccount,
                )
            }
            loader.error?.let { text ->
                item(key = "error") {
                    Text(
                        "刷新失败：$text",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            permissionNotice?.let { text ->
                item(key = "permission") {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            itemsIndexed(chapters) { index, chapter ->
                ChapterCard(
                    chapter = chapter,
                    index = index,
                    running = running,
                    progress = task.items,
                    onBrushItem = { item ->
                        ensureNotificationPermission()
                        ZhsTaskController.startItem(
                            context = context,
                            course = course,
                            item = item,
                            choice = brush.speed,
                        )
                    },
                )
            }
        }
    }
}

@Composable
internal fun ErrorOrExpired(
    message: String,
    expired: Boolean,
    onOpenAccount: () -> Unit,
    onRetry: () -> Unit,
) {
    if (expired) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                "登录已过期，请重新登录知到",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onOpenAccount) { Text("去重新登录") }
        }
    } else {
        SdgyMessage(text = message, modifier = Modifier.fillMaxSize(), onRetry = onRetry)
    }
}

@Composable
private fun SummaryCard(course: ZhsCourse, summary: ZhsSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (course.shared) "共享课" else "翻转课",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (course.smart) {
                    Text(
                        "智慧课",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            val percent = if (summary.totalVideos > 0) {
                summary.percent
            } else {
                course.progress ?: 0
            }
            LinearProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (summary.totalVideos > 0) {
                        "已看 ${summary.watchedVideos}/${summary.totalVideos} 个视频"
                    } else {
                        "视频进度待更新"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (summary.totalSec > 0) {
                        "${formatSeconds(summary.watchedSec)} / ${formatSeconds(summary.totalSec)}"
                    } else {
                        "$percent%"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BrushCard(
    state: BrushState,
    task: ZhsTaskState,
    courseId: Long,
    onStart: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenAccount: () -> Unit,
) {
    val mine = task.mode != ZhsTaskMode.NONE && task.courseId == courseId
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "定时刷课",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                "自动刷完未看完的视频，到目标学时后按最短视频反复刷；弹题自动作答，" +
                    "遇到滑块验证立即停止。实时进度在独立页面查看，运行中可随时改倍速。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (task.running) {
                if (mine) {
                    LinearProgressIndicator(
                        progress = { task.percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "新增 ${formatSpan(task.gained)}" +
                            if (task.target > 0) " / 目标 ${formatSpan(task.target)}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        task.currentName.ifBlank { "正在准备…" },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "已刷 ${task.lessonsDone}/${task.totalLessons} 节 · 倍速 ${task.speedText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "另一门课的刷课正在进行：${task.courseName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onOpenProgress) { Text("查看进度") }
                    TextButton(onClick = { ZhsTaskController.stop() }) { Text("停止") }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = state.minutesText,
                        onValueChange = { value ->
                            state.minutesText = value.filter(Char::isDigit).take(3)
                            state.minutesError = null
                        },
                        modifier = Modifier.width(104.dp),
                        singleLine = true,
                        label = { Text("本次") },
                        suffix = { Text("分钟") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = state.minutesError != null,
                    )
                    Text(
                        "刷到达标或全部刷完",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.minutesError?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                SpeedPicker(
                    state.speed,
                    enabled = true,
                    onSelect = { state.speed = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = onStart, modifier = Modifier.weight(1f)) {
                        Text("开始定时刷课")
                    }
                    if (task.mode != ZhsTaskMode.NONE) {
                        TextButton(onClick = onOpenProgress) { Text("上次进度") }
                    }
                }
            }
            if (!task.running && mine) {
                task.summary?.let { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (task.captcha) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
                task.error?.let { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (task.expired) {
                        TextButton(onClick = onOpenAccount) { Text("去重新登录") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterCard(
    chapter: ZhsChapter,
    index: Int,
    running: Boolean,
    progress: Map<Pair<Long, Long>, ZhsStudyProgress>,
    onBrushItem: (ZhsFlatItem) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "第 ${index + 1} 章",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    chapter.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            chapter.lessons.forEach { lesson ->
                if (lesson.depth == 3) {
                    Text(
                        lesson.name,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 2.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    lesson.videos.forEach { video ->
                        VideoRow(
                            video = video,
                            progress = progress[lesson.lessonId to video.lessonVideoId],
                            enabled = !running,
                            onBrush = { onBrushItem(flatItem(chapter, lesson, video)) },
                        )
                    }
                } else {
                    LessonRow(
                        lesson = lesson,
                        progress = progress[lesson.lessonId to 0L],
                        enabled = !running && !lesson.noVideo && lesson.videoId > 0,
                        onBrush = { onBrushItem(flatItem(chapter, lesson, null)) },
                    )
                }
            }
        }
    }
}

/** 章节行 → 刷课条目；videoId 先用 lessonVideoId 兜底，客户端会补 realVideoId 映射。 */
private fun flatItem(chapter: ZhsChapter, lesson: ZhsLesson, video: ZhsVideo?): ZhsFlatItem =
    if (video != null) {
        ZhsFlatItem(
            chapterId = chapter.id,
            lessonId = lesson.lessonId,
            lessonVideoId = video.lessonVideoId,
            videoId = video.lessonVideoId,
            sec = video.sec,
            name = video.name,
            studyTime = video.studyTime,
            watched = video.watched,
        )
    } else {
        ZhsFlatItem(
            chapterId = chapter.id,
            lessonId = lesson.lessonId,
            lessonVideoId = 0,
            videoId = lesson.videoId,
            sec = lesson.sec,
            name = lesson.name,
            studyTime = lesson.studyTime,
            watched = lesson.watched,
        )
    }

@Composable
private fun LessonRow(
    lesson: ZhsLesson,
    progress: ZhsStudyProgress?,
    enabled: Boolean,
    onBrush: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusIcon(watched = lesson.watched, noVideo = lesson.noVideo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                lesson.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                lessonNote(lesson.watched, lesson.sec, lesson.studyTime, lesson.noVideo),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!lesson.noVideo && lesson.videoId > 0) BrushAction(progress, enabled, onBrush)
    }
}

@Composable
private fun VideoRow(
    video: ZhsVideo,
    progress: ZhsStudyProgress?,
    enabled: Boolean,
    onBrush: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 14.dp, top = 2.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusIcon(watched = video.watched, noVideo = false)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                video.name,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                lessonNote(video.watched, video.sec, video.studyTime, false),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BrushAction(progress, enabled, onBrush)
    }
}

/** 每节的刷课按钮与实时进度。 */
@Composable
private fun BrushAction(progress: ZhsStudyProgress?, enabled: Boolean, onBrush: () -> Unit) {
    when (progress?.status) {
        ZhsStudyStatus.RUNNING, null -> {
            if (progress != null && progress.status == ZhsStudyStatus.RUNNING) {
                Text(
                    "${progress.percent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(
                onClick = onBrush,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text("刷课", style = MaterialTheme.typography.labelMedium)
            }
        }
        ZhsStudyStatus.DONE -> {
            if (progress.addedSec > 0) {
                Text(
                    "+${progress.addedSec}s",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            TextButton(
                onClick = onBrush,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text("再刷", style = MaterialTheme.typography.labelMedium)
            }
        }
        ZhsStudyStatus.CAPTCHA -> {
            Text(
                "需验证",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun StatusIcon(watched: Boolean, noVideo: Boolean) {
    val (icon, tint) = when {
        noVideo -> Icons.Outlined.RemoveCircleOutline to MaterialTheme.colorScheme.outline
        watched -> Icons.Outlined.CheckCircle to MaterialTheme.colorScheme.primary
        else -> Icons.Outlined.PlayCircleOutline to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
}

private fun lessonNote(watched: Boolean, sec: Int, studyTime: Int, noVideo: Boolean): String = when {
    noVideo -> "无视频"
    watched -> "已完成 · ${formatSeconds(sec)}"
    sec > 0 -> "已学 ${formatSeconds(studyTime)} / ${formatSeconds(sec)}"
    studyTime > 0 -> "已学 ${formatSeconds(studyTime)}"
    else -> "未开始"
}

/** 秒 → `h:mm:ss` / `m:ss`。 */
internal fun formatSeconds(total: Int): String {
    val safe = total.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

// ---------------------------------------------------------------- 成绩

@Composable
internal fun ReportContent(
    course: ZhsCourse,
    loader: Loader<ZhsReport>,
    onOpenAccount: () -> Unit,
    bottomPadding: Dp,
) {
    val report = loader.data
    when {
        loader.loading && report == null -> CxColdStartLoading(
            text = "正在读取成绩",
            resetKey = loader.retryKey,
            onRetry = loader::retry,
        )

        loader.error != null && report == null -> ErrorOrExpired(
            message = loader.error.orEmpty(),
            expired = loader.expired,
            onOpenAccount = onOpenAccount,
            onRetry = loader::retry,
        )

        report == null -> SdgyMessage(
            text = "暂时没有成绩数据",
            modifier = Modifier.fillMaxSize(),
            onRetry = loader::retry,
        )

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 24.dp + bottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "total") { TotalScoreCard(report, course) }
            if (report.learnProgress != null || report.avgProgress != null) {
                item(key = "progress") { ProgressSection(report) }
            }
            if (report.habit != null) {
                item(key = "habit") { HabitCard(report.habit, report.courseStartTime, report.courseEndTime) }
            }
            if (report.qaStat != null) {
                item(key = "qa") { QaScoreCard(report.qaStat) }
            }
            if (report.knowledgeMaster != null) {
                item(key = "master") { KnowledgeCard(report.knowledgeMaster) }
            }
            item(key = "exams") { ExamsSection(report.exams) }
        }
    }
}

@Composable
private fun TotalScoreCard(report: ZhsReport, course: ZhsCourse) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "课程总分",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        formatScore(report.totalScore),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    if (course.shared) "共享课" else "翻转课",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            val parts = listOf(
                "平时成绩" to report.usualScore,
                "考试成绩" to report.examScore,
                "见面课" to report.meetScore,
                "论坛分" to report.bbsScore,
                "期末成绩" to report.finalScore,
                "课程成绩" to report.courseScore,
            ).filter { it.second != null }
            if (parts.isNotEmpty()) {
                HorizontalDivider()
                parts.forEach { (label, value) ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            formatScore(value),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressSection(report: ZhsReport) {
    val mine = progressPercent(report.learnProgress)
    val average = progressPercent(report.avgProgress)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("学习进度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            ProgressBar(label = "我的进度", percent = mine, emphasized = true)
            ProgressBar(label = "班级平均", percent = average, emphasized = false)
        }
    }
}

@Composable
private fun ProgressBar(label: String, percent: Int?, emphasized: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                percent?.let { "$it%" } ?: "—",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
        }
        LinearProgressIndicator(
            progress = { (percent ?: 0) / 100f },
            modifier = Modifier.fillMaxWidth(),
            color = if (emphasized) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.secondary
            },
        )
    }
}

@Composable
private fun HabitCard(habit: ZhsHabit, start: String, end: String) {
    InfoCard(title = "学习习惯") {
        InfoRow("习惯分", formatScore(habit.score))
        InfoRow("规律学习", "${habit.regularDays} 天 / 需要 ${habit.needDays} 天")
        InfoRow("建议每日", "${habit.suggestTime} 分钟")
        InfoRow("累计学习", "${habit.totalStudyDay} 天")
        if (start.isNotBlank() || end.isNotBlank()) {
            InfoRow("课程时间", listOf(start, end).filter { it.isNotBlank() }.joinToString(" ~ "))
        }
    }
}

@Composable
private fun QaScoreCard(stat: ZhsQaStat) {
    InfoCard(title = "问答互动") {
        InfoRow("问答分", formatScore(stat.score))
        InfoRow("我的提问 / 回答", "${stat.myAsk} / ${stat.myAnswer}")
        if (stat.validAsk != null || stat.validAnswer != null) {
            InfoRow(
                "有效提问 / 有效回答",
                "${stat.validAsk ?: 0} / ${stat.validAnswer ?: 0}",
            )
        }
        InfoRow("老师回答", "${stat.teacherAnswer}")
        if (stat.hotQuestion.isNotBlank()) {
            InfoRow("热门问题", stat.hotQuestion)
        }
        if (stat.hotAnswer.isNotBlank()) {
            InfoRow("热门回答", stat.hotAnswer)
        }
    }
}

@Composable
private fun KnowledgeCard(master: Double) {
    val percent = progressPercent(master)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("知识点掌握", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            ProgressBar(label = "掌握度", percent = percent, emphasized = true)
        }
    }
}

@Composable
private fun ExamsSection(exams: List<ZhsExam>) {
    InfoCard(title = "考试记录") {
        if (exams.isEmpty()) {
            Text(
                "暂无考试记录",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            exams.forEach { exam ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            exam.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val note = listOfNotNull(exam.note, exam.status)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        if (note.isNotBlank()) {
                            Text(
                                note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        exam.score ?: "—",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 分数按整数/一位小数显示，未知用「—」。 */
internal fun formatScore(value: Double?): String {
    if (value == null || value.isNaN()) return "—"
    return if (value == value.toLong().toDouble()) {
        value.toLong().toString()
    } else {
        String.format(java.util.Locale.CHINA, "%.1f", value)
    }
}

// ---------------------------------------------------------------- 问答

@Composable
internal fun QaContent(
    course: ZhsCourse,
    repo: ZhsRepository,
    qa: QaState,
    onOpenAccount: () -> Unit,
    onOpenQuestion: (ZhsQuestion) -> Unit,
    bottomPadding: Dp,
) {
    AutoLoadQuestions(qa) { repo.questions(course, qa.newest).questions }
    QuestionList(course, repo, qa, onOpenAccount, onOpenQuestion, bottomPadding)
}

@Composable
private fun QuestionList(
    course: ZhsCourse,
    repo: ZhsRepository,
    qa: QaState,
    onOpenAccount: () -> Unit,
    onOpenQuestion: (ZhsQuestion) -> Unit,
    bottomPadding: Dp,
) {
    val questions = qa.questions
    val listState = rememberLazyListState()
    // 切换排序等于换一批问题，回到顶部；从回答详情返回时本页仍在任务栈里，位置自然保留。
    fun switchOrder(newest: Boolean) {
        qa.switchMode(newest)
        listState.requestScrollToItem(0)
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = !qa.newest,
                onClick = { switchOrder(false) },
                label = { Text("最热") },
            )
            FilterChip(
                selected = qa.newest,
                onClick = { switchOrder(true) },
                label = { Text("最新") },
            )
            TextButton(onClick = { qa.askFormOpen = !qa.askFormOpen }) { Text("提问") }
            TextButton(onClick = {
                qa.aiDialogOpen = true
                qa.askFormOpen = false
            }) { Text("AI") }
            Spacer(Modifier.weight(1f))
            Text(
                "共 ${questions?.size ?: 0} 条",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (qa.askFormOpen) AskQuestionForm(course = course, repo = repo, qa = qa)
        if (qa.aiDialogOpen) AiDialog(course = course, repo = repo, qa = qa)
        when {
            qa.loading && questions == null -> CxColdStartLoading(
                text = "正在读取问答",
                resetKey = qa.retryKey,
                onRetry = qa::retry,
            )

            qa.error != null && questions == null -> ErrorOrExpired(
                message = qa.error.orEmpty(),
                expired = qa.expired,
                onOpenAccount = onOpenAccount,
                onRetry = qa::retry,
            )

            questions == null || questions.isEmpty() -> SdgyMessage(
                text = "这门课还没有问答",
                modifier = Modifier.fillMaxSize(),
                onRetry = qa::retry,
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 16.dp + bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                qa.error?.let { text ->
                    item(key = "error") {
                        Text(
                            "刷新失败：$text",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                itemsIndexed(questions, key = { _, q -> q.id }) { index, question ->
                    QuestionCard(index + 1, question) { onOpenQuestion(question) }
                }
            }
        }
    }
}

/** 手动提问：照网页「提问」表单，发布成功后刷新列表。 */
@Composable
private fun AskQuestionForm(course: ZhsCourse, repo: ZhsRepository, qa: QaState) {
    val scope = rememberCoroutineScope()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = qa.askDraft,
                onValueChange = { qa.askDraft = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("写下你的问题…") },
                minLines = 2,
                maxLines = 4,
                enabled = !qa.askPublishing,
            )
            qa.askError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            qa.askNotice?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (qa.askPublishing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(8.dp))
                }
                Button(
                    onClick = {
                        val text = qa.askDraft.trim()
                        if (text.isBlank()) {
                            qa.askError = "请输入内容"
                            return@Button
                        }
                        if (qa.askPublishing) return@Button
                        qa.askPublishing = true
                        qa.askError = null
                        qa.askNotice = null
                        val generationAtStart = ZhsAuthCenter.generation.value
                        scope.launch {
                            try {
                                repo.askQuestion(course, text)
                                qa.askDraft = ""
                                qa.askNotice = "发布成功"
                                qa.retry()
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Throwable) {
                                qa.askError = "发布失败：" + error.zhsMessage()
                                if ((error as? ZhsException)?.kind == ZhsErrorKind.EXPIRED &&
                                    ZhsAuthCenter.generation.value == generationAtStart
                                ) {
                                    ZhsAuthCenter.requestRelogin()
                                }
                            } finally {
                                qa.askPublishing = false
                            }
                        }
                    },
                    enabled = !qa.askPublishing,
                ) { Text("发布问题") }
            }
        }
    }
}

/**
 * 网页同款「AI 自动操作」弹窗：配置提问/回答次数与回答排序，串行执行并显示日志。
 *
 * 次数范围对齐网页：提问 0–20（默认 3），回答 0–50（默认 5），0 表示只做另一项；每两步之间留间隔，
 * 单次失败只记录日志继续，不循环重试，降低知到风控风险。
 */
@Composable
private fun AiDialog(course: ZhsCourse, repo: ZhsRepository, qa: QaState) {
    if (!qa.aiDialogOpen) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun start() {
        if (qa.aiPanelRunning) return
        if (!LlmAssistant.hasConfiguredModel(context)) {
            qa.aiLogs = listOf(LlmAssistant.NO_CONFIG_MESSAGE)
            return
        }
        val askCount = qa.aiAskCountText.trim().toIntOrNull()
        val answerCount = qa.aiAnswerCountText.trim().toIntOrNull()
        if (askCount == null || askCount !in 0..QaState.AI_ASK_MAX ||
            answerCount == null || answerCount !in 0..QaState.AI_ANSWER_MAX
        ) {
            qa.aiConfigError =
                "提问次数需为 0–${QaState.AI_ASK_MAX}，回答次数需为 0–${QaState.AI_ANSWER_MAX}"
            return
        }
        if (askCount == 0 && answerCount == 0) {
            qa.aiConfigError = "提问和回答至少选一项"
            return
        }
        qa.aiConfigError = null
        qa.aiLogs = emptyList()
        qa.aiPanelRunning = true
        val orderNewest = qa.aiOrderNewest
        val generationAtStart = ZhsAuthCenter.generation.value
        qa.aiPanelJob = scope.launch {
            var needRefresh = false
            try {
                val targets = if (answerCount == 0) {
                    emptyList()
                } else {
                    try {
                        repo.questions(course, orderNewest).questions.take(answerCount)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        qa.aiLogs = qa.aiLogs + "读取待回答的问题失败：${error.zhsMessage()}"
                        emptyList()
                    }
                }
                targets.forEachIndexed { index, question ->
                    if (!qa.aiPanelRunning) return@launch
                    qa.aiCurrentLabel = "回答 ${index + 1}/${targets.size}"
                    qa.aiCurrentInput = buildString {
                        append("问题：").append(question.content)
                        if (question.answerCount > 0) {
                            append("\n已有回答 ").append(question.answerCount).append(" 条")
                        }
                    }
                    qa.aiCurrentOutput = ""
                    qa.aiCurrentStatus = "生成中…"
                    val result = aiGenerateAnswer(context, course, question.content) {
                        qa.aiCurrentOutput += it
                    }
                    val answer = result.text
                    when {
                        result.error != null -> {
                            qa.aiCurrentStatus = result.error
                            qa.aiLogs = qa.aiLogs + "回答 ${index + 1}/${targets.size}：${result.error}"
                        }

                        result.incomplete || answer == null -> {
                            if (answer != null) qa.aiCurrentOutput = answer
                            qa.aiCurrentStatus = "生成内容不完整，未发布"
                            qa.aiLogs = qa.aiLogs + "回答 ${index + 1}/${targets.size}：生成内容不完整，已跳过"
                        }

                        else -> {
                            qa.aiCurrentOutput = answer
                            try {
                                repo.submitAnswer(course, question.id, answer)
                                qa.aiCurrentStatus = "已发布"
                                qa.aiLogs = qa.aiLogs + "回答 ${index + 1}/${targets.size}：已发布"
                                needRefresh = true
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Throwable) {
                                qa.aiCurrentStatus = "发布失败：" + error.zhsMessage()
                                qa.aiLogs = qa.aiLogs + "回答 ${index + 1}/${targets.size}：发布失败（${error.zhsMessage()}）"
                                if ((error as? ZhsException)?.kind == ZhsErrorKind.EXPIRED) {
                                    if (ZhsAuthCenter.generation.value == generationAtStart) {
                                        ZhsAuthCenter.requestRelogin()
                                    }
                                    return@launch
                                }
                            }
                        }
                    }
                    delay(AI_PUBLISH_INTERVAL_MS)
                }
                for (index in 1..askCount) {
                    if (!qa.aiPanelRunning) return@launch
                    qa.aiCurrentLabel = "提问 $index/$askCount"
                    qa.aiCurrentInput = buildString {
                        append("课程：").append(course.name)
                        if (course.teacher.isNotBlank()) append("；教师：").append(course.teacher)
                        if (course.school.isNotBlank()) append("；学校：").append(course.school)
                    }
                    qa.aiCurrentOutput = ""
                    qa.aiCurrentStatus = "生成中…"
                    val result = aiGenerateQuestion(context, course) {
                        qa.aiCurrentOutput += it
                    }
                    val question = result.text
                    when {
                        result.error != null -> {
                            qa.aiCurrentStatus = result.error
                            qa.aiLogs = qa.aiLogs + "提问 $index/$askCount：${result.error}"
                        }

                        result.incomplete || question == null -> {
                            if (question != null) qa.aiCurrentOutput = question
                            qa.aiCurrentStatus = "生成内容不完整，未发布"
                            qa.aiLogs = qa.aiLogs + "提问 $index/$askCount：生成内容不完整，已跳过"
                        }

                        else -> {
                            qa.aiCurrentOutput = question
                            qa.aiQuestion = question
                            try {
                                repo.askQuestion(course, question)
                                // 日志里保留完整问题，方便核对真正发布出去的内容。
                                qa.aiCurrentStatus = "已发布"
                                qa.aiLogs = qa.aiLogs + "提问 $index/$askCount：已发布「$question」"
                                qa.aiQuestion = ""
                                needRefresh = true
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Throwable) {
                                qa.aiCurrentStatus = "发布失败：" + error.zhsMessage()
                                qa.aiLogs = qa.aiLogs + "提问 $index/$askCount：发布失败（${error.zhsMessage()}）"
                                if ((error as? ZhsException)?.kind == ZhsErrorKind.EXPIRED) {
                                    if (ZhsAuthCenter.generation.value == generationAtStart) {
                                        ZhsAuthCenter.requestRelogin()
                                    }
                                    return@launch
                                }
                            }
                        }
                    }
                    delay(AI_PUBLISH_INTERVAL_MS)
                }
            } finally {
                qa.aiPanelRunning = false
                qa.aiPanelJob = null
                if (needRefresh) qa.retry()
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!qa.aiPanelRunning) qa.aiDialogOpen = false
        },
        title = { Text("AI 自动操作") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = qa.aiAskCountText,
                        onValueChange = { input ->
                            qa.aiAskCountText = input.filter(Char::isDigit)
                            qa.aiConfigError = null
                        },
                        label = { Text("提问次数") },
                        singleLine = true,
                        enabled = !qa.aiPanelRunning,
                        modifier = Modifier.width(120.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("0–${QaState.AI_ASK_MAX}", style = MaterialTheme.typography.labelSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = qa.aiAnswerCountText,
                        onValueChange = { input ->
                            qa.aiAnswerCountText = input.filter(Char::isDigit)
                            qa.aiConfigError = null
                        },
                        label = { Text("回答次数") },
                        singleLine = true,
                        enabled = !qa.aiPanelRunning,
                        modifier = Modifier.width(120.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("0–${QaState.AI_ANSWER_MAX}", style = MaterialTheme.typography.labelSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("回答对象", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = !qa.aiOrderNewest,
                        onClick = { if (!qa.aiPanelRunning) qa.aiOrderNewest = false },
                        label = { Text("最热") },
                    )
                    Spacer(Modifier.width(6.dp))
                    FilterChip(
                        selected = qa.aiOrderNewest,
                        onClick = { if (!qa.aiPanelRunning) qa.aiOrderNewest = true },
                        label = { Text("最新") },
                    )
                }
                if (!LlmAssistant.hasConfiguredModel(context)) {
                    LlmSetupAction(LlmAssistant.NO_CONFIG_MESSAGE)
                }
                qa.aiConfigError?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (qa.aiPanelRunning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("正在执行…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (qa.aiCurrentLabel.isNotBlank()) {
                    Text(
                        "当前任务 · ${qa.aiCurrentLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "输入：${qa.aiCurrentInput}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("输出：", style = MaterialTheme.typography.bodySmall)
                    Text(
                        qa.aiCurrentOutput.ifBlank { "生成中…" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (qa.aiCurrentStatus.isNotBlank()) {
                        val failed = qa.aiCurrentStatus.contains("失败") ||
                            qa.aiCurrentStatus.contains("不完整")
                        Text(
                            qa.aiCurrentStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (failed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
                if (qa.aiLogs.isNotEmpty()) {
                    Text("进度", style = MaterialTheme.typography.labelMedium)
                    qa.aiLogs.takeLast(8).forEach { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (qa.aiPanelRunning) {
                        qa.aiPanelJob?.cancel()
                        qa.aiPanelJob = null
                        qa.aiPanelRunning = false
                    } else {
                        start()
                    }
                },
            ) {
                Text(
                    when {
                        qa.aiPanelRunning -> "停止"
                        // 本轮已经跑完时不再叫「开始」，避免和结束态混淆。
                        qa.aiLogs.isNotEmpty() -> "再执行一次"
                        else -> "开始"
                    },
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!qa.aiPanelRunning) qa.aiDialogOpen = false },
                enabled = !qa.aiPanelRunning,
            ) { Text("关闭") }
        },
    )
}

/** AI 生成结果：成功、疑似截断（不能发布）或失败。 */
private data class AiGenResult(
    val text: String? = null,
    val incomplete: Boolean = false,
    val error: String? = null,
)

private suspend fun aiGenerateQuestion(
    context: android.content.Context,
    course: ZhsCourse,
    onDelta: ((String) -> Unit)? = null,
): AiGenResult {
    val builder = StringBuilder()
    var failure: String? = null
    var stopReason: String? = null
    // 推理模型会把 reasoning 计入 completion tokens，200 会半句就 finish。
    LlmAssistant.streamPrompt(
        context = context,
        prompt = ZhsQaAi.questionPrompt(
            courseName = course.name,
            teacher = course.teacher,
            school = course.school,
        ),
        system = ZhsQaAi.QUESTION_SYSTEM,
        temperature = 0.7,
        maxTokens = 1_024,
        source = "知到问答",
    ).collect { event ->
        when (event) {
            is LlmStreamEvent.TextDelta -> ZhsQaAi.appendableDelta(event.text)?.let {
                builder.append(it)
                onDelta?.invoke(it)
            }

            is LlmStreamEvent.ReasoningDelta -> Unit
            is LlmStreamEvent.Completed -> stopReason = event.stopReason
            is LlmStreamEvent.Failed -> failure = event.message
        }
    }
    if (failure != null) return AiGenResult(error = failure)
    val text = ZhsQaAi.sanitizeQuestion(ZhsQaAi.clean(builder.toString()))
    if (text.isBlank()) return AiGenResult(error = "AI 没有生成可发布的问题")
    if (ZhsQaAi.looksIncomplete(text, stopReason)) return AiGenResult(text = text, incomplete = true)
    return AiGenResult(text = text)
}

private suspend fun aiGenerateAnswer(
    context: android.content.Context,
    course: ZhsCourse,
    question: String,
    onDelta: ((String) -> Unit)? = null,
): AiGenResult {
    val builder = StringBuilder()
    var failure: String? = null
    var stopReason: String? = null
    LlmAssistant.streamPrompt(
        context = context,
        prompt = ZhsQaAi.answerPrompt(courseName = course.name, question = question),
        system = ZhsQaAi.ANSWER_SYSTEM,
        temperature = 0.5,
        maxTokens = 2_048,
        source = "知到问答",
    ).collect { event ->
        when (event) {
            is LlmStreamEvent.TextDelta -> ZhsQaAi.appendableDelta(event.text)?.let {
                builder.append(it)
                onDelta?.invoke(it)
            }

            is LlmStreamEvent.ReasoningDelta -> Unit
            is LlmStreamEvent.Completed -> stopReason = event.stopReason
            is LlmStreamEvent.Failed -> failure = event.message
        }
    }
    if (failure != null) return AiGenResult(error = failure)
    val text = ZhsQaAi.clean(builder.toString())
    if (text.isBlank()) return AiGenResult(error = "AI 没有生成可发布的内容")
    if (ZhsQaAi.looksIncomplete(text, stopReason)) return AiGenResult(text = text, incomplete = true)
    return AiGenResult(text = text)
}

@Composable
private fun QuestionCard(index: Int, question: ZhsQuestion, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    index.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    question.content,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "回答 ${question.answerCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    question.hotValue?.let {
                        Text(
                            "热度 $it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (question.asker.isNotBlank()) {
                        Text(
                            question.asker,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (question.school.isNotBlank()) {
                        Text(
                            question.school,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                // 时间单独一行、不换行，宽度不够时按尾省略，绝不竖排。
                if (question.time.isNotBlank()) {
                    Text(
                        question.time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** 回答详情页的正文：加载回答、AI 回答草稿与发布。返回由所在 Activity/顶栏负责。 */
@Composable
internal fun AnswerContent(
    course: ZhsCourse,
    repo: ZhsRepository,
    questionId: String,
    qa: QaAnswerState,
    questionHint: ZhsQuestion? = null,
    bottomPadding: Dp,
    topPadding: Dp = 0.dp,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val authGeneration by ZhsAuthCenter.generation.collectAsState()

    fun generateAiAnswer() {
        if (qa.aiAnswerLoading) return
        if (!LlmAssistant.hasConfiguredModel(context)) {
            qa.aiAnswerError = LlmAssistant.NO_CONFIG_MESSAGE
            return
        }
        // 回答接口没带回正文时用列表页暂存的问题兜底，AI 回答不因缺正文而不可用。
        val questionText = qa.answers?.questionContent?.takeIf { it.isNotBlank() }
            ?: questionHint?.content?.takeIf { it.isNotBlank() }
        if (questionText == null) {
            qa.aiAnswerError = "问题内容还没加载好，请稍后重试"
            return
        }
        qa.cancelAiAnswer()
        // AI 生成覆盖编辑框内容，避免与用户已输入的草稿拼接。
        qa.draft = ""
        qa.aiAnswerError = null
        qa.submitNotice = null
        qa.aiAnswerLoading = true
        qa.aiAnswerJob = scope.launch {
            var failure: String? = null
            var stopReason: String? = null
            try {
                val contextAnswers = qa.answers?.answers?.map { it.content }.orEmpty()
                // 整个流式生成限时 30 秒；超时保留已生成草稿并给出可读提示，
                // 用户主动取消仍按协程取消向上传播，不当作超时。
                val timedOut = withTimeoutOrNull(AI_ANSWER_TIMEOUT_MS) {
                    LlmAssistant.streamPrompt(
                        context = context,
                        prompt = ZhsQaAi.answerPrompt(
                            courseName = course.name,
                            question = questionText,
                            existingAnswers = contextAnswers,
                        ),
                        system = ZhsQaAi.ANSWER_SYSTEM,
                        temperature = 0.5,
                        maxTokens = 2_048,
                        source = "知到问答",
                    ).collect { event ->
                        when (event) {
                            is LlmStreamEvent.TextDelta ->
                                ZhsQaAi.appendableDelta(event.text)?.let { qa.draft += it }

                            is LlmStreamEvent.ReasoningDelta -> Unit
                            is LlmStreamEvent.Completed -> stopReason = event.stopReason
                            is LlmStreamEvent.Failed -> failure = event.message
                        }
                    }
                } == null
                if (timedOut) {
                    qa.aiAnswerError = "AI 请求超时，请稍后重试"
                    return@launch
                }
                if (failure != null) {
                    qa.aiAnswerError = ZhsQaAi.failureMessage(failure)
                    return@launch
                }
                val text = ZhsQaAi.clean(qa.draft)
                if (text.isBlank()) {
                    qa.aiAnswerError = "AI 没有生成可发布的内容"
                    return@launch
                }
                if (ZhsQaAi.looksIncomplete(text, stopReason)) {
                    qa.aiAnswerError = "生成内容不完整，草稿已保留未发布，请重试"
                    return@launch
                }
                qa.draft = text
                // 生成完直接按网页逻辑发布一次；失败保留草稿供重试，不自动循环。
                val generationAtStart = ZhsAuthCenter.generation.value
                qa.submitting = true
                qa.submitError = null
                try {
                    repo.submitAnswer(course, questionId, text)
                    qa.draft = ""
                    qa.submitNotice = "AI 回答已发布"
                    qa.answersKey++
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    qa.aiAnswerError = "已生成但发布失败：" + error.zhsMessage() + "（草稿已保留，可重试）"
                    if ((error as? ZhsException)?.kind == ZhsErrorKind.EXPIRED &&
                        ZhsAuthCenter.generation.value == generationAtStart
                    ) {
                        ZhsAuthCenter.requestRelogin()
                    }
                } finally {
                    qa.submitting = false
                }
            } finally {
                qa.aiAnswerLoading = false
                qa.aiAnswerJob = null
            }
        }
    }

    LaunchedEffect(questionId, qa.answersKey, authGeneration) {
        qa.answersLoading = true
        qa.answersError = null
        val generationAtStart = authGeneration
        try {
            qa.answers = repo.answers(course, questionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            qa.answersError = e.zhsMessage()
            if ((e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED &&
                authGeneration == generationAtStart
            ) {
                ZhsAuthCenter.requestRelogin()
            }
        } finally {
            qa.answersLoading = false
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp + topPadding,
                bottom = 4.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "question") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            qa.answers?.questionContent?.takeIf { it.isNotBlank() }
                                ?: questionHint?.content?.takeIf { it.isNotBlank() }
                                ?: "正在读取问题…",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        qa.answers?.let { page ->
                            Text(
                                "${page.answers.size} 个回答",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            val answerPage = qa.answers
            when {
                qa.answersLoading && answerPage == null -> item(key = "loading") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }

                qa.answersError != null && answerPage == null -> item(key = "error") {
                    SdgyMessage(
                        text = qa.answersError.orEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        onRetry = { qa.answersKey++ },
                    )
                }

                answerPage?.answers.isNullOrEmpty() -> item(key = "empty") {
                    Text(
                        "还没有人回答，来写第一个回答吧",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                else -> itemsIndexed(answerPage!!.answers) { _, answer ->
                    AnswerCard(answer)
                }
            }
            item(key = "composer") {
                AnswerComposer(
                    qa = qa,
                    enabled = !qa.submitting,
                    onAiAnswer = ::generateAiAnswer,
                    onSubmit = {
                        val text = qa.draft.trim()
                        if (text.isEmpty() || qa.submitting) return@AnswerComposer
                        scope.launch {
                            qa.submitting = true
                            qa.submitError = null
                            qa.submitNotice = null
                            try {
                                repo.submitAnswer(course, questionId, text)
                                qa.draft = ""
                                qa.submitNotice = "回答已提交"
                                qa.answersKey++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                qa.submitError = e.zhsMessage()
                                if ((e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED) {
                                    ZhsAuthCenter.requestRelogin()
                                }
                            } finally {
                                qa.submitting = false
                            }
                        }
                    },
                )
            }
            item(key = "bottom-space") { Spacer(Modifier.height(8.dp + bottomPadding)) }
        }
    }
}

@Composable
private fun AnswerCard(answer: ZhsAnswer) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (answer.author.isNotBlank()) {
                    Text(
                        answer.author,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (answer.teacher) {
                    Text(
                        "老师",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (answer.time.isNotBlank()) {
                    Text(
                        answer.time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(answer.content, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** 未配置模型时的引导：一句说明 + 直接打开大模型设置页的按钮。 */
@Composable
private fun LlmSetupAction(message: String) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = { PageActivity.start(context, Routes.llmSettings()) }) {
            Text("去配置大模型 API")
        }
    }
}

@Composable
private fun AnswerComposer(
    qa: QaAnswerState,
    enabled: Boolean,
    onAiAnswer: () -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = qa.draft,
            onValueChange = { qa.draft = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("我来回答") },
            minLines = 2,
            maxLines = 5,
            enabled = enabled,
        )
        qa.submitError?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        qa.aiAnswerError?.let { message ->
            if (message == LlmAssistant.NO_CONFIG_MESSAGE) {
                LlmSetupAction(message)
            } else {
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        qa.submitNotice?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onAiAnswer, enabled = enabled && !qa.aiAnswerLoading) {
                Text("AI 回答")
            }
            if (qa.aiAnswerLoading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(8.dp))
                TextButton(onClick = qa::cancelAiAnswer) { Text("取消") }
            }
            Spacer(Modifier.weight(1f))
            if (qa.submitting) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(10.dp))
            }
            Button(
                onClick = onSubmit,
                enabled = enabled && !qa.aiAnswerLoading && qa.draft.isNotBlank(),
            ) {
                Text("提交回答")
            }
        }
    }
}

