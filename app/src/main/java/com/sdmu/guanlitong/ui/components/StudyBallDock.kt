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
     * 松手是否吸附。与 [sideForRelease] 同一规则：只有越界超过控件宽度 1/3 才吸附，
     * 普通靠边保持原位置。[thresholdPx] 仅为旧调用方保留，不再参与判定。
     */
    @Suppress("UNUSED_PARAMETER")
    fun sideFor(x: Float, ballWidth: Float, parentWidth: Float, thresholdPx: Float): StudyBallSide =
        sideForRelease(x, ballWidth, parentWidth)

    /**
     * 松手吸附规则：允许球体拖出屏幕边缘，只有越界超过控件宽度的 1/3 才吸附；
     * 未超过就停在松手位置（再由 [clampDragX] 保留一条可见边，保证能拖回来）。
     */
    fun sideForRelease(x: Float, ballWidth: Float, parentWidth: Float): StudyBallSide {
        if (ballWidth <= 0f) return StudyBallSide.NONE
        val snapDistance = ballWidth / 3f
        val overhangLeft = -x
        val overhangRight = x + ballWidth - parentWidth
        return when {
            overhangLeft > snapDistance -> StudyBallSide.LEFT
            overhangRight > snapDistance -> StudyBallSide.RIGHT
            else -> StudyBallSide.NONE
        }
    }

    /** 拖出屏幕时至少保留的可见宽度（取把手宽度与控件宽度的较小者）。 */
    fun minVisiblePx(ballWidth: Float, handleWidthPx: Float): Float =
        minOf(ballWidth, handleWidthPx).coerceAtLeast(0f)

    /** 拖动/未吸附时允许的 x 范围：两端都可以露出屏幕，但保留最小可见宽度。 */
    fun clampDragX(
        x: Float,
        ballWidth: Float,
        parentWidth: Float,
        minVisiblePx: Float,
    ): Float {
        val minX = -(ballWidth - minVisiblePx).coerceAtLeast(0f)
        val maxX = (parentWidth - minVisiblePx).coerceAtLeast(minX)
        return x.coerceIn(minX, maxX)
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

    /** 拖拽中的一次摆位：允许越出左右屏幕边，但保留最小可见宽度。 */
    fun placement(
        x: Float,
        y: Float,
        ballWidth: Float,
        ballHeight: Float,
        parentWidth: Float,
        parentHeight: Float,
        bottomAvoidPx: Float,
        minVisiblePx: Float = 24f,
    ): Pair<Float, Float> = Pair(
        clampDragX(x, ballWidth, parentWidth, minVisiblePx),
        clampY(y, ballHeight, parentHeight, bottomAvoidPx),
    )
}