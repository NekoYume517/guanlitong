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
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsCourseDetail
import com.sdmu.guanlitong.data.zhs.ZhsRepository

/**
 * 知到「章节刷课」独立页：进入时加载章节树与进度，自带刷新与返回。
 *
 * 内容和刷课交互复用 [ChaptersContent]（章节树、开始/停止刷课、倍速、跳进度页）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZhsChaptersScreen(
    course: ZhsCourse,
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenProgress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repo = remember(context) { ZhsRepository(context.applicationContext) }
    val chapters = remember(course) { Loader<ZhsCourseDetail>() }
    val brush = remember(course) { BrushState() }

    AutoLoad(active = true, loader = chapters) { repo.courseDetail(course) }

    // 大标题在滚动时平滑收进标准标题栏；章节树从顶栏下方滚过。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
                    IconButton(onClick = chapters::retry) {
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
            ChaptersContent(
                course = course,
                loader = chapters,
                brush = brush,
                onOpenProgress = onOpenProgress,
                onOpenAccount = onOpenAccount,
                bottomPadding = padding.calculateBottomPadding(),
            )
        }
    }
}
