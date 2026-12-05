package com.sdmu.guanlitong.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.sdmu.guanlitong.ui.theme.Dimens

/**
 * 加载态的统一出口。
 *
 * - [CenteredLoading]：页面 / 列表 / 详情 / sheet 内容首次加载或整体加载。占满可用区域并正中显示
 *   [ExpressiveLoading]，下方可选一行说明。全 App 的「加载中」都是这一种。
 * - [ExpressiveLoading]：形变动画本体（M3E [LoadingIndicator]），只有需要自己排版时才直接用。
 * - [InlineLoading]：内容已显示时，按钮里或图标位的进行中指示（M3E [ContainedLoadingIndicator]）。
 * - [WavyLoading]：内容已显示时顶部的一条不确定波浪进度条，用于提交 / 安装 / 更新进行中。
 *
 * 加载态不再使用 CircularProgressIndicator，也不用线性进度条充当整页加载。
 */
@Composable
fun CenteredLoading(
    modifier: Modifier = Modifier,
    text: String? = null,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ExpressiveLoading()
            if (text != null) {
                Spacer(Modifier.height(Dimens.SpaceLarge))
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveLoading(modifier: Modifier = Modifier) {
    LoadingIndicator(modifier = modifier)
}

/**
 * 按钮里 / 图标位的进行中指示。[size] 默认取图标档位里的一档，与按钮内图标相当。
 *
 * 按钮在提交期间通常是禁用态，内容色会变淡，所以 [color] 不跟随内容色：实心按钮里传
 * `MaterialTheme.colorScheme.onPrimary`，描边 / 文字 / 色调按钮和普通行内用默认值即可。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InlineLoading(
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = Dimens.SizeM,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    ContainedLoadingIndicator(
        modifier = modifier.size(size),
        containerColor = Color.Transparent,
        indicatorColor = color,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WavyLoading(modifier: Modifier = Modifier) {
    LinearWavyProgressIndicator(modifier = modifier)
}
