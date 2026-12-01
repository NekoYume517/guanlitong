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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsRepository

/**
 * 知到「课程问答」独立页：最热/最新、提问表单、AI 自动操作、问题列表与回答详情。
 *
 * 列表交给 [QaContent] 的 AutoLoadQuestions 首次进入加载；刷新时若正看回答详情
 * 就重拉回答，否则重拉问题列表。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhsQaScreen(
    course: ZhsCourse,
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repo = remember(context) { ZhsRepository(context.applicationContext) }
    val qa = remember(course) { QaState() }

    Scaffold(
        modifier = modifier,
        topBar = {
            MediumFlexibleTopAppBar(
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
                    IconButton(
                        onClick = {
                            if (qa.open != null) qa.answersKey++ else qa.retry()
                        },
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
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
                bottomPadding = padding.calculateBottomPadding(),
            )
        }
    }
}
