package com.sdmu.guanlitong.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Material 3 Expressive 的不确定进度加载指示。
 *
 * - [WavyLoading]：整条波浪滚动的不确定进度条，适合放在列表顶部 / 横向占位，
 *   表示「正在拉取数据」。
 * - [ExpressiveLoading]：[LoadingIndicator]（MaterialShapes 形变动画），
 *   适合作为一个全屏或整块的加载占位。只替换尺寸 ≥32dp 的大转圈，
 *   行内小 spinner（<24dp）保持原来的 [androidx.compose.material3.CircularProgressIndicator]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WavyLoading(modifier: Modifier = Modifier) {
    LinearWavyProgressIndicator(modifier = modifier)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveLoading(modifier: Modifier = Modifier) {
    LoadingIndicator(modifier = modifier)
}
