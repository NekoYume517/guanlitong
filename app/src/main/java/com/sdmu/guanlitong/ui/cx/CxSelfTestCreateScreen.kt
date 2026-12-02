package com.sdmu.guanlitong.ui.cx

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxRepository
import com.sdmu.guanlitong.data.cx.CxSelfTestChoice
import com.sdmu.guanlitong.data.cx.CxSelfTestDraft
import com.sdmu.guanlitong.data.cx.CxSelfTestMethod
import com.sdmu.guanlitong.data.cx.CxSelfTestRepository
import com.sdmu.guanlitong.data.cx.CxSelfTestSource
import com.sdmu.guanlitong.data.cx.cxMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 新建自测（仅模拟测验）。
 *
 * 字段与泛雅页面一致：标题、模式（固定模拟）、限时、题目来源、抽题方式、
 * 各方式下的抽题数量、仅抽取未做过的题目。抽题选项从服务端实时读取；
 * 创建成功后按 `selftest-autopapertask-status` 轮询（2.5 秒一次，最多 12 次）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxSelfTestCreateScreen(
    course: CxCourse,
    cpi: String,
    onBack: () -> Unit,
    onCreated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val selfTestRepo = remember(course) { CxSelfTestRepository(CxRepository(context.applicationContext)) }
    val scope = rememberCoroutineScope()

    var title by remember {
        mutableStateOf(
            "自测" + SimpleDateFormat("yyyyMMddHHmm", Locale.CHINA).format(Date()),
        )
    }
    var minutes by remember { mutableStateOf("") }
    var source by remember { mutableStateOf(CxSelfTestSource.QUESTION_BANK) }
    var method by remember { mutableStateOf(CxSelfTestMethod.RANDOM) }
    var doNoRepeat by remember { mutableStateOf(false) }

    var total by remember { mutableStateOf(0) }
    var choices by remember { mutableStateOf<List<CxSelfTestChoice>?>(null) }
    var optionsLoading by remember { mutableStateOf(false) }
    var optionsError by remember { mutableStateOf<String?>(null) }
    val numbers = remember { mutableStateMapOf<String, String>() }
    var randomCount by remember { mutableStateOf("") }

    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }

    val allowedMethods = remember(source) {
        if (source == CxSelfTestSource.WRONG_BOOK) {
            listOf(CxSelfTestMethod.RANDOM, CxSelfTestMethod.TOPIC)
        } else {
            CxSelfTestMethod.entries
        }
    }

    LaunchedEffect(source) {
        if (method !in allowedMethods) method = CxSelfTestMethod.RANDOM
        randomCount = ""
        numbers.clear()
    }

    LaunchedEffect(source, method, doNoRepeat, cpi) {
        error = null
        optionsError = null
        choices = null
        numbers.clear()
        if (method == CxSelfTestMethod.RANDOM) {
            try {
                total = selfTestRepo.count(course, cpi, source, doNoRepeat).count
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                optionsError = e.cxMessage()
            }
        } else {
            optionsLoading = true
            try {
                choices = selfTestRepo.options(course, cpi, source, method)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                optionsError = e.cxMessage()
            } finally {
                optionsLoading = false
            }
        }
    }

    fun quantitySum(): Int =
        if (method == CxSelfTestMethod.RANDOM) {
            randomCount.toIntOrNull() ?: 0
        } else {
            numbers.values.sumOf { it.toIntOrNull() ?: 0 }
        }

    fun validate(): String? {
        if (title.isBlank()) return "请输入自测标题"
        val minuteValue = minutes.toIntOrNull()
        if (minuteValue == null || minuteValue <= 0) return "请输入自测时长"
        if (minuteValue > 999_999) return "自测时长超出范围"
        if (method == CxSelfTestMethod.RANDOM) {
            val value = randomCount.toIntOrNull() ?: 0
            if (value <= 0) return "请输入抽题数量"
            if (total > 0 && value > total) return "抽题数量不能大于 $total"
        } else {
            val selected = choices.orEmpty()
            if (selected.isEmpty()) return "这个抽题方式还没有可选题"
            selected.forEachIndexed { index, choice ->
                val value = numbers[choiceKey(index, choice)]?.toIntOrNull() ?: 0
                if (value < 0) return "抽题数量不能为负数"
                if (value > choice.total) return "「${choice.name}」最多 ${choice.total} 题"
            }
            if (quantitySum() <= 0) return "请至少给一项填写抽题数量"
        }
        return null
    }

    fun submit() {
        if (submitting) return
        val problem = validate()
        if (problem != null) {
            error = problem
            return
        }
        val draft = CxSelfTestDraft(
            title = title.trim(),
            minutes = minutes.toInt(),
            source = source,
            method = method,
            randomCount = if (method == CxSelfTestMethod.RANDOM) {
                randomCount.toIntOrNull() ?: 0
            } else {
                0
            },
            quantities = if (method == CxSelfTestMethod.RANDOM) {
                emptyMap()
            } else {
                choices.orEmpty().mapIndexedNotNull { index, choice ->
                    val value = numbers[choiceKey(index, choice)]?.toIntOrNull() ?: 0
                    if (value > 0) choice.id to value else null
                }.toMap()
            },
            doNoRepeat = doNoRepeat,
        )
        scope.launch {
            submitting = true
            error = null
            statusText = "正在创建自测…"
            try {
                val created = selfTestRepo.create(course, cpi, draft)
                if (!created.ok) {
                    error = created.message
                    return@launch
                }
                statusText = "试卷生成中…"
                repeat(POLL_ATTEMPTS) { attempt ->
                    delay(POLL_INTERVAL_MS)
                    val task = selfTestRepo.taskStatus(course, cpi, created.taskId)
                    if (!task.ok) {
                        error = task.message
                        return@launch
                    }
                    if (task.done) {
                        onCreated()
                        return@launch
                    }
                    statusText = "试卷生成中…（${(attempt + 1) * POLL_INTERVAL_MS / 1000} 秒）"
                }
                error = "生成超时，请回列表刷新查看"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e.cxMessage()
            } finally {
                submitting = false
            }
        }
    }

    // 大标题在滚动时平滑收进标准标题栏；表单从顶栏下方滚过。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("新建自测") },
                subtitle = { Text(course.name) },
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
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 50) title = it },
                    label = { Text("自测标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("模拟测验", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "提交自测后才能查看答案。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { input ->
                        minutes = input.filter { it.isDigit() }.take(6)
                    },
                    label = { Text("自测时间（分钟）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item { SectionLabel("题目来源") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CxSelfTestSource.entries.forEach { option ->
                        FilterChip(
                            selected = source == option,
                            onClick = { source = option },
                            label = { Text(option.label) },
                            enabled = !submitting,
                        )
                    }
                }
            }

            item { SectionLabel("抽题方式") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    allowedMethods.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { option ->
                                FilterChip(
                                    selected = method == option,
                                    onClick = { method = option },
                                    label = { Text(option.label) },
                                    enabled = !submitting,
                                )
                            }
                        }
                    }
                }
            }

            if (method == CxSelfTestMethod.RANDOM) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = randomCount,
                            onValueChange = { randomCount = it.filter { c -> c.isDigit() }.take(5) },
                            label = { Text("随机抽题数量") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.width(170.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "/ $total 题",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                when {
                    optionsLoading -> item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在读取可选项…", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    choices == null && optionsError != null -> item {
                        Text(
                            optionsError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    choices.isNullOrEmpty() -> item {
                        Text(
                            "这个抽题方式暂时没有题目",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    else -> {
                        item { Text("已选 ${quantitySum()} 题", style = MaterialTheme.typography.labelLarge) }
                        itemsIndexed(
                            choices.orEmpty(),
                            key = { index, choice -> choiceKey(index, choice) },
                        ) { index, choice ->
                            ChoiceRow(
                                choice = choice,
                                value = numbers[choiceKey(index, choice)].orEmpty(),
                                enabled = !submitting,
                                onValueChange = {
                                    numbers[choiceKey(index, choice)] =
                                        it.filter { c -> c.isDigit() }.take(5)
                                },
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("仅抽取未做过的题目", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "开启后只从没做过的题里抽",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = doNoRepeat,
                        onCheckedChange = { doNoRepeat = it },
                        enabled = !submitting,
                    )
                }
            }

            error?.let { message ->
                item {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            item {
                Button(
                    onClick = { submit() },
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (submitting) "正在创建…" else "确定")
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (submitting) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("新建自测") },
            text = { Text(statusText) },
            confirmButton = {},
        )
    }
}

@Composable
private fun ChoiceRow(
    choice: CxSelfTestChoice,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = ((choice.depth - 1).coerceAtLeast(0) * 12).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            choice.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(92.dp),
        )
        Text(
            "/ ${choice.total}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun choiceKey(index: Int, choice: CxSelfTestChoice): String = "$index-${choice.id}"

private const val POLL_INTERVAL_MS = 2_500L
private const val POLL_ATTEMPTS = 12