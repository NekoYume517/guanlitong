package com.sdmu.guanlitong.ui.rating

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sdmu.guanlitong.data.SettingsStore
import com.sdmu.guanlitong.data.rating.RatingApiException
import com.sdmu.guanlitong.data.rating.RatingCourseKey
import com.sdmu.guanlitong.data.rating.RatingCourseTarget
import com.sdmu.guanlitong.data.rating.RatingHistory
import com.sdmu.guanlitong.data.rating.RatingLoginRequiredException
import com.sdmu.guanlitong.data.rating.RatingRepository
import com.sdmu.guanlitong.data.rating.RatingSource
import com.sdmu.guanlitong.data.rating.RatingWindow
import com.sdmu.guanlitong.data.rating.RemoteRating
import com.sdmu.guanlitong.ui.components.LoginRequired
import com.sdmu.guanlitong.ui.format.formatMonthDayTime
import kotlinx.coroutines.launch

/**
 * 「我的评价」：只显示当前学年窗口内、本设备提交的评价。
 *
 * 这里只允许修改和删除，不提供新增；新增只能从课表课程详情进入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RatingHistoryScreen(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenPrivacy: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { RatingRepository(context) }
    val settings = remember { SettingsStore(context) }
    val idlePromptEnabled by settings.ratingIdlePromptEnabled.collectAsState()
    val scope = rememberCoroutineScope()
    var identity by remember { mutableStateOf(repository.identityKey()) }
    var history by remember { mutableStateOf<RatingHistory?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<RatingCourseTarget?>(null) }
    var deleting by remember { mutableStateOf<RemoteRating?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(refresh) {
        identity = repository.identityKey()
        if (identity == null) {
            history = null
            error = null
            loading = false
            return@LaunchedEffect
        }
        if (!repository.configured) {
            history = null
            error = "评价服务未配置"
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            history = repository.myRatings()
        } catch (e: RatingLoginRequiredException) {
            identity = null
        } catch (e: RatingApiException) {
            error = e.message ?: "暂时取不到评价记录"
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "暂时取不到评价记录"
        } finally {
            loading = false
        }
    }

    // 从账号页或评价 sheet 回来时，登录身份可能已经变化：变了才重新拉取。
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val current = repository.identityKey()
                if (current != identity) {
                    identity = current
                    refresh++
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun delete(item: RemoteRating) {
        scope.launch {
            try {
                repository.delete(item.id)
                error = null
                refresh++
            } catch (e: RatingLoginRequiredException) {
                identity = null
            } catch (e: RatingApiException) {
                error = e.message ?: "删除失败，稍后再试"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "删除失败，稍后再试"
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("我的评价") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            IdlePromptSwitchRow(
                checked = idlePromptEnabled,
                onCheckedChange = settings::setRatingIdlePromptEnabled,
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    identity == null -> LoginRequired(
                        onLogin = onOpenAccount,
                        supportingText = "登录教务或山管后，才能查看自己提交的评价",
                    )
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LinearWavyProgressIndicator(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 48.dp),
                        )
                    }
                    error != null && history == null -> Column(
                        Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            error.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { refresh++ }) { Text("重试") }
                    }
                    else -> {
                        val items = history?.items.orEmpty()
                        if (items.isEmpty()) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                error?.let { message ->
                                    Text(
                                        message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    Spacer(Modifier.height(12.dp))
                                }
                                Text("本期还没有评价", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "只显示当前窗口内、本设备提交的评价；新增请从课表课程详情进入",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 60.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                error?.let { message ->
                                    item(key = "error") {
                                        Text(
                                            message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                                items(items, key = { it.id }) { item ->
                                    HistoryItem(
                                        item = item,
                                        onEdit = { editing = targetOf(item) },
                                        onDelete = { deleting = item },
                                    )
                                }
                            }
                        }
                    }
                }

            // 隐私说明只在这里放一个小字入口，不占「我的」设置列表的位置。
            Text(
                "评价隐私说明",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .clickable(onClick = onOpenPrivacy)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        }
    }

    editing?.let { target ->
        RatingSheet(
            target = target,
            onDismiss = { editing = null },
            onLogin = onOpenAccount,
            onSubmitted = { refresh++ },
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除这条评价？") },
            text = { Text("删除后这门课的评分会从汇总里移除；本期窗口内还可以重新提交。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = null
                        delete(item)
                    },
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun IdlePromptSwitchRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("启动时提醒评价", style = MaterialTheme.typography.bodyLarge)
            Text(
                "打开 App 后提示当天最近的一节课",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun HistoryItem(
    item: RemoteRating,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val now = remember { System.currentTimeMillis() / 1000 }
    val editable = (item.canEdit || item.canDelete) &&
        RatingWindow.isOpen(item.createdAt, now) &&
        (item.editableUntil <= 0L || now < item.editableUntil)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.courseName.ifBlank { "课程" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    item.score?.let { String.format(java.util.Locale.US, "%.1f 分", it) }
                        ?: "${item.overall} 分",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            val submittedAt = if (item.createdAt > 0L) item.createdAt else item.updatedAt
            val meta = buildString {
                if (item.teacherName.isNotBlank()) append(item.teacherName)
                if (submittedAt > 0L) {
                    if (isNotEmpty()) append(" · ")
                    append(formatMonthDayTime(submittedAt * 1000))
                }
                if (isNotEmpty()) append(" · ")
                append(RatingWindow.editableText(item.editableUntil, now))
            }
            Text(
                meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (editable) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onEdit) { Text("修改") }
                    TextButton(onClick = onDelete) { Text("删除") }
                }
            } else {
                Text(
                    "本期评价窗口已结束",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun targetOf(item: RemoteRating): RatingCourseTarget = RatingCourseTarget(
    courseKey = item.courseKey,
    courseName = item.courseName,
    teacherName = item.teacherName,
    semester = item.semester.ifBlank { RatingCourseKey.currentSemester() },
    source = if (item.courseKey.startsWith("sdgy:")) RatingSource.Sdgy else RatingSource.Jwxt,
)