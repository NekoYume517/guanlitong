package com.sdmu.guanlitong.ui.cx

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxRepository
import com.sdmu.guanlitong.data.cx.CxSelfTestAnswerPage
import com.sdmu.guanlitong.data.cx.CxSelfTestItem
import com.sdmu.guanlitong.data.cx.CxSelfTestPreviewCache
import com.sdmu.guanlitong.data.cx.CxSelfTestRepository
import com.sdmu.guanlitong.data.cx.CxSelfTestStatus
import com.sdmu.guanlitong.data.cx.cxMessage
import com.sdmu.guanlitong.data.cx.CxSelfTestExportRepository
import com.sdmu.guanlitong.data.cx.CxSelfTestExportStore
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.sdgy.SdgyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 课程「自测」主页：全部自测 / 我的自测（待做、已完成），新建与删除。
 *
 * 只做模拟测验。新建、验证码、答题都是独立路由页（见 [CxSelfTestRequests]）；
 * 列表在新建/交卷返回后自动刷新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxSelfTestScreen(
    course: CxCourse?,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onCaptcha: (url: String, cpi: String, examId: String, answerId: String) -> Unit,
    onAnswer: (page: CxSelfTestAnswerPage, entryUrl: String, cpi: String, examId: String, answerId: String) -> Unit,
    onOpenExports: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repo = remember(context) { CxRepository(context.applicationContext) }
    val selfTestRepo = remember(repo) { CxSelfTestRepository(repo) }
    val exportRepo = remember(repo) { CxSelfTestExportRepository(repo) }
    val exportStore = remember(context) { CxSelfTestExportStore(context.applicationContext) }
    val previewCache = remember(context) { CxSelfTestPreviewCache(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val refreshVersion by CxSelfTestRequests.version.collectAsState()

    var cpi by remember(course) { mutableStateOf("") }
    var items by remember(course) { mutableStateOf<List<CxSelfTestItem>?>(null) }
    var loading by remember(course) { mutableStateOf(true) }
    var error by remember(course) { mutableStateOf<String?>(null) }
    var refreshKey by remember(course) { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf<CxSelfTestItem?>(null) }
    var entryLoading by remember { mutableStateOf(false) }
    var exportingItem by remember { mutableStateOf<CxSelfTestItem?>(null) }
    var exportDone by remember { mutableIntStateOf(0) }
    var exportTotal by remember { mutableIntStateOf(0) }

    LaunchedEffect(course, refreshKey, refreshVersion) {
        val target = course ?: return@LaunchedEffect
        loading = true
        error = null
        try {
            val currentCpi = cpi.ifBlank { selfTestRepo.cpi(target) }
            cpi = currentCpi
            items = selfTestRepo.list(target, currentCpi)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.cxMessage()
        } finally {
            loading = false
        }
    }

    fun exportItem(item: CxSelfTestItem) {
        val target = course ?: return
        if (exportingItem != null || cpi.isBlank()) return
        scope.launch {
            exportingItem = item
            exportDone = 0
            exportTotal = 0
            try {
                val export = exportRepo.export(target, cpi, item) { done, total ->
                    scope.launch {
                        exportDone = done
                        exportTotal = total
                    }
                }
                exportStore.save(export)
                Toast.makeText(context, "已导出 ${export.questions.size} 题", Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Toast.makeText(context, "导出失败：${e.cxMessage()}", Toast.LENGTH_LONG).show()
            } finally {
                exportingItem = null
            }
        }
    }

    fun openItem(item: CxSelfTestItem) {
        val target = course ?: return
        if (entryLoading) return
        if (item.status != CxSelfTestStatus.PENDING) {
            Toast.makeText(context, "已完成的自测暂不支持查看结果", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            entryLoading = true
            try {
                val currentEntry = selfTestRepo.entry(target, cpi, item.taskrefId)
                // 先看短期缓存的整卷预览 URL：有效则不重新走验证码。
                val cached = previewCache.get(target.courseId, target.clazzId, item.taskrefId)
                if (cached != null) {
                    try {
                        val page = selfTestRepo.previewFromUrl(cached)
                        onAnswer(
                            page,
                            item.enterUrl,
                            cpi,
                            item.taskrefId,
                            currentEntry.answerId,
                        )
                        return@launch
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        previewCache.clear(target.courseId, target.clazzId, item.taskrefId)
                        Toast.makeText(
                            context,
                            "预存预览已失效，请重新验证：${e.cxMessage()}",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                if (currentEntry.captchaCheck) {
                    if (item.enterUrl.isBlank()) {
                        Toast.makeText(context, "缺少进入链接，请刷新列表后重试", Toast.LENGTH_SHORT).show()
                    } else {
                        onCaptcha(item.enterUrl, cpi, item.taskrefId, currentEntry.answerId)
                    }
                } else {
                    onAnswer(
                        selfTestRepo.start(
                            target,
                            cpi,
                            item.taskrefId,
                            currentEntry.answerId,
                            "",
                        ),
                        item.enterUrl,
                        cpi,
                        item.taskrefId,
                        currentEntry.answerId,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Toast.makeText(context, e.cxMessage(), Toast.LENGTH_SHORT).show()
            } finally {
                entryLoading = false
            }
        }
    }

    // 大标题在滚动时平滑收进标准标题栏；自测列表从顶栏下方滚过。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("全部自测") },
                subtitle = { Text(course?.name?.takeIf { it.isNotBlank() } ?: "学习通") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = onOpenExports) { Text("我的导出") }
                    IconButton(onClick = { refreshKey++ }, enabled = !loading) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新自测")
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
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (course == null) {
                SdgyMessage("没有取到课程信息，请返回重新选课")
                return@Column
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "我的自测",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = onCreate) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("新建自测")
                }
            }

            val list = items
            when {
                list == null && loading -> CxColdStartLoading(
                    text = "正在读取自测",
                    resetKey = refreshKey,
                    onRetry = { refreshKey++ },
                )

                list == null -> SdgyMessage(
                    text = error ?: "读取自测失败",
                    onRetry = { refreshKey++ },
                )

                list.isEmpty() -> SdgyMessage(
                    text = error ?: "还没有自测，点「新建自测」创建一个",
                    onRetry = { refreshKey++ },
                )

                else -> {
                    if (error != null) {
                        Text(
                            "刷新失败：$error",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 24.dp + padding.calculateBottomPadding(),
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(
                            list.sortedBy { if (it.status == CxSelfTestStatus.PENDING) 0 else 1 },
                            key = { index, item -> "$index-${item.taskrefId}" },
                        ) { _, item ->
                            SelfTestCard(
                                item = item,
                                onOpen = { openItem(item) },
                                onDelete = { deleting = item },
                                onExport = { exportItem(item) },
                            )
                        }
                    }
                }
            }
        }
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除自测") },
            text = { Text("确定删除「${item.title}」？删除后进入回收站。") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        try {
                            val result = selfTestRepo.delete(
                                course ?: return@launch,
                                item.taskrefId,
                            )
                            if (result.ok) {
                                refreshKey++
                            } else {
                                Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            Toast.makeText(context, e.cxMessage(), Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            },
        )
    }

    if (entryLoading) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("进入自测") },
            text = {
                CenteredLoading(modifier = Modifier.fillMaxWidth(), text = "正在进入自测…")
            },
            confirmButton = {},
        )
    }

    exportingItem?.let {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("导出已完成自测") },
            text = {
                CenteredLoading(
                    modifier = Modifier.fillMaxWidth(),
                    text = if (exportTotal > 0) {
                        "正在读取题目 $exportDone/$exportTotal…"
                    } else {
                        "正在解析题目…"
                    },
                )
            },
            confirmButton = {},
        )
    }
}

@Composable
private fun SelfTestCard(
    item: CxSelfTestItem,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
) {
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    "模拟\n自测",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.status.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.status == CxSelfTestStatus.PENDING) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (item.status == CxSelfTestStatus.DONE) {
                TextButton(onClick = onExport) { Text("导出") }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "删除自测",
                    tint = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}