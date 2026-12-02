package com.sdmu.guanlitong.service

import android.content.Context

/** 悬浮窗管理用到的矩形（左上右下），纯数据便于单测。 */
data class CxOverlayBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/**
 * 后台悬浮窗的纯逻辑：是否推荐、是否展示、宽度与拖动位置夹取。
 *
 * 规则：
 * - 没有悬浮窗权限时最多推荐一次，用户选择后不再反复弹；
 * - 有权限且用户没关过 → 展示；用户拖到底部删除或手动关闭后记住关闭；
 * - 宽度固定为屏幕宽的 1/3；拖动不能压到状态栏/导航栏。
 */
/** 拖动结束时的贴边方向。 */
enum class CxOverlayDock { NONE, LEFT, RIGHT }

object CxOverlayPolicy {

    fun shouldRecommend(hasPermission: Boolean, alreadyRecommended: Boolean): Boolean =
        !hasPermission && !alreadyRecommended

    /**
     * 松手是否吸附：与 [dockSideForRelease] 同一规则——只有越界超过控件宽度 1/3
     * 才吸附，普通靠边保持原位置。[thresholdPx] 仅为旧调用方保留，不再参与判定。
     */
    @Suppress("UNUSED_PARAMETER")
    fun edgeDockFor(
        x: Int,
        viewWidth: Int,
        screenWidth: Int,
        thresholdPx: Int,
    ): CxOverlayDock = dockSideForRelease(x, viewWidth, screenWidth)

    /** 收起动画终点：卡片滑出屏幕，只留 [visibleEdgePx] 的一条边。 */
    fun collapsedCardX(
        side: CxOverlayDock,
        viewWidth: Int,
        screenWidth: Int,
        visibleEdgePx: Int,
    ): Int = when (side) {
        CxOverlayDock.LEFT -> -(viewWidth - visibleEdgePx).coerceAtLeast(0)
        CxOverlayDock.RIGHT -> screenWidth - visibleEdgePx
        CxOverlayDock.NONE -> (screenWidth - viewWidth).coerceAtLeast(0)
    }

    /**
     * 拖出屏幕时允许的 x 范围：两端都能越界，但保留 [minVisiblePx] 的可见边缘，
     * 保证用户还能把窗拖回来。
     */
    fun dragClampX(
        x: Int,
        viewWidth: Int,
        screenWidth: Int,
        minVisiblePx: Int,
    ): Int {
        val minX = -(viewWidth - minVisiblePx).coerceAtLeast(0)
        val maxX = (screenWidth - minVisiblePx).coerceAtLeast(minX)
        return x.coerceIn(minX, maxX)
    }

    /** 松手吸附规则：越界超过控件宽度 1/3 才吸附；否则停在松手位置。 */
    fun dockSideForRelease(x: Int, viewWidth: Int, screenWidth: Int): CxOverlayDock {
        if (viewWidth <= 0) return CxOverlayDock.NONE
        val overhangLeft = -x
        val overhangRight = x + viewWidth - screenWidth
        val snap = viewWidth / 3f
        return when {
            overhangLeft > snap -> CxOverlayDock.LEFT
            overhangRight > snap -> CxOverlayDock.RIGHT
            else -> CxOverlayDock.NONE
        }
    }

    /** 拖动窗与删除区的重叠面积占窗面积的比例。 */
    fun overlapRatio(
        viewLeft: Int,
        viewTop: Int,
        viewWidth: Int,
        viewHeight: Int,
        target: CxOverlayBounds,
    ): Float {
        val overlapW = (minOf(viewLeft + viewWidth, target.right) - maxOf(viewLeft, target.left))
            .coerceAtLeast(0)
        val overlapH = (minOf(viewTop + viewHeight, target.bottom) - maxOf(viewTop, target.top))
            .coerceAtLeast(0)
        val area = viewWidth.coerceAtLeast(1) * viewHeight.coerceAtLeast(1)
        return (overlapW.toFloat() * overlapH / area).coerceIn(0f, 1f)
    }

    /**
     * 删除命中：
     * 1) 窗中心进入目标；或
     * 2) 与目标重叠超过一半；或
     * 3) 窗被拖到底部时「压到删除区上方」——中心水平落在删除圆 ±1 个圆径内，
     *    且中心 y ≥ 删除圆心 y − 窗高 × 0.6。
     *
     * 第 3 条是为了让「拖到屏幕最底」一定可删：卡片 y 被限制在 `H - viewHeight`，
     * 中心最低只到 `H - viewHeight/2`，单纯中心/重叠判定在 24dp/48dp 导航栏下都
     * 够不到删除圆心。
     */
    fun hitsDelete(
        viewLeft: Int,
        viewTop: Int,
        viewWidth: Int,
        viewHeight: Int,
        target: CxOverlayBounds,
    ): Boolean {
        if (hitsTarget(viewLeft, viewTop, viewWidth, viewHeight, target)) return true
        if (overlapRatio(viewLeft, viewTop, viewWidth, viewHeight, target) >= 0.5f) return true
        val centerX = viewLeft + viewWidth / 2
        val centerY = viewTop + viewHeight / 2
        val targetCenterX = (target.left + target.right) / 2
        val targetCenterY = (target.top + target.bottom) / 2
        val horizontalTolerance = target.width.coerceAtLeast(1)
        return kotlin.math.abs(centerX - targetCenterX) <= horizontalTolerance &&
            centerY >= targetCenterY - viewHeight * 0.6f
    }

    /** 贴边小把手的横坐标（左贴 0，右贴屏宽减把手宽）。 */
    fun collapsedHandleX(side: CxOverlayDock, screenWidth: Int, handleWidth: Int): Int =
        if (side == CxOverlayDock.LEFT) 0 else (screenWidth - handleWidth).coerceAtLeast(0)

    /** dp → px 的把手宽度计算（纯逻辑便于测试）。 */
    fun handleWidthPx(density: Float, handleWidthDp: Int = 24): Int =
        (handleWidthDp * density + 0.5f).toInt()

    /** 显示条件只认权限：有 SYSTEM_ALERT_WINDOW 就显示，没有旧的 enabled 偏好门槛。 */
    fun shouldShow(hasPermission: Boolean): Boolean = hasPermission

    /** 回到前台时：只要有任务且有权限就恢复显示（拖删除只是临时隐藏）。 */
    fun shouldAutoReopen(hasTasks: Boolean, canDrawOverlays: Boolean): Boolean =
        hasTasks && canDrawOverlays

    fun widthPx(screenWidthPx: Int): Int = (screenWidthPx / 3).coerceAtLeast(1)

    fun clampX(x: Int, viewWidth: Int, screenWidth: Int): Int =
        x.coerceIn(0, (screenWidth - viewWidth).coerceAtLeast(0))

    fun clampY(y: Int, viewHeight: Int, screenHeight: Int, topInset: Int, bottomInset: Int): Int {
        val maxY = (screenHeight - bottomInset - viewHeight).coerceAtLeast(topInset)
        return y.coerceIn(topInset.coerceAtLeast(0), maxY)
    }

    /** 悬浮窗中心点是否落在删除目标内（松手判定）。 */
    fun hitsTarget(
        viewLeft: Int,
        viewTop: Int,
        viewWidth: Int,
        viewHeight: Int,
        target: CxOverlayBounds,
    ): Boolean {
        val centerX = viewLeft + viewWidth / 2
        val centerY = viewTop + viewHeight / 2
        return centerX in target.left..target.right && centerY in target.top..target.bottom
    }
}

/**
 * 悬浮窗偏好：只记录「是否已推荐过一次」。
 *
 * 显示条件只认系统权限，不再有 enabled 偏好：用户以前关过开关的旧值直接忽略，
 * 拖到底部删除也只做内存里的临时隐藏，不写任何关闭状态。
 */
class CxOverlaySettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun wasRecommended(): Boolean = prefs.getBoolean(KEY_RECOMMENDED, false)

    fun markRecommended() {
        prefs.edit().putBoolean(KEY_RECOMMENDED, true).apply()
    }

    private companion object {
        const val PREFS = "cx_overlay"
        const val KEY_RECOMMENDED = "recommended"
    }
}
