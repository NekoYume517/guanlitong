package com.sdmu.guanlitong.ui.zhs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.sdmu.guanlitong.data.zhs.ZhsAnswerPage
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsQuestion
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.ui.components.TransientFeedbackState
import com.sdmu.guanlitong.ui.components.connectSnackbar
import kotlinx.coroutines.Job

/**
 * 回答详情页的界面状态：回答列表、草稿与发布/AI 生成。
 *
 * 页面是独立 Activity，问题列表页仍在任务栈里；返回由系统栈负责，
 * 这里不保存任何「页内返回」状态。
 */
internal class QaAnswerState {
    var answers by mutableStateOf<ZhsAnswerPage?>(null)
    var answersLoading by mutableStateOf(false)
    var answersError by mutableStateOf<String?>(null)
    var answersKey by mutableIntStateOf(0)

    var draft by mutableStateOf("")
    var submitting by mutableStateOf(false)

    /** 提交、AI 生成的结果：一次性提示，不留在页面里。 */
    val feedback = TransientFeedbackState()

    var aiAnswerLoading by mutableStateOf(false)
    var aiAnswerJob: Job? = null

    fun cancelAiAnswer() {
        aiAnswerJob?.cancel()
        aiAnswerJob = null
        aiAnswerLoading = false
    }
}

/**
 * 知到问答「回答详情」独立二级页：按 questionId 拉回答，可刷新、AI 回答与发布。
 *
 * 顶栏返回直接 finish 当前 Activity，交给系统返回栈；问题正文由回答接口返回。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhsQaAnswerScreen(
    course: ZhsCourse,
    questionId: String,
    questionHint: ZhsQuestion? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repo = remember(context) { ZhsRepository(context.applicationContext) }
    val qa = remember(questionId) { QaAnswerState() }
    val snackbar = remember { SnackbarHostState() }
    qa.feedback.connectSnackbar(snackbar)
    // 大标题在滚动时平滑收进标准标题栏；回答列表从顶栏下方滚过。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(course.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                subtitle = {
                    Text(
                        buildString {
                            append(course.teacher)
                            if (course.school.isNotBlank()) append(" · ").append(course.school)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { qa.answersKey++ }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        AnswerContent(
            course = course,
            repo = repo,
            questionId = questionId,
            qa = qa,
            questionHint = questionHint,
            bottomPadding = padding.calculateBottomPadding(),
            topPadding = padding.calculateTopPadding(),
        )
    }
}
