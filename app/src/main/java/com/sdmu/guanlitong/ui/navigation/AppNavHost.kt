package com.sdmu.guanlitong.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** 根页状态与选中底栏同步更新，初始页不做首屏退出。 */
@Composable
fun RootTabHost(
    route: String,
    onSelectRoot: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (String) -> Unit,
) {
    BackHandler(enabled = route != Routes.OVERVIEW) { onSelectRoot(Routes.OVERVIEW) }
    // 用 AnimatedContent 的默认转场（淡入淡出），不再叠加自定义缩放。
    AnimatedContent(
        targetState = route,
        modifier = modifier,
        label = "rootTab",
    ) { content(it) }
}
