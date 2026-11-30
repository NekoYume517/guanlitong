package com.sdmu.guanlitong.ui.jwxt

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.CompletionRules
import com.sdmu.guanlitong.data.RecentCompletionSummary
import com.sdmu.guanlitong.data.RecentFeatureStore
import com.sdmu.guanlitong.data.jwxt.JwxtAccess
import com.sdmu.guanlitong.data.jwxt.JwxtException
import com.sdmu.guanlitong.data.jwxt.JwxtSessionExpiredException
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.jwxt.JwxtTextbookOrders
import com.sdmu.guanlitong.data.jwxt.TextbookOptions
import com.sdmu.guanlitong.data.jwxt.TextbookOrderItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 教材预订：预订/退订用户点选的那一门课。
 *
 * 写操作会修改教务系统数据，所以每次都要确认；只有服务端明确返回成功才提示成功，
 * 超时等不确定结果先刷新列表让用户核对，不伪造状态。
 */
@Composable
internal fun JwxtTextbookOrdersScreen(
    access: JwxtAccess,
    login: JwxtPageLogin,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val origin = remember(access) { access.origin }
    val usingGrab = access.source == JwxtSource.Grab

    var attempt by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var state by remember(access) { mutableStateOf<DataState<Unit>>(DataState.Loading) }
    var items by remember(access) { mutableStateOf<List<TextbookOrderItem>>(emptyList()) }
    var total by remember(access) { mutableIntStateOf(0) }
    var page by remember(access) { mutableIntStateOf(1) }
    var status by rememberSaveable { mutableStateOf("") }
    // 选中的学期和它是否是真实代码：代码选项才允许发服务端参数。
    var semester by rememberSaveable { mutableStateOf("" to false) }
    var options by remember(access) { mutableStateOf(TextbookOptions()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeError by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<TextbookOrderItem?>(null) }
    val running = remember { mutableStateMapOf<String, Boolean>() }
    // 写成功后按住这一行，直到列表按服务端结果重新拉取完成，避免连点重复提交。
    var awaiting by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(access, login.refreshToken, attempt) {
        if (origin.isBlank()) {
            state = DataState.Failed("这个数据来源暂时用不了")
            return@LaunchedEffect
        }
        if (access.cookie().isBlank()) {
            state = DataState.Failed(if (usingGrab) "还没登录抢课助手" else "还没登录教务系统")
            return@LaunchedEffect
        }
        refreshing = true
        // 已有列表时刷新不清空页面，只在顶部显示进度。
        if (items.isEmpty()) state = DataState.Loading
        val awaitingBefore = awaiting
        var message: String? = null
        var asError = false
        try {
            // 只有真实代码选项才把选中的学年/学期发给服务端。
            val (year, term) = JwxtTextbookOrders.query(semester.first, semester.second)
            val (fetchedOptions, first) = withContext(Dispatchers.IO) {
                val client = access.client(access.cookie()) ?: throw JwxtException("数据来源不可用")
                val fetched = client.fetchTextbookOptions()
                fetched to client.fetchTextbookOrders(year, term, 1)
            }
            options = fetchedOptions
            items = first.items
            total = first.total
            page = 1
            state = DataState.Ready(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: JwxtSessionExpiredException) {
            state = DataState.Failed("登录已过期")
        } catch (e: Exception) {
            if (items.isEmpty()) {
                state = DataState.Failed(jwxtDataMessage(e, "教材预订列表没加载出来"))
            } else if (awaitingBefore.isNotEmpty()) {
                // 写操作可能已经落库，只是列表没刷出来：明确告诉用户去核对，不假装刷新成功。
                message = "操作已提交，但列表刷新失败，请手动刷新确认教材状态"
                asError = true
            } else {
                message = "刷新失败，下面还是上次的结果"
            }
        } finally {
            refreshing = false
            awaiting = emptySet()
        }
        if (message != null) {
            notice = message
            noticeError = asError
        }
    }

    fun submit(item: TextbookOrderItem, ordered: Boolean) {
        if (!JwxtTextbookOrders.operationEnabled(item.classId, running.keys.toSet(), awaiting)) return
        pending = null
        running[item.classId] = true
        notice = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    (access.client(access.cookie()) ?: throw JwxtException("数据来源不可用"))
                        .setTextbookOrdered(item.classId, ordered)
                }
                if (result.success) {
                    // 只有「提交预订」成功才记完成；取消预订、超时和结果不确定都不记。
                    if (CompletionRules.textbookOrdered(result.success, ordered)) {
                        RecentFeatureStore.get(context)
                            .recordCompletion(RecentCompletionSummary.JWXT_TEXTBOOK_ORDERED)
                    }
                    notice = result.message
                    noticeError = false
                    // 先按住这一行，再以服务端为准重新取列表；刷新结束前不允许再次提交。
                    awaiting = JwxtTextbookOrders.afterWriteSucceeded(awaiting, item.classId)
                    attempt++
                } else {
                    // 业务失败：保留原状态，只显示服务端给的原因。
                    notice = result.message
                    noticeError = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: JwxtSessionExpiredException) {
                state = DataState.Failed("登录已过期")
            } catch (e: Exception) {
                // 超时或连接中断时不知道服务端有没有落库，先刷新列表让用户核对。
                notice = "结果不确定，已刷新列表，请核对教材状态"
                noticeError = true
                attempt++
            } finally {
                running[item.classId] = false
            }
        }
    }

    SimpleJwxtPage(
        title = "教材预订",
        access = access,
        login = login,
        state = state,
        refreshing = refreshing,
        onRefresh = { attempt++ },
        onBack = onBack,
        onOpenWeb = onOpenWeb,
        modifier = modifier,
    ) {
        // 空 jxb_id 发不出写请求，重复 classId 会让列表 key 冲突，两者都不进入可操作列表。
        val operable = JwxtTextbookOrders.operableItems(items)
        val tabs = JwxtTextbookOrders.semesterTabs(items, options)
        val shown = operable.filter {
            JwxtTextbookOrders.matches(it, status, semester.first, semester.second)
        }
        Column(Modifier.fillMaxSize()) {
            JwxtSemesterTabs(
                options = tabs.options,
                selected = semester.first,
                onSelect = { value ->
                    semester = value to tabs.coded
                    // 真实代码选项切换时重新查询；显示值选项只在本地筛。
                    if (tabs.coded) attempt++
                },
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item {
                    FilterChip(
                        selected = status.isBlank(),
                        onClick = { status = "" },
                        label = { Text("全部") },
                    )
                }
                item {
                    FilterChip(
                        selected = status == "1",
                        onClick = { status = "1" },
                        label = { Text("已订") },
                    )
                }
                item {
                    FilterChip(
                        selected = status == "0",
                        onClick = { status = "0" },
                        label = { Text("未订") },
                    )
                }
            }
            Text(
                "预订或退订会修改教务系统数据",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            notice?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (noticeError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (shown.isEmpty()) {
                    item {
                        Text(
                            if (operable.isEmpty()) "没有已选课程的教材预订记录" else "没有符合条件的记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                } else {
                    items(shown, key = { it.classId }) { item ->
                        TextbookOrderCard(
                            item = item,
                            running = running[item.classId] == true,
                            awaitingRefresh = item.classId in awaiting,
                            onToggle = { pending = item },
                        )
                    }
                }
                if (items.size < total) {
                    item {
                        TextButton(onClick = {
                            if (loadingMore) return@TextButton
                            loadingMore = true
                            scope.launch {
                                try {
                                    val (year, term) = JwxtTextbookOrders.query(semester.first, semester.second)
                                    val next = withContext(Dispatchers.IO) {
                                        (access.client(access.cookie()) ?: throw JwxtException("数据来源不可用"))
                                            .fetchTextbookOrders(year, term, page + 1)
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
                        }) {
                            Text(if (loadingMore) "正在加载…" else "加载更多")
                        }
                    }
                }
            }
        }
    }

    pending?.let { item ->
        val ordering = !item.ordered
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (ordering) "预订教材？" else "退订教材？") },
            text = {
                Text(JwxtTextbookOrders.confirmMessage(item.course, ordering))
            },
            confirmButton = {
                TextButton(onClick = { submit(item, ordering) }) {
                    Text(if (ordering) "预订" else "退订")
                }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun TextbookOrderCard(
    item: TextbookOrderItem,
    running: Boolean,
    awaitingRefresh: Boolean,
    onToggle: () -> Unit,
) {
    val busy = running || awaitingRefresh
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.course.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = onToggle, enabled = !busy) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        when {
                            awaitingRefresh -> "刷新中…"
                            item.ordered -> "退订"
                            else -> "预订"
                        },
                    )
                }
            }
            val meta = listOf(item.nature, item.teacher, item.place, item.time)
                .filter { it.isNotBlank() }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    meta.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.orderTime.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "预订时间 ${item.orderTime}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.books.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                item.books.forEach { line ->
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (item.status.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    item.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.ordered) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
