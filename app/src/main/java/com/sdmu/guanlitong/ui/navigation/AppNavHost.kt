package com.sdmu.guanlitong.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sdmu.guanlitong.ui.theme.effectsDefault
import com.sdmu.guanlitong.ui.theme.effectsFast
import com.sdmu.guanlitong.ui.theme.spatialDefault
import com.sdmu.guanlitong.ui.theme.spatialFast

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
            // 进入：淡入 + 弹簧缩放（0.96→1）；退出：快速淡出 + 微缩（1→0.98），幅度克制。
            (fadeIn(effectsDefault()) + scaleIn(spatialDefault(), initialScale = 0.96f)) togetherWith
                (fadeOut(effectsFast()) + scaleOut(spatialFast(), targetScale = 0.98f))
        },
        label = "rootTab",
    ) { content(it) }
}
