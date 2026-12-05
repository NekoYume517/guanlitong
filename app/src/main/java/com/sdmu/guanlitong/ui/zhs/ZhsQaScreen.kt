package com.sdmu.guanlitong.ui.zhs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsQuestion
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import com.sdmu.guanlitong.ui.components.connectSnackbar

/**
 * 知到「课程问答」独立页：最热/最新、提问表单、AI 自动操作与问题列表。
 *
 * 回答详情是同级的另一个独立页面（`zhs_course_qa_answer/...`），
 * 点某条问题即入栈新 Activity；返回时本页仍在任务栈里，列表位置自然保留。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhsQaScreen(
    course: ZhsCourse,
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenQuestion: (ZhsQuestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repo = remember(context) { ZhsRepository(context.applicationContext) }
    val qa = remember(course) { QaState() }
    val snackbar = remember { SnackbarHostState() }
    qa.feedback.connectSnackbar(snackbar)
    // 大标题在滚动时平滑收进标准标题栏；固定操作条留在栏下，问题列表参与嵌套滚动。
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
                    IconButton(onClick = qa::retry) {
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
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .imePadding(),
        ) {
            QaContent(
                course = course,
                repo = repo,
                qa = qa,
                onOpenAccount = onOpenAccount,
                onOpenQuestion = onOpenQuestion,
                bottomPadding = padding.calculateBottomPadding(),
            )
        }
    }
}
