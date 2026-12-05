package com.sdmu.guanlitong.ui.zhs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.zhs.ZhsExamTaskController
import com.sdmu.guanlitong.data.zhs.ZhsExamTaskProgress
import com.sdmu.guanlitong.data.zhs.ZhsExamTaskState
import com.sdmu.guanlitong.ui.components.WavyProgress

/**
 * 知到单元测试刷分的独立进度页：章节、轮次、分数、整卷大进度与本轮小进度。
 *
 * 任务跑在 [ZhsExamTaskController] + 前台服务里，本页只订阅状态；
 * 返回/离开页面不会中断刷分。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhsExamProgressScreen(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by ZhsExamTaskController.state.collectAsState()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("刷分进度", maxLines = 1) },
                subtitle = {
                    Text(
                        state?.title.orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
        val current = state
        if (current == null) {
            EmptyState(onBack, Modifier.padding(padding))
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "summary") { SummaryCard(current) }
            if (current.aiQuestion.isNotBlank() || current.aiOptions.isNotEmpty()) {
                item(key = "ai") { AiQuestionCard(current) }
            }
            item(key = "controls") { Controls(current, onBack, onOpenAccount) }
        }
    }
}

@Composable
private fun EmptyState(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("没有正在刷的单元测试", style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = onBack) { Text("返回") }
    }
}

@Composable
private fun SummaryCard(state: ZhsExamTaskState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.chapter.isNotBlank()) {
                Text(
                    state.chapter,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        state.round <= 0 -> "准备中"
                        state.maxRounds > 0 -> "第 ${state.round} / ${state.maxRounds} 轮"
                        else -> "第 ${state.round} 轮"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                state.score?.let { score ->
                    Text(
                        if (state.totalScore != null && state.totalScore > 0) {
                            "$score / ${state.totalScore} 分"
                        } else {
                            "$score 分"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (state.success) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            // 大进度：整卷得分 / 满分。
            WavyProgress(
                progress = {
                    ZhsExamTaskProgress.fraction(
                        state.round, state.maxRounds, state.score, state.totalScore,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
                waving = state.running,
            )
            // 小进度：本轮已处理题数 / 总题数。
            val answeredFraction = if (state.questionTotal > 0) {
                (state.answered.toFloat() / state.questionTotal).coerceIn(0f, 1f)
            } else {
                0f
            }
            Text(
                "本轮 ${state.answered} / ${state.questionTotal} 题",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            WavyProgress(
                progress = { answeredFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
                waving = state.running,
            )
            Text(
                state.message.ifBlank { "准备中" },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Controls(state: ZhsExamTaskState, onBack: () -> Unit, onOpenAccount: () -> Unit) {
    if (state.running) {
        var confirmStop by remember { mutableStateOf(false) }
        Button(
            onClick = { confirmStop = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) {
            Text("停止")
        }
        if (confirmStop) {
            AlertDialog(
                onDismissRequest = { confirmStop = false },
                title = { Text("停止刷分") },
                text = { Text("已提交的卷子不能撤回，停止后不会自动补偿。") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmStop = false
                        ZhsExamTaskController.stop()
                    }) { Text("停止") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmStop = false }) { Text("取消") }
                },
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.message.contains("登录")) {
                TextButton(onClick = onOpenAccount) { Text("去重新登录") }
            }
            TextButton(onClick = onBack) { Text("返回") }
        }
    }
}
/**
 * AI 选择卡片：只展示当前题、选项和模型这一次的最终选择，不展示提示词与流式原文。
 */
@Composable
private fun AiQuestionCard(state: ZhsExamTaskState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "当前题目",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.aiQuestion.isNotBlank()) {
                Text(
                    state.aiQuestion,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.aiOptions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.aiOptions.forEachIndexed { index, text ->
                        Text(
                            "${'A' + index}. $text",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (state.aiChoice.isNotEmpty()) {
                Text(
                    "AI 选择：${state.aiChoice.joinToString("、")}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                // 只有错误所属题等于当前题时才显示错误，避免上一题的红字串到当前题。
                val errorForCurrent =
                    state.aiError != null && state.aiErrorQuestion == state.aiQuestion
                Text(
                    aiPendingText(
                        state.aiError,
                        aiRequesting(state.message),
                        state.aiErrorQuestion,
                        state.aiQuestion,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (errorForCurrent) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

/**
 * 是否处于「已发请求、还没结果」阶段：进度消息停在「问模型：…」或「模型输出中…」。
 * 用消息判断比用 aiPrompt 更准，避免记住上一题的提示词后把随机题误显示成请求中。
 */
internal fun aiRequesting(message: String): Boolean =
    message.startsWith("问模型") || message.contains("模型输出中")

/**
 * AI 卡片在没有最终选择时的文案：
 * - 失败原因属于当前题（[errorQuestion] == [currentQuestion]）→ 显示真实原因；
 * - 原因是上一题的（题目对不上）→ 不显示，退回请求中/中性文案，避免红字串题；
 * - 已发请求还没有结果 → 「正在请求模型…」；
 * - 确实没有发请求 → 中性兜底。
 *
 * [errorQuestion]/[currentQuestion] 默认都为空，保证只传原因的旧调用仍能显示原因。
 */
internal fun aiPendingText(
    error: String?,
    requesting: Boolean,
    errorQuestion: String? = null,
    currentQuestion: String? = null,
): String = when {
    error != null && errorQuestion == currentQuestion -> "AI 请求失败：$error，已转随机"
    requesting -> "正在请求模型…"
    else -> "AI 未给出可用答案，已转随机"
}
