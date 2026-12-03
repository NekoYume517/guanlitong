package com.sdmu.guanlitong.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec

/**
 * 动效规范的唯一出口（顶层非 Composable 函数）。
 *
 * 为什么要提成普通函数，而不是在调用处读 `MaterialTheme.motionScheme`：
 * [androidx.compose.animation.AnimatedContent] 的 `transitionSpec` 是普通 lambda，
 * 在 @Composable 组合上下文之外执行，读不到 `MaterialTheme.motionScheme`；
 * 因此把 [AppMotionScheme] 里同一份弹簧参数暴露成顶层函数，
 * 让页面转场 lambda 能直接调用，同时与主题共用同一套参数，避免两处各写一份。
 */

/** 默认空间弹簧：位移/缩放类转场用，稍慢、有回弹。 */
internal fun <T> spatialDefault(): FiniteAnimationSpec<T> = AppMotionScheme.defaultSpatialSpec()

/** 快速空间弹簧：退出这类需要利落的位移/缩放转场。 */
internal fun <T> spatialFast(): FiniteAnimationSpec<T> = AppMotionScheme.fastSpatialSpec()

/** 默认效果弹簧：淡入/淡化这类效果类转场。 */
internal fun <T> effectsDefault(): FiniteAnimationSpec<T> = AppMotionScheme.defaultEffectsSpec()

/** 快速效果弹簧：退出淡化，收得更干脆。 */
internal fun <T> effectsFast(): FiniteAnimationSpec<T> = AppMotionScheme.fastEffectsSpec()
