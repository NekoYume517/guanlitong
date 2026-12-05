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
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.zhs.ZhsAuthCenter
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsErrorKind
import com.sdmu.guanlitong.data.zhs.ZhsException
import com.sdmu.guanlitong.data.zhs.ZhsMeetClient
import com.sdmu.guanlitong.data.zhs.ZhsMeetItem
import com.sdmu.guanlitong.data.zhs.ZhsMeetSpeed
import com.sdmu.guanlitong.data.zhs.ZhsMeetStore
import com.sdmu.guanlitong.data.zhs.ZhsMeetTaskController
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.data.zhs.ZhsSession
import com.sdmu.guanlitong.data.zhs.ZhsSessionStore
import com.sdmu.guanlitong.service.ZhsMeetTaskService
import com.sdmu.guanlitong.ui.components.WavyProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 知到「见面课」：回放列表 + 上报速度选择 + 刷时长。
 *
 * 见面课不看播放进度，服务端只认「第 N 分钟看过」的标记，所以速度就是两次上报的间隔。
 * 选了速度后，卡片上按本场时长实时估算要花多久。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhsMeetScreen(
    course: ZhsCourse,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 账号参与缓存 key：换账号后不能读到上一个身份的列表和已报分钟。
    val repository = remember { ZhsRepository(context.applicationContext) }
    val store = remember(course, repository.account) {
        ZhsMeetStore(context.applicationContext, repository.account)
    }
    val task by ZhsMeetTaskController.state.collectAsState()
    val authGeneration by ZhsAuthCenter.generation.collectAsState()

    var items by remember(course, repository.account) {
        mutableStateOf(store.items(course.courseId))
    }
    var speed by remember(course) { mutableStateOf(ZhsMeetSpeed.Default) }
    var loading by remember(course) { mutableStateOf(false) }
    var confirmStart by remember(course) { mutableStateOf<ZhsMeetItem?>(null) }

    /** 会话缺失或已过期：拉起统一重登，不在这里自己摆错误。 */
    fun requireSession(): ZhsSession? {
        val session = ZhsSessionStore(context.applicationContext).session
        if (session == null || !session.hasTicket) {
            ZhsAuthCenter.requestRelogin()
            return null
        }
        return session
    }

    fun loadList() {
        scope.launch {
            loading = true
            try {
                val session = requireSession() ?: return@launch
                val client = ZhsMeetClient(session, course)
                val list = client.list().map { item ->
                    // 有回放的才去读时长，其余（校内讨论/未开播）不浪费请求。
                    if (!item.playable) return@map item
                    val videos = runCatching { client.videos(item.liveId) }.getOrDefault(emptyList())
                    item.copy(
                        // 多个视频各有自己的时长，总时长要相加，否则会少刷。
                        durationSec = videos.filter { it.durationSec > 0 }.sumOf { it.durationSec },
                        videoId = item.videoId.takeIf { it > 0 }
                            ?: (videos.firstOrNull { it.id > 0 }?.id ?: 0),
                        reportedMinutes = store.reported(item.liveId),
                    )
                }
                items = list
                list.forEach { store.put(course.courseId, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if ((e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED) {
                    ZhsAuthCenter.requestRelogin()
                } else {
                    Toast.makeText(context, e.message ?: "读取见面课失败", Toast.LENGTH_SHORT).show()
                }
            } finally {
                loading = false
            }
        }
    }

    // 重登成功后 generation 变化，自动重新拉取；旋转/重组不会重复请求。
    LaunchedEffect(course, authGeneration) { loadList() }

    // 任务终态提示：只弹一次。用 startedAt 作为本轮任务的唯一标识，
    // 重组、旋转（rememberSaveable 跨配置保留）都不会重复弹。
    var lastNotifiedAt by rememberSaveable(course) { mutableStateOf(0L) }
    LaunchedEffect(task) {
        val done = task?.takeIf { it.finished } ?: return@LaunchedEffect
        if (done.startedAt == lastNotifiedAt) return@LaunchedEffect
        lastNotifiedAt = done.startedAt
        val text = when {
            done.success -> "已刷完 ${done.doneMinutes} 分钟"
            done.message.contains("已手动停止") ->
                "已停止，完成 ${done.doneMinutes}/${done.totalMinutes} 分钟"
            else -> "刷时长失败：${done.message.ifBlank { "未知原因" }}"
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    fun refresh(item: ZhsMeetItem) {
        scope.launch {
            loading = true
            try {
                val session = requireSession() ?: return@launch
                val videos = ZhsMeetClient(session, course).videos(item.liveId)
                val duration = videos.filter { it.durationSec > 0 }.sumOf { it.durationSec }
                val updated = item.copy(
                    durationSec = duration,
                    videoId = videos.firstOrNull { it.id > 0 }?.id ?: 0,
                    reportedMinutes = store.reported(item.liveId),
                )
                store.put(course.courseId, updated)
                items = store.items(course.courseId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if ((e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED) {
                    ZhsAuthCenter.requestRelogin()
                } else {
                    Toast.makeText(context, e.message ?: "读取回放信息失败", Toast.LENGTH_SHORT).show()
                }
            } finally {
                loading = false
            }
        }
    }

    fun start(item: ZhsMeetItem) {
        if (requireSession() == null) return
        ZhsMeetTaskController.start(context, course, item, speed)
        val started = runCatching { ZhsMeetTaskService.start(context) }.isSuccess
        Toast.makeText(
            context,
            if (started) "已开始，离开页面也会继续" else "无法启动后台任务，离开页面可能中断",
            Toast.LENGTH_SHORT,
        ).show()
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("见面课", maxLines = 1) },
                subtitle = { Text(course.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = 24.dp + padding.calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "speed") {
                Card(colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("上报速度", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "见面课只认「第 N 分钟看过」的标记，速度就是两条之间的间隔。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ZhsMeetSpeed.values().forEach { option ->
                            val total = items.maxOfOrNull { it.totalMinutes } ?: 0
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = speed == option,
                                        onClick = { speed = option },
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = speed == option, onClick = null)
                                Column(Modifier.weight(1f)) {
                                    Text(option.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (total > 0) {
                                            "${option.detail} · 本场约 ${fmtEta(option.estimateSeconds(total))}"
                                        } else {
                                            option.detail
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val running = task?.takeIf { it.running }
            if (running != null) {
                item(key = "running") {
                    Card(colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    )) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(running.title, style = MaterialTheme.typography.titleSmall)
                            WavyProgress(
                                progress = { running.fraction },
                                modifier = Modifier.fillMaxWidth(),
                                waving = running.running,
                            )
                            Text(
                                "${running.doneMinutes}/${running.totalMinutes} 分钟 · ${running.message}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                                TextButton(onClick = { ZhsMeetTaskController.stop() }) { Text("停止") }
                            }
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "这门课还没有见面课。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(items, key = { it.liveId }) { item ->
                Card(colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                buildString {
                                    append(if (item.taskType == 2) "校内讨论 · 无回放" else "直播互动课")
                                    if (item.totalMinutes > 0) {
                                        append(" · 共 ${item.totalMinutes} 分钟 · 已报 ${item.reportedMinutes} 分钟")
                                    }
                                    if (item.totalScore > 0) {
                                        append(" · 进度分 ${item.progressScore}/${item.totalScore}")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (item.totalMinutes > 0) {
                                WavyProgress(
                                    progress = { item.percent / 100f },
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    waving = false,
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (item.totalMinutes <= 0) refresh(item) else confirmStart = item
                            },
                            enabled = running == null && item.playable,
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, Modifier.size(20.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(
                                when {
                                    !item.playable -> "无回放"
                                    item.totalMinutes <= 0 -> "读取"
                                    else -> "刷"
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // 开始前二次确认：说明耗时与行为，避免误触。
    confirmStart?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmStart = null },
            title = { Text("开始刷时长") },
            text = {
                Text(
                    "${target.title}\n\n" +
                        "按当前速度（${speed.label}）预计约 " +
                        "${fmtEta(speed.estimateSeconds(target.totalMinutes))}。\n" +
                        "每分钟会向服务器写一次记录；离开页面、锁屏也会继续，可随时停止。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmStart = null
                        start(target)
                    },
                ) { Text("开始") }
            },
            dismissButton = {
                TextButton(onClick = { confirmStart = null }) { Text("取消") }
            },
        )
    }
}

/** 秒数转人话：<60 显示秒，否则分。 */
internal fun fmtEta(seconds: Int): String = when {
    seconds <= 0 -> "0 秒"
    seconds < 60 -> "$seconds 秒"
    else -> "${seconds / 60} 分 ${seconds % 60} 秒"
}
