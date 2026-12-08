package com.sdmu.guanlitong.ui.cx

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.cx.CxAnswerCellStatus
import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxRepository
import com.sdmu.guanlitong.data.cx.CxSelfTestAi
import com.sdmu.guanlitong.data.cx.CxSelfTestAnswerPage
import com.sdmu.guanlitong.data.cx.CxSelfTestDiagnostics
import com.sdmu.guanlitong.data.cx.CxSelfTestDraftStore
import com.sdmu.guanlitong.data.cx.CxSelfTestQType
import com.sdmu.guanlitong.data.cx.CxSelfTestQuestion
import com.sdmu.guanlitong.data.cx.CxSelfTestRepository
import com.sdmu.guanlitong.data.cx.CxSelfTestSettings
import com.sdmu.guanlitong.data.cx.CxSelfTestStreamState
import com.sdmu.guanlitong.data.cx.CxSelfTestSubmitResult
import com.sdmu.guanlitong.data.cx.answerSheetStatuses
import com.sdmu.guanlitong.data.cx.decodeAnswersSnapshot
import com.sdmu.guanlitong.data.cx.encodeAnswersSnapshot
import com.sdmu.guanlitong.data.cx.appendContent
import com.sdmu.guanlitong.data.cx.appendReasoning
import com.sdmu.guanlitong.data.cx.initialAnswersFromPage
import com.sdmu.guanlitong.data.cx.mergeDraftIntoAnswers
import com.sdmu.guanlitong.data.cx.saveAnswerValue
import com.sdmu.guanlitong.data.cx.cxMessage
import com.sdmu.guanlitong.data.llm.LlmAssistant
import com.sdmu.guanlitong.data.llm.LlmAssistantResult
import com.sdmu.guanlitong.data.llm.LlmMessage
import com.sdmu.guanlitong.data.llm.LlmStreamEvent
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.page.PageActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 自测答题（模拟测验）：一页一题、可横滑；手动作答 + AI 辅助，交卷由用户点击。
 *
 * 提交协议沿用已验证的整卷预览/暂存/交卷（[CxSelfTestRepository.submit]），
 * 这里只负责答题 UI、答案状态与 AI 流式结果。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxSelfTestAnswerScreen(
    course: CxCourse,
    page: CxSelfTestAnswerPage,
    onBack: () -> Unit,
    onFinished: () -> Unit,
    onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember(context) { CxSelfTestRepository(CxRepository(context.applicationContext)) }
    val draftStore = remember(context) { CxSelfTestDraftStore(context.applicationContext) }
    val settings = remember(context) { CxSelfTestSettings(context.applicationContext) }
    var explainEnabled by remember(page) { mutableStateOf(settings.explanationEnabled()) }
    // 大模型配置状态：从设置页返回时在 ON_RESUME 重新读取，避免拿旧状态。
    var modelConfigured by remember(page) { mutableStateOf(LlmAssistant.hasConfiguredModel(context)) }
    var showConfigDialog by remember(page) { mutableStateOf(false) }
    // 底部设置区实际高度：答题卡浮球按它上移，避免盖住「生成解析」开关。
    var bottomControlsHeightPx by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val questions = page.questions
    // 每暂存一题就把服务端返回的 enc/remainTime/lastUpdateTime 写回这份工作副本，
    // 后续暂存与最终交卷都拿最新值（不回写会交空卷）。
    var workingPage by remember(page) { mutableStateOf(page) }
    var submitStage by remember(page) { mutableStateOf("") }
    var savedPage by rememberSaveable(page) { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(initialPage = savedPage, pageCount = { questions.size })
    LaunchedEffect(pagerState.currentPage) { savedPage = pagerState.currentPage }

    val answers = remember(page) { mutableStateMapOf<Int, String>() }
    var answersSnapshot by rememberSaveable(page) { mutableStateOf("") }
    // 交卷成功/刷新后置 false，避免 onDispose 又把刚清掉的草稿写回去。
    var draftEnabled by remember(page) { mutableStateOf(true) }
    LaunchedEffect(page) {
        if (answers.isEmpty()) {
            val base = LinkedHashMap<Int, String>()
            // 1) 页面带回的服务端暂存答案做底；2) 旋转快照优先于页面；
            // 3) 本地草稿最后叠加（本地优先）。
            initialAnswersFromPage(page).forEach { (index, value) -> base[index] = value }
            decodeAnswersSnapshot(answersSnapshot).forEach { (index, value) -> base[index] = value }
            base.forEach { (index, value) -> answers[index] = value }

            val draft = draftStore.load(page.courseId, page.classId, page.examId)
            if (draft != null) {
                mergeDraftIntoAnswers(page, answers.toMap(), draft).forEach { (index, value) ->
                    answers[index] = value
                }
                if (draft.currentPage in questions.indices) {
                    savedPage = draft.currentPage
                    pagerState.scrollToPage(draft.currentPage)
                }
            }
        }
    }
    val answersView = answers.toMap()
    LaunchedEffect(answersView) { answersSnapshot = encodeAnswersSnapshot(answersView) }

    fun answersByQid(): Map<String, String> = questions.mapIndexedNotNull { index, question ->
        val value = answers[index]?.trim().orEmpty()
        if (value.isBlank()) null else question.id to value
    }.toMap()

    // 防抖落盘：答案/当前页变化停止 400ms 后保存一次。
    LaunchedEffect(answersView, pagerState.currentPage) {
        delay(400)
        if (!draftEnabled) return@LaunchedEffect
        draftStore.save(
            page.courseId,
            page.classId,
            page.examId,
            answersByQid(),
            pagerState.currentPage,
        )
    }

    // 离开页面 / 退到后台立即保存一次。
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(page) {
        val observer = LifecycleEventObserver { _, event ->
            // 从「大模型 API」设置页返回后重新判断，开关可再次开启。
            if (event == Lifecycle.Event.ON_RESUME) {
                modelConfigured = LlmAssistant.hasConfiguredModel(context)
            }
            if (event == Lifecycle.Event.ON_STOP && draftEnabled) {
                draftStore.save(
                    page.courseId,
                    page.classId,
                    page.examId,
                    answersByQid(),
                    pagerState.currentPage,
                )
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (draftEnabled) draftStore.save(
                page.courseId,
                page.classId,
                page.examId,
                answersByQid(),
                pagerState.currentPage,
            )
        }
    }
    val thinking = remember(page) { mutableStateMapOf<Int, String>() }
    val explanations = remember(page) { mutableStateMapOf<Int, String>() }
    val aiErrors = remember(page) { mutableStateMapOf<Int, String>() }
    val thinkingExpanded = remember(page) { mutableStateMapOf<Int, Boolean>() }

    var autoMode by remember(page) { mutableStateOf(false) }
    var autoJob by remember(page) { mutableStateOf<Job?>(null) }
    var aiRunningIndex by remember(page) { mutableStateOf<Int?>(null) }
    var sheetOpen by remember(page) { mutableStateOf(false) }
    // 状态提到 if 之外，关闭后保持 Hidden，下次展开才有进入动画。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var submitting by remember(page) { mutableStateOf(false) }
    var confirmSubmit by remember(page) { mutableStateOf(false) }
    var result by remember(page) { mutableStateOf<CxSelfTestSubmitResult?>(null) }
    var confirmRefresh by remember(page) { mutableStateOf(false) }

    fun syncFillFromAnswer(index: Int, answer: String) {
        answers[index] = answer
    }

    suspend fun askExplanation(question: CxSelfTestQuestion, answer: String): String {
        val prompt = "题目：${question.title}\n选项：${question.options.joinToString("；") { "${it.key}.${it.text}" }}" +
            "\n答案：$answer\n请用 1-2 句中文简要解释为什么是这个答案，不要重复题目或答案。"
        return when (
            val r = LlmAssistant.complete(
                context,
                messages = listOf(LlmMessage(role = "user", text = prompt)),
                system = "你是答题助手，只输出简短解析，不输出其它内容。",
                temperature = 0.2,
                source = "学习通自测",
            )
        ) {
            is LlmAssistantResult.Success -> r.text.trim()
            is LlmAssistantResult.Failure -> ""
        }
    }

    suspend fun runAi(index: Int, overwrite: Boolean): Boolean {
        if (aiRunningIndex != null) return false
        if (!LlmAssistant.hasConfiguredModel(context)) {
            modelConfigured = false
            showConfigDialog = true
            return false
        }
        val question = questions.getOrNull(index) ?: return false
        aiRunningIndex = index
        aiErrors.remove(index)
        thinking[index] = ""
        // 关闭「生成解析」时不动已有解析，只填答案。
        if (explainEnabled) explanations[index] = ""
        val state = arrayOf(CxSelfTestStreamState())
        try {
            LlmAssistant.stream(
                context,
                messages = listOf(LlmMessage(role = "user", text = CxSelfTestAi.prompt(question))),
                system = CxSelfTestAi.SYSTEM_PROMPT,
                temperature = 0.0,
                source = "学习通自测",
            ).collect { event ->
                when (event) {
                    is LlmStreamEvent.TextDelta ->
                        state[0] = appendContent(state[0], event.text)

                    is LlmStreamEvent.Completed -> Unit
                    is LlmStreamEvent.Failed -> aiErrors[index] = event.message
                    is LlmStreamEvent.ReasoningDelta -> {
                        state[0] = appendReasoning(state[0], event.text)
                        thinking[index] = state[0].reasoning
                    }
                }
            }
            val normalized = CxSelfTestAi.normalize(question, state[0].content)
            if (!normalized.ok) {
                aiErrors[index] = normalized.message
                return false
            }
            if (overwrite || answers[index].isNullOrBlank()) {
                syncFillFromAnswer(index, normalized.answer)
            }
            // 每答一题立刻 preview-save 暂存：交卷表单不带答案，没暂存就是空卷。
            val saved = repository.saveAnswerAndUpdate(
                workingPage,
                question.id,
                saveAnswerValue(question, normalized.answer),
            )
            workingPage = saved.page
            if (!saved.result.ok) {
                aiErrors[index] = "暂存答案失败：${saved.result.message.ifBlank { "请重试" }}"
                return false
            }
            if (explainEnabled) {
                explanations[index] = askExplanation(question, normalized.answer)
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            aiErrors[index] = e.cxMessage()
            return false
        } finally {
            thinking[index] = state[0].reasoning
            aiRunningIndex = null
        }
    }

    fun answeredIndexes(): Set<Int> = answers.filterValues { it.isNotBlank() }.keys

    fun startAuto() {
        autoJob?.cancel()
        autoJob = scope.launch {
            var index = pagerState.currentPage.coerceAtLeast(0)
            while (isActive && autoMode && index < questions.size) {
                pagerState.animateScrollToPage(index)
                if (answers[index].isNullOrBlank()) {
                    // 暂存失败就停下自动作答，绝不带着未暂存的答案去交卷。
                    if (!runAi(index, overwrite = false)) {
                        autoMode = false
                        break
                    }
                }
                index++
            }
            autoMode = false
        }
    }

    /**
     * 提交：先逐题 preview-save 暂存（任何一题失败即中止、不交卷），
     * 全部成功后再用最新 enc 交卷；交卷表单不带答案字段。
     */
    fun submit() {
        val pending = answers.entries
            .filter { it.value.isNotBlank() }
            .sortedBy { it.key }
        if (pending.isEmpty()) {
            result = CxSelfTestSubmitResult(false, "还没有作答，无法交卷")
            return
        }
        scope.launch {
            submitting = true
            try {
                var pageCursor = workingPage
                pending.forEachIndexed { position, (index, raw) ->
                    val question = questions.getOrNull(index) ?: return@forEachIndexed
                    submitStage = "正在暂存答案 ${position + 1}/${pending.size}…"
                    val saved = repository.saveAnswerAndUpdate(
                        pageCursor,
                        question.id,
                        saveAnswerValue(question, raw),
                    )
                    pageCursor = saved.page
                    if (!saved.result.ok) {
                        result = CxSelfTestSubmitResult(
                            false,
                            "第 ${index + 1} 题暂存失败：${saved.result.message.ifBlank { "请重试" }}",
                        )
                        return@launch
                    }
                }
                workingPage = pageCursor
                submitStage = "正在交卷…"
                val outcome = repository.submit(pageCursor)
                result = outcome
                if (outcome.ok) {
                    draftEnabled = false
                    draftStore.clear(page.courseId, page.classId, page.examId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                result = CxSelfTestSubmitResult(false, e.cxMessage())
            } finally {
                submitting = false
                submitStage = ""
            }
        }
    }

    // 大标题在滚动时平滑收进标准标题栏；当前题目的纵向滚动驱动折叠，横向翻页不触发。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("模拟测验") },
                subtitle = { Text(course.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            val current = pagerState.currentPage
                            scope.launch { runAi(current, overwrite = true) }
                        },
                        enabled = aiRunningIndex == null && questions.isNotEmpty(),
                    ) { Text("AI答题") }
                    IconButton(onClick = {
                        if (answers.toMap().values.any { it.isNotBlank() }) confirmRefresh = true
                        else onRefresh()
                    }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新整卷")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        if (questions.isEmpty()) {
            EmptyParseCard(context = context, page = page, modifier = Modifier.padding(padding))
            return@Scaffold
        }

        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f),
                ) { pageIndex ->
                    QuestionPage(
                        question = questions[pageIndex],
                        index = pageIndex,
                        answer = answers[pageIndex].orEmpty(),
                        onAnswer = { value -> answers[pageIndex] = value },
                        thinking = thinking[pageIndex].orEmpty(),
                        thinkingExpanded = thinkingExpanded[pageIndex] ?: true,
                        onToggleThinking = {
                            thinkingExpanded[pageIndex] = !(thinkingExpanded[pageIndex] ?: true)
                        },
                        explanation = explanations[pageIndex].orEmpty(),
                        aiError = aiErrors[pageIndex].orEmpty(),
                        aiRunning = aiRunningIndex == pageIndex,
                        isLast = pageIndex == questions.lastIndex,
                        onSubmit = { confirmSubmit = true },
                    )
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { bottomControlsHeightPx = it.size.height },
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Switch(
                        checked = autoMode,
                        onCheckedChange = { on ->
                            if (on && !LlmAssistant.hasConfiguredModel(context)) {
                                modelConfigured = false
                                showConfigDialog = true
                            } else {
                                autoMode = on
                                if (on) startAuto() else autoJob?.cancel()
                            }
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("AI 自动作答", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.weight(1f))
                    Text("生成解析", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(4.dp))
                    Switch(
                        checked = explainEnabled,
                        onCheckedChange = { on ->
                            explainEnabled = on
                            settings.setExplanationEnabled(on)
                        },
                    )
                }

                // 交卷前会逐题暂存，这里显示当前阶段与进度。
                if (submitting) {
                    Text(
                        submitStage.ifBlank { "正在交卷…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                // 未配置模型时给一个直达设置页的入口；从设置页返回后 ON_RESUME 重新判断。
                if (!modelConfigured) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "还没有配置大模型 API",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            PageActivity.start(context, Routes.llmSettings())
                        }) { Text("去配置大模型 API") }
                    }
                }
                }
            }

            // 右下角悬浮球：显示已答/总数，点开答题卡。
            // 底边上移到底部设置区之上，避免挡住「生成解析」开关和未配置模型时的设置按钮。
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 16.dp,
                        bottom = with(LocalDensity.current) {
                            bottomControlsHeightPx.toDp()
                        } + 12.dp,
                    )
                    .size(64.dp)
                    .clip(CircleShape)
                    .clickable { sheetOpen = true },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    // 已答比例是确定进度，不是加载态：用波浪进度环，与其它进度条同一形态。
                    CircularWavyProgressIndicator(
                        progress = {
                            if (questions.isEmpty()) 0f
                            else answeredIndexes().size.toFloat() / questions.size
                        },
                        modifier = Modifier.size(64.dp),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "${pagerState.currentPage + 1}/${questions.size}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text("答题卡", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }

    if (sheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = sheetState,
        ) {
            AnswerSheet(
                questions = questions,
                currentIndex = pagerState.currentPage,
                answeredIndexes = answeredIndexes(),
                onJump = { index ->
                    // 跳题前先播完收起动画，再移除面板并滚动到目标页。
                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                        if (!sheetState.isVisible) {
                            sheetOpen = false
                            scope.launch { pagerState.animateScrollToPage(index) }
                        }
                    }
                },
            )
        }
    }

    if (confirmSubmit) {
        val unanswered = questions.indices.count { answers[it].isNullOrBlank() }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text("交卷") },
            text = {
                Text(
                    if (unanswered > 0) "还有 $unanswered 题未作答，确定交卷吗？"
                    else "确定交卷吗？",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmSubmit = false
                    submit()
                }) { Text("交卷") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSubmit = false }) { Text("再检查一下") }
            },
        )
    }

    if (confirmRefresh) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmRefresh = false },
            title = { Text("刷新整卷") },
            text = { Text("刷新需要重新完成安全验证，未提交的答案会丢失。确定刷新吗？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRefresh = false
                    draftEnabled = false
                    draftStore.clear(page.courseId, page.classId, page.examId)
                    onRefresh()
                }) { Text("刷新") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRefresh = false }) { Text("取消") }
            },
        )
    }

    if (showConfigDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showConfigDialog = false },
            title = { Text("需要配置大模型") },
            text = { Text(LlmAssistant.NO_CONFIG_MESSAGE) },
            confirmButton = {
                TextButton(onClick = {
                    showConfigDialog = false
                    PageActivity.start(context, Routes.llmSettings())
                }) { Text("去配置大模型 API") }
            },
            dismissButton = {
                TextButton(onClick = { showConfigDialog = false }) { Text("取消") }
            },
        )
    }

    result?.let { outcome ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { result = null },
            title = { Text(if (outcome.ok) "交卷成功" else "交卷失败") },
            text = { Text(outcome.message.ifBlank { if (outcome.ok) "已提交" else "请稍后重试" }) },
            confirmButton = {
                TextButton(onClick = {
                    result = null
                    if (outcome.ok) onFinished()
                }) { Text("好") }
            },
        )
    }

    LaunchedEffect(page) {
        if (page.questions.isEmpty()) return@LaunchedEffect
        // 进入先定位到第一题（pager 自身默认 0），不自动作答。
    }
}

@Composable
private fun QuestionPage(
    question: CxSelfTestQuestion,
    index: Int,
    answer: String,
    onAnswer: (String) -> Unit,
    thinking: String,
    thinkingExpanded: Boolean,
    onToggleThinking: () -> Unit,
    explanation: String,
    aiError: String,
    aiRunning: Boolean,
    isLast: Boolean,
    onSubmit: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "第 ${index + 1} 题 · ${question.type.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(question.title, style = MaterialTheme.typography.bodyLarge)
                    HorizontalDivider()
                    when (question.type) {
                        CxSelfTestQType.MULTI -> question.options.forEach { option ->
                            val checked = answer.uppercase().contains(option.key.uppercase())
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val selected = answer.uppercase().toSet()
                                        val key = option.key.uppercase().first()
                                        val next = if (key in selected) selected - key else selected + key
                                        onAnswer(next.sorted().joinToString(""))
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text("${option.key}. ${option.text}")
                            }
                        }

                        CxSelfTestQType.FILL -> {
                            val parts = List(question.fillCount.coerceAtLeast(1)) {
                                answer.split('|').getOrElse(it) { "" }
                            }
                            parts.forEachIndexed { blankIndex, value ->
                                OutlinedTextField(
                                    value = value,
                                    onValueChange = { input ->
                                        val list = parts.toMutableList()
                                        list[blankIndex] = input
                                        onAnswer(list.joinToString("|"))
                                    },
                                    label = {
                                        Text(
                                            if (parts.size > 1) "第 ${blankIndex + 1} 空" else "答案",
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        CxSelfTestQType.ESSAY -> OutlinedTextField(
                            value = answer,
                            onValueChange = onAnswer,
                            label = { Text("答案") },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        else -> question.options.forEach { option ->
                            val checked = answer.equals(option.key, ignoreCase = true)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onAnswer(option.key) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = checked, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Text("${option.key}. ${option.text}")
                            }
                        }
                    }
                    if (aiRunning) {
                        Text(
                            "AI 正在作答…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (aiError.isNotBlank()) {
                        Text(
                            aiError,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        if (thinking.isNotBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onToggleThinking),
                        ) {
                            Text(
                                "思考过程",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (thinkingExpanded) "收起" else "展开",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (thinkingExpanded) {
                            Text(
                                thinking,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (explanation.isNotBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("解析", style = MaterialTheme.typography.labelLarge)
                        Text(explanation, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // 只有最后一页底部出现「提交」；任何情况下都不自动交卷。
        if (isLast) {
            item {
                androidx.compose.material3.Button(
                    onClick = onSubmit,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("提交") }
            }
        }
    }
}

@Composable
private fun AnswerSheet(
    questions: List<CxSelfTestQuestion>,
    currentIndex: Int,
    answeredIndexes: Set<Int>,
    onJump: (Int) -> Unit,
) {
    val statuses = answerSheetStatuses(questions.size, currentIndex, answeredIndexes)
    LazyVerticalGrid(
        columns = GridCells.Fixed(6),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(questions, key = { index, _ -> index }) { index, _ ->
            val status = statuses.getOrNull(index) ?: CxAnswerCellStatus.UNANSWERED
            val color = when (status) {
                CxAnswerCellStatus.CURRENT -> MaterialTheme.colorScheme.primary
                CxAnswerCellStatus.ANSWERED -> MaterialTheme.colorScheme.primaryContainer
                CxAnswerCellStatus.UNANSWERED -> MaterialTheme.colorScheme.surfaceContainerHighest
            }
            Surface(
                shape = CircleShape,
                color = color,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .clickable { onJump(index) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("${index + 1}", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun EmptyParseCard(context: Context, page: CxSelfTestAnswerPage, modifier: Modifier = Modifier) {
    val features = remember(page.sourceHtml) { CxSelfTestDiagnostics.features(page.sourceHtml) }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("没有解析到题目", style = MaterialTheme.typography.titleSmall)
            Text(
                "可能被安全验证拦住了，或页面结构与解析器不一致。可复制脱敏后的结构给我们对照。",
                style = MaterialTheme.typography.bodySmall,
            )
            features.forEach { (name, count) ->
                Text("$name：$count", style = MaterialTheme.typography.labelSmall)
            }
            Text(
                "页面 ${page.sourceHtml.length} 字符 · enc ${if (page.enc.isBlank()) "无" else "有"}",
                style = MaterialTheme.typography.labelSmall,
            )
            TextButton(onClick = {
                val text = CxSelfTestDiagnostics.redact(page.sourceHtml)
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("自测页面结构", text))
                Toast.makeText(context, "已复制脱敏页面结构", Toast.LENGTH_SHORT).show()
            }) { Text("复制页面结构") }
        }
    }
}
