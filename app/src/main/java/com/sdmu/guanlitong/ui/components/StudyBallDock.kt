package com.sdmu.guanlitong.ui.components

/** 浮球贴边方向：NONE 是完整胶囊，LEFT/RIGHT 是贴在屏幕边的半球。 */
enum class StudyBallSide { NONE, LEFT, RIGHT }

/**
 * 浮球贴边、展开与越界钳制的纯决策：不依赖 Compose/Android，单测直接覆盖。
 *
 * 所有坐标都是球体左上角相对「可用区域」（通常是父 Box 的安全区）的 px 值；
 * 由调用方把 dp 阈值换算成 px 再传进来。
 */
object StudyBallDock {

    /**
     * 松手时距离哪条边足够近。
     *
     * @param x 球体当前的左边界。
     * @param ballWidth 完整胶囊的宽度。
     * @param thresholdPx 吸附阈值（24–40dp 换算成 px）。
     */
    fun sideFor(x: Float, ballWidth: Float, parentWidth: Float, thresholdPx: Float): StudyBallSide {
        val maxX = (parentWidth - ballWidth).coerceAtLeast(0f)
        if (maxX <= 0f) return StudyBallSide.NONE
        return when {
            x <= thresholdPx -> StudyBallSide.LEFT
            x >= maxX - thresholdPx -> StudyBallSide.RIGHT
            else -> StudyBallSide.NONE
        }
    }

    /** 贴边后胶囊应有的 x（半球自己另行贴边渲染）。 */
    fun dockedX(side: StudyBallSide, ballWidth: Float, parentWidth: Float): Float =
        when (side) {
            StudyBallSide.LEFT -> 0f
            StudyBallSide.RIGHT -> (parentWidth - ballWidth).coerceAtLeast(0f)
            StudyBallSide.NONE -> clampX(0f, ballWidth, parentWidth)
        }

    /** 从半球点开时把胶囊往内挪一点，避免手指还压在屏幕边缘。 */
    fun expandedX(
        side: StudyBallSide,
        ballWidth: Float,
        parentWidth: Float,
        insetPx: Float,
    ): Float = when (side) {
        StudyBallSide.LEFT -> insetPx.coerceIn(0f, (parentWidth - ballWidth).coerceAtLeast(0f))
        StudyBallSide.RIGHT ->
            ((parentWidth - ballWidth).coerceAtLeast(0f) - insetPx).coerceAtLeast(0f)
        StudyBallSide.NONE -> clampX(0f, ballWidth, parentWidth)
    }

    /** 半圆/胶囊之间按中心纵向位置换算，避免换形态时突然向下跳。 */
    fun centeredY(currentY: Float, currentHeight: Float, newHeight: Float): Float =
        currentY + currentHeight / 2f - newHeight / 2f

    /** 收起后锚点按半球的可见矩形，而非原胶囊高度计算。 */
    fun collapsedY(
        capsuleY: Float,
        capsuleHeight: Float,
        parentHeight: Float,
        handleHeight: Float,
        bottomAvoidPx: Float,
    ): Float = clampY(
        centeredY(capsuleY, capsuleHeight, handleHeight),
        handleHeight,
        parentHeight,
        bottomAvoidPx,
    )

    fun clampX(x: Float, ballWidth: Float, parentWidth: Float): Float =
        x.coerceIn(0f, (parentWidth - ballWidth).coerceAtLeast(0f))

    /** 球底边永远留在底部让出区（App 底栏/系统导航栏）之上。 */
    fun clampY(y: Float, ballHeight: Float, parentHeight: Float, bottomAvoidPx: Float): Float =
        y.coerceIn(0f, (parentHeight - ballHeight - bottomAvoidPx).coerceAtLeast(0f))

    /** 拖拽中的一次摆位：x/y 都钳制在可用区域内。 */
    fun placement(
        x: Float,
        y: Float,
        ballWidth: Float,
        ballHeight: Float,
        parentWidth: Float,
        parentHeight: Float,
        bottomAvoidPx: Float,
    ): Pair<Float, Float> = Pair(
        clampX(x, ballWidth, parentWidth),
        clampY(y, ballHeight, parentHeight, bottomAvoidPx),
    )
}