package com.sdmu.guanlitong.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 Expressive 波浪线性进度条的统一封装，只覆盖确定进度（0f..1f）。
 *
 * - [progress] 必须是 lambda（如 `{ fraction }`），不要传普通 Float：
 *   Compose 每帧从 lambda 读取当前进度，进度变化只触发绘制层更新，
 *   不会让整块页面跟着重组。
 * - 平滑过渡：内部用 [animateFloatAsState] 把目标进度包成动画值，增加、减少、
 *   以及从 100% 回到 0%（切换题目 / 新一轮）都会平滑过渡，不会瞬间跳变。
 *   使用 NoBouncy 弹簧，避免超过目标后再回弹。
 * - [waving] 控制波浪是否起伏。任务运行中传 true；暂停 / 完成 / 失败时传 false，
 *   此时 amplitude 归零成一条平线，避免任务停下后进度条还在一直滚动。
 * - [wavelength] 一个完整波长的宽度，默认 24dp。波长过长时短进度段里看不出起伏，
 *   需要更密的波浪可调小。
 * - [amplitude] 波浪起伏幅度，默认 1f（相对值）。
 * - 高度：**高度太低会把波浪裁掉变成一条直线**。组件内部已用
 *   [heightIn] 保证最小 8dp，但调用方仍应给足高度（推荐 ≥10dp，或干脆不设固定高度），
 *   否则波浪起伏会被外层固定高度裁切。
 * - 说明：进度很小时不足一个波长，前几秒可能看不到明显起伏，属正常现象，
 *   随进度增长会逐渐显形，并不是组件没生效。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WavyProgress(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = WavyProgressIndicatorDefaults.indicatorColor,
    trackColor: Color = WavyProgressIndicatorDefaults.trackColor,
    waving: Boolean = true,
    wavelength: Dp = 24.dp,
    amplitude: Float = 1f,
) {
    // 目标进度先夹到 0f..1f，再交给动画；增加、减少、重置到 0 都平滑过渡。
    // NoBouncy 保证不会冲过目标再弹回；lambda 传参保留，避免每帧重组整块页面。
    val animated by animateFloatAsState(
        targetValue = progress().coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "wavyProgress",
    )
    LinearWavyProgressIndicator(
        progress = { animated },
        modifier = modifier.heightIn(min = 8.dp),
        color = color,
        trackColor = trackColor,
        amplitude = { if (waving) amplitude else 0f },
        wavelength = wavelength,
    )
}
