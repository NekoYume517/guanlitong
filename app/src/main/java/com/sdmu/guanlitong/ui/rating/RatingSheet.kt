package com.sdmu.guanlitong.ui.rating

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.rating.RatingApiException
import com.sdmu.guanlitong.data.rating.RatingCourseTarget
import com.sdmu.guanlitong.data.rating.RatingDraft
import com.sdmu.guanlitong.data.rating.RatingLoginRequiredException
import com.sdmu.guanlitong.data.rating.RatingRepository
import com.sdmu.guanlitong.data.rating.RatingSummary
import com.sdmu.guanlitong.ui.components.LoginRequired
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.page.PageActivity
import kotlinx.coroutines.launch
import java.util.Locale

private val ATTEND_METHODS = listOf(
    "雨课堂动态二维码",
    "花名册",
    "学习通",
    "知到",
    "静态二维码",
    "不点名",
)

/**
 * 匿名课程评价 Sheet。
 *
 * - 字段与服务端一致；草稿每次改动都写本机，只有「提交」才上传；
 * - 打开时显示课程汇总，样本 <3 只显示「样本不足」；
 * - 编辑已有评价时预填，提交走同一个 upsert 接口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RatingSheet(
    target: RatingCourseTarget,
    onDismiss: () -> Unit,
    onLogin: () -> Unit,
    onSubmitted: () -> Unit = {},
) {
    val context = LocalContext.current
    val repository = remember(target) { RatingRepository(context) }
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val identity = remember(target) { repository.identityKey() }
    val configured = repository.configured
    val savedDraft = remember(target) { repository.loadDraft(target) }

    var draft by remember(target) {
        mutableStateOf(savedDraft ?: RatingDraft.empty(target))
    }
    var touched by remember(target) { mutableStateOf(false) }
    var summary by remember(target) { mutableStateOf<RatingSummary?>(null) }
    var loading by remember(target) { mutableStateOf(identity != null && configured) }
    var submitting by remember(target) { mutableStateOf(false) }
    var error by remember(target) { mutableStateOf<String?>(null) }

    fun update(block: (RatingDraft) -> RatingDraft) {
        touched = true
        draft = block(draft)
    }

    // 本地草稿先落盘，再拉汇总与已有评价；已有评价只在用户还没动过草稿时预填。
    LaunchedEffect(target, identity, configured) {
        if (identity == null || !configured) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        runCatching { repository.summary(target) }
            .onSuccess { summary = it }
        if (savedDraft == null && !touched) {
            runCatching { repository.myRating(target) }
                .getOrNull()
                ?.let { existing ->
                    if (!touched) {
                        // 单条评价接口不带课程名/教师名，用当前目标补全，避免草稿里丢显示信息。
                        draft = RatingDraft.fromRating(existing).copy(
                            courseName = target.courseName,
                            teacherName = target.teacherName,
                            semester = target.semester,
                        )
                    }
                }
        }
        loading = false
    }

    LaunchedEffect(draft, touched, identity) {
        val owner = identity
        if (owner != null && touched) {
            repository.saveDraft(owner, draft.withUpdatedAt(System.currentTimeMillis()))
        }
    }

    fun closeSheet() {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) onDismiss()
        }
    }

    fun submit() {
        if (submitting) return
        if (!configured) {
            error = "评价服务未配置"
            return
        }
        if (identity == null) {
            error = "需要先登录"
            return
        }
        submitting = true
        error = null
        scope.launch {
            try {
                repository.submit(draft)
                identity?.let { repository.clearDraft(it, target) }
                Toast.makeText(context, "感谢你的评价，已提交", Toast.LENGTH_SHORT).show()
                onSubmitted()
                closeSheet()
            } catch (e: RatingLoginRequiredException) {
                error = "登录状态已失效，请重新登录"
            } catch (e: RatingApiException) {
                error = e.message ?: "提交失败，稍后再试"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "提交失败，稍后再试"
            } finally {
                submitting = false
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        if (identity == null) {
            LoginRequired(
                onLogin = { closeSheet(); onLogin() },
                modifier = Modifier.heightIn(min = 260.dp),
                supportingText = "登录教务或山管后，才能给课表里的课程评价",
            )
            return@ModalBottomSheet
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(target.courseName, style = MaterialTheme.typography.titleLarge)
            if (target.teacherName.isNotBlank()) {
                Text(
                    target.teacherName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!configured) {
                NoticeCard("评价服务未配置，暂时只能先在本地保存草稿")
            }

            SummaryBlock(summary = summary, loading = loading)

            ScoreChoice(
                label = "严格程度（必填）",
                selected = draft.strictness,
                labels = (1..5).associateWith { it.toString() },
                hint = "1 很松 · 5 很严",
                onSelect = { value -> update { it.copy(strictness = value) } },
            )
            ScoreChoice(
                label = "点名频率（必填）",
                selected = draft.attendFreq,
                labels = mapOf(0 to "从不", 1 to "偶尔", 2 to "经常", 3 to "每节"),
                onSelect = { value -> update { it.copy(attendFreq = value) } },
            )

            Text("点名方式", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ATTEND_METHODS.forEach { method ->
                    val selected = method in draft.attendMethods
                    FilterChip(
                        selected = selected,
                        onClick = {
                            update { current ->
                                val next = if (selected) {
                                    current.attendMethods - method
                                } else if (method == "不点名") {
                                    setOf(method)
                                } else {
                                    (current.attendMethods - "不点名") + method
                                }
                                current.copy(attendMethods = next)
                            }
                        },
                        label = { Text(method) },
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 2.dp))

            OptionalScore(
                label = "作业量",
                value = draft.workload,
                onChange = { value -> update { it.copy(workload = value) } },
            )
            OptionalScore(
                label = "给分",
                value = draft.grading,
                onChange = { value -> update { it.copy(grading = value) } },
            )

            OutlinedTextField(
                value = draft.comment,
                onValueChange = { value ->
                    if (value.length <= 200) update { it.copy(comment = value) }
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("留言（选填）") },
                placeholder = { Text("课程感受、给分情况、注意事项…") },
                supportingText = { Text("${draft.comment.length}/200") },
                minLines = 2,
                maxLines = 5,
            )

            Text(
                "学期 ${target.semester}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            error?.let { NoticeCard(it, isError = true) }

            if (!draft.complete) {
                Text(
                    "严格程度和点名频率是必填项",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (submitting) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
            Button(
                onClick = ::submit,
                enabled = configured && draft.complete && !submitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (submitting) "正在提交…" else "提交")
            }

            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    "提交后会匿名展示给其他同学",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { PageActivity.start(context, Routes.ratingPrivacy()) },
                ) {
                    Text("隐私政策")
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SummaryBlock(summary: RatingSummary?, loading: Boolean) {
    when {
        loading -> LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        summary == null -> Unit
        summary.n < 3 || !summary.sampleSufficient || summary.score == null -> Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        ) {
            Text(
                "样本不足（${summary.n} 条评价），暂不显示分数",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        else -> Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
            ),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    "推荐分 ${formatScore(summary.score)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    "${summary.n} 人评价",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                )
            }
        }
    }
}

@Composable
private fun NoticeCard(text: String, isError: Boolean = false) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.tertiaryContainer
            },
        ),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onTertiaryContainer
            },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun ScoreChoice(
    label: String,
    selected: Int?,
    labels: Map<Int, String>,
    hint: String? = null,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEach { (value, text) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(text) },
                )
            }
        }
        if (!hint.isNullOrBlank()) {
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OptionalScore(label: String, value: Int?, onChange: (Int?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = value == null,
                onClick = { onChange(null) },
                label = { Text("不填") },
            )
            (1..5).forEach { score ->
                FilterChip(
                    selected = value == score,
                    onClick = { onChange(score) },
                    label = { Text(score.toString()) },
                )
            }
        }
    }
}

private fun formatScore(value: Double?): String =
    if (value == null) "--" else String.format(Locale.CHINA, "%.1f", value)