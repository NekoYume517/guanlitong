package com.sdmu.guanlitong.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
    AnimatedContent(
        targetState = route,
        modifier = modifier,
        transitionSpec = {
            fadeIn(tween(180, delayMillis = 40)) togetherWith fadeOut(tween(100))
        },
        label = "rootTab",
    ) { content(it) }
}
