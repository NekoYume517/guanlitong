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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.zhs.ZhsAuthCenter
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsErrorKind
import com.sdmu.guanlitong.data.zhs.ZhsExamItem
import com.sdmu.guanlitong.data.zhs.ZhsExamPaper
import com.sdmu.guanlitong.data.zhs.ZhsExamQuestion
import com.sdmu.guanlitong.data.zhs.ZhsException
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.data.zhs.zhsMessage
import com.sdmu.guanlitong.ui.cx.CxColdStartLoading
import com.sdmu.guanlitong.ui.sdgy.SdgyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * 作业考试手动作答页。
 *
 * 结构对齐学习通自测的答题页：一题一卡、选项点选即存、顶部交卷。
 *
 * 保存走**单消费者队列**：多选题快速连点时，若每次点选各发一个请求，
 * 后发先至会把服务器上的答案写回旧值。这里按点选顺序串行写，
 * 交卷前再把整卷落一次，确保提交的和我看到的一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhsExamAnswerScreen(
    course: ZhsCourse,
    item: ZhsExamItem,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repo = remember(context) { ZhsRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()

    var paper by remember(item) { mutableStateOf<ZhsExamPaper?>(null) }
    var loading by remember(item) { mutableStateOf(true) }
    var error by remember(item) { mutableStateOf<String?>(null) }
    var retryKey by remember(item) { mutableStateOf(0) }
    var answers by remember(item) { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var submitting by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Int?>(null) }
    var confirmSubmit by remember { mutableStateOf(false) }
    val authGeneration by ZhsAuthCenter.generation.collectAsState()

    // 点选 → 队列 → 单个消费者按顺序写；离开页面时未写完的由交卷前的整卷保存兜底。
    val saveQueue = remember(item) { Channel<Pair<ZhsExamQuestion, List<String>>>(Channel.UNLIMITED) }
    LaunchedEffect(item) {
        for ((question, ids) in saveQueue) {
            runCatching { repo.examSaveAnswers(course, item, listOf(question to ids)) }
        }
    }

    LaunchedEffect(retryKey, authGeneration) {
        loading = true
        error = null
        try {
            val loaded = repo.examPaper(course, item)
            paper = loaded
            // 重登成功重拉时以服务器答案为准；读取失败就保留现有选择，别把用户点过的清空。
            val stored = try {
                repo.examStoredAnswers(course, item, loaded.questions)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                null
            }
            if (stored != null) answers = stored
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

    fun pick(question: ZhsExamQuestion, optionId: String) {
        val current = answers[question.eid].orEmpty()
        val next = if (question.multiSelect) {
            if (optionId in current) current - optionId else current + optionId
        } else {
            if (current.singleOrNull() == optionId) emptyList() else listOf(optionId)
        }
        answers = answers + (question.eid to next)
        saveQueue.trySend(question to next)
    }

    fun submit() {
        if (submitting) return
        confirmSubmit = false
        val currentPaper = paper ?: return
        scope.launch {
            submitting = true
            try {
                // 交卷前整卷落一次，避免队列里最后一个点选还没写到服务器。
                val snapshot = answers
                val payload = currentPaper.questions.mapNotNull { question ->
                    val ids = snapshot[question.eid].orEmpty()
                    if (ids.isEmpty()) null else question to ids
                }
                if (payload.isNotEmpty()) repo.examSaveAnswers(course, item, payload)
                val score = repo.examSubmit(course, item)
                result = score ?: 0
                // 列表是独立页面，回来时不会自动重建，这里显式通知刷新。
                ZhsExamRequests.bump()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Toast.makeText(context, e.zhsMessage(), Toast.LENGTH_SHORT).show()
                if ((e as? ZhsException)?.kind == ZhsErrorKind.EXPIRED) {
                    ZhsAuthCenter.requestRelogin()
                }
            } finally {
                submitting = false
            }
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text(item.title, maxLines = 2) },
                subtitle = {
                    val total = paper?.questions?.size
                    Text(
                        if (total == null) {
                            item.chapter.ifBlank { "单元测试" }
                        } else {
                            "已答 ${answers.count { it.value.isNotEmpty() }} / $total"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { confirmSubmit = true }, enabled = !submitting && paper != null) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "交卷")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        val current = paper
        when {
            current == null && loading -> CxColdStartLoading(
                text = "正在读取试卷",
                resetKey = retryKey,
                onRetry = { retryKey++ },
            )

            current == null -> SdgyMessage(text = error ?: "试卷加载失败", onRetry = { retryKey++ })

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(current.questions, key = { _, q -> q.eid }) { index, question ->
                    QuestionCard(
                        index = index + 1,
                        question = question,
                        chosen = answers[question.eid].orEmpty(),
                        onPick = { pick(question, it) },
                    )
                }
            }
        }
    }

    if (confirmSubmit) {
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text("交卷") },
            text = { Text("交卷后本轮分数就会写入，确定提交吗？") },
            confirmButton = { TextButton(onClick = { submit() }) { Text("交卷") } },
            dismissButton = { TextButton(onClick = { confirmSubmit = false }) { Text("再看看") } },
        )
    }

    result?.let { score ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("已交卷") },
            text = { Text("本轮得分 $score 分。返回列表后会显示最新分数。") },
            confirmButton = {
                TextButton(onClick = {
                    result = null
                    onBack()
                }) { Text("返回") }
            },
        )
    }
}

@Composable
private fun QuestionCard(
    index: Int,
    question: ZhsExamQuestion,
    chosen: List<String>,
    onPick: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "$index",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    question.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Text(question.plainTitle, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.size(4.dp))
            question.options.forEach { option ->
                val selected = option.id in chosen
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = selected,
                            role = if (question.multiSelect) Role.Checkbox else Role.RadioButton,
                            onValueChange = { onPick(option.id) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (question.multiSelect) {
                        Checkbox(checked = selected, onCheckedChange = null)
                    } else {
                        RadioButton(selected = selected, onClick = null)
                    }
                    Text(
                        option.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                    )
                }
            }
        }
    }
}
