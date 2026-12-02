package com.sdmu.guanlitong.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 悬浮窗纯逻辑：推荐频率、展示条件、宽度、拖动夹取与删除命中。 */
class CxOverlayPolicyTest {

    @Test
    fun recommendOnlyOnceWithoutPermission() {
        assertTrue(CxOverlayPolicy.shouldRecommend(hasPermission = false, alreadyRecommended = false))
        assertFalse(CxOverlayPolicy.shouldRecommend(hasPermission = false, alreadyRecommended = true))
        assertFalse(CxOverlayPolicy.shouldRecommend(hasPermission = true, alreadyRecommended = false))
    }

    @Test
    fun autoReopenNeedsTaskAndPermissionOnly() {
        // 拖删除只是临时隐藏：有任务 + 有权限，回前台必重开。
        assertTrue(CxOverlayPolicy.shouldAutoReopen(hasTasks = true, canDrawOverlays = true))
        assertFalse(CxOverlayPolicy.shouldAutoReopen(hasTasks = false, canDrawOverlays = true))
        assertFalse(CxOverlayPolicy.shouldAutoReopen(hasTasks = true, canDrawOverlays = false))
    }

    @Test
    fun showOnlyDependsOnPermission() {
        assertTrue(CxOverlayPolicy.shouldShow(hasPermission = true))
        assertFalse(CxOverlayPolicy.shouldShow(hasPermission = false))
    }

    @Test
    fun widthIsOneThirdOfScreen() {
        assertEquals(360, CxOverlayPolicy.widthPx(1080))
        assertEquals(240, CxOverlayPolicy.widthPx(720))
        assertEquals(1, CxOverlayPolicy.widthPx(2))
    }

    @Test
    fun xIsClampedInsideScreen() {
        assertEquals(0, CxOverlayPolicy.clampX(-20, viewWidth = 300, screenWidth = 1080))
        assertEquals(780, CxOverlayPolicy.clampX(2_000, viewWidth = 300, screenWidth = 1080))
        assertEquals(100, CxOverlayPolicy.clampX(100, viewWidth = 300, screenWidth = 1080))
        assertEquals(0, CxOverlayPolicy.clampX(50, viewWidth = 2_000, screenWidth = 1080))
    }

    @Test
    fun yKeepsStatusAndNavigationBarsClear() {
        val y = CxOverlayPolicy.clampY(
            y = 0,
            viewHeight = 120,
            screenHeight = 2_400,
            topInset = 80,
            bottomInset = 60,
        )
        assertEquals(80, y)

        val bottom = CxOverlayPolicy.clampY(
            y = 3_000,
            viewHeight = 120,
            screenHeight = 2_400,
            topInset = 80,
            bottomInset = 60,
        )
        assertEquals(2_220, bottom)
    }

    @Test
    fun edgeDockUsesOverhangRuleNotProximity() {
        // 普通靠边（未越界 1/3）不吸附；只有越界超过 120px 才吸附。
        assertEquals(
            CxOverlayDock.NONE,
            CxOverlayPolicy.edgeDockFor(x = 10, viewWidth = 360, screenWidth = 1080, thresholdPx = 24),
        )
        assertEquals(
            CxOverlayDock.NONE,
            CxOverlayPolicy.edgeDockFor(x = 720, viewWidth = 360, screenWidth = 1080, thresholdPx = 24),
        )
        assertEquals(
            CxOverlayDock.LEFT,
            CxOverlayPolicy.edgeDockFor(x = -130, viewWidth = 360, screenWidth = 1080, thresholdPx = 24),
        )
        assertEquals(
            CxOverlayDock.RIGHT,
            CxOverlayPolicy.edgeDockFor(x = 850, viewWidth = 360, screenWidth = 1080, thresholdPx = 24),
        )
    }

    @Test
    fun overlayReleaseSnapsOnlyBeyondOneThirdWidth() {
        // 宽 360，阈值 120px。
        assertEquals(
            CxOverlayDock.LEFT,
            CxOverlayPolicy.dockSideForRelease(x = -130, viewWidth = 360, screenWidth = 1080),
        )
        assertEquals(
            CxOverlayDock.NONE,
            CxOverlayPolicy.dockSideForRelease(x = -100, viewWidth = 360, screenWidth = 1080),
        )
        assertEquals(
            CxOverlayDock.NONE,
            CxOverlayPolicy.dockSideForRelease(x = 820, viewWidth = 360, screenWidth = 1080),
        )
        assertEquals(
            CxOverlayDock.RIGHT,
            CxOverlayPolicy.dockSideForRelease(x = 850, viewWidth = 360, screenWidth = 1080),
        )
    }

    @Test
    fun overlayDragClampKeepsVisibleSliver() {
        assertEquals(
            -336,
            CxOverlayPolicy.dragClampX(-500, viewWidth = 360, screenWidth = 1080, minVisiblePx = 24),
        )
        assertEquals(
            1056,
            CxOverlayPolicy.dragClampX(1400, viewWidth = 360, screenWidth = 1080, minVisiblePx = 24),
        )
        assertEquals(
            400,
            CxOverlayPolicy.dragClampX(400, viewWidth = 360, screenWidth = 1080, minVisiblePx = 24),
        )
    }

    @Test
    fun deleteHitUsesCenterOrOverlap() {
        val target = CxOverlayBounds(left = 400, top = 1_000, right = 500, bottom = 1_100)
        assertTrue(CxOverlayPolicy.hitsDelete(430, 1_030, 60, 60, target))
        // 中心不在目标内但重叠超过一半。
        assertTrue(CxOverlayPolicy.hitsDelete(360, 1_020, 80, 80, target))
        assertFalse(CxOverlayPolicy.hitsDelete(0, 0, 60, 60, target))
        assertTrue(CxOverlayPolicy.overlapRatio(430, 1_030, 100, 100, target) > 0f)
    }

    /**
     * 极限位置：卡片被拖到允许的最低 y（H - viewHeight），水平居中；
     * 24dp / 48dp 两种导航栏下松手都必须判定为删除命中。
     */
    @Test
    fun bottomDragAlwaysHitsDeleteForBothNavInsets() {
        val screenH = 1920
        val screenW = 1080
        val viewW = 360
        val viewH = 216
        val targetSize = 192
        val maxY = screenH - viewH
        val left = (screenW - viewW) / 2

        for (bottomInset in listOf(72, 144)) { // 24dp / 48dp @3x
            val targetY = screenH - bottomInset - targetSize - 48 // 16dp 间距
            val target = CxOverlayBounds(
                left = (screenW - targetSize) / 2,
                top = targetY,
                right = (screenW + targetSize) / 2,
                bottom = targetY + targetSize,
            )
            assertTrue(
                "inset=$bottomInset should hit delete at bottom drag",
                CxOverlayPolicy.hitsDelete(left, maxY, viewW, viewH, target),
            )
        }
    }

    @Test
    fun collapsedCardSlidesOutLeavingVisibleEdge() {
        assertEquals(
            -348,
            CxOverlayPolicy.collapsedCardX(CxOverlayDock.LEFT, viewWidth = 360, screenWidth = 1080, visibleEdgePx = 12),
        )
        assertEquals(
            1068,
            CxOverlayPolicy.collapsedCardX(CxOverlayDock.RIGHT, viewWidth = 360, screenWidth = 1080, visibleEdgePx = 12),
        )
        assertEquals(
            0,
            CxOverlayPolicy.collapsedHandleX(CxOverlayDock.LEFT, screenWidth = 1080, handleWidth = 24),
        )
        assertEquals(
            1056,
            CxOverlayPolicy.collapsedHandleX(CxOverlayDock.RIGHT, screenWidth = 1080, handleWidth = 24),
        )
    }

    @Test
    fun handleWidthScalesWithDensity() {
        assertEquals(72, CxOverlayPolicy.handleWidthPx(density = 3f))
        assertEquals(48, CxOverlayPolicy.handleWidthPx(density = 2f))
    }

    @Test
    fun deleteTargetUsesViewCenter() {
        val target = CxOverlayBounds(left = 400, top = 2_000, right = 600, bottom = 2_200)
        assertTrue(CxOverlayPolicy.hitsTarget(450, 2_050, 200, 120, target))
        assertFalse(CxOverlayPolicy.hitsTarget(0, 0, 200, 120, target))
        assertFalse(CxOverlayPolicy.hitsTarget(450, 1_500, 200, 120, target))
    }
}
