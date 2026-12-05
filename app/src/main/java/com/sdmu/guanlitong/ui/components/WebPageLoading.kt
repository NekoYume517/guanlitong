package com.sdmu.guanlitong.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * 网页容器的加载态，放在 WebView 所在的 [BoxScope] 里、WebView 之后。
 *
 * - 首屏：页面还从来没显示完过，内容区是空的，正中转圈。
 * - 之后：站内跳转或刷新时旧页面仍在屏，只在顶部画一条波浪进度条；
 *   [progress] 是 0f..1f 的真实进度，拿不到数值就不传，用不确定态。
 *
 * [loading] 为 false 时不画任何东西。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxScope.WebPageLoading(
    loading: Boolean,
    pageShown: Boolean,
    progress: (() -> Float)? = null,
) {
    if (!loading) return
    val line = Modifier
        .fillMaxWidth()
        .align(Alignment.TopCenter)
    when {
        !pageShown -> CenteredLoading(Modifier.fillMaxSize())
        progress != null -> LinearWavyProgressIndicator(progress = progress, modifier = line)
        else -> LinearWavyProgressIndicator(modifier = line)
    }
}
