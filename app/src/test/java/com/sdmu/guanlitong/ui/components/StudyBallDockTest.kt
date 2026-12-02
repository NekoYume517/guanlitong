package com.sdmu.guanlitong.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 浮球贴边、展开、旋转/分屏后钳制的纯几何边界。 */
class StudyBallDockTest {

    @Test
    fun ordinaryEdgeContactDoesNotSnap() {
        // 宽 240 → 吸附阈值 80px；只是靠边、没有越界 1/3 时保持原位置。
        assertEquals(StudyBallSide.NONE, StudyBallDock.sideFor(32f, 240f, 1080f, 32f))
        assertEquals(StudyBallSide.NONE, StudyBallDock.sideFor(808f, 240f, 1080f, 32f))
        assertEquals(StudyBallSide.NONE, StudyBallDock.sideFor(400f, 240f, 1080f, 32f))
        assertEquals(StudyBallSide.LEFT, StudyBallDock.sideFor(-90f, 240f, 1080f, 32f))
        assertEquals(StudyBallSide.RIGHT, StudyBallDock.sideFor(930f, 240f, 1080f, 32f))
    }

    @Test
    fun releaseSnapsOnlyAfterOverhangExceedsOneThird() {
        // 宽 240，吸附阈值为 80px。
        assertEquals(StudyBallSide.LEFT, StudyBallDock.sideForRelease(-90f, 240f, 1080f))
        assertEquals(StudyBallSide.NONE, StudyBallDock.sideForRelease(-70f, 240f, 1080f))
        assertEquals(StudyBallSide.NONE, StudyBallDock.sideForRelease(900f, 240f, 1080f))
        assertEquals(StudyBallSide.RIGHT, StudyBallDock.sideForRelease(930f, 240f, 1080f))
    }

    @Test
    fun draggingMayLeaveScreenButKeepsVisibleSliver() {
        val minVisible = StudyBallDock.minVisiblePx(240f, 24f)
        assertEquals(24f, minVisible)
        // 左越界：最多露出 24px；右越界同理。
        assertEquals(-216f, StudyBallDock.clampDragX(-400f, 240f, 1080f, minVisible))
        assertEquals(1056f, StudyBallDock.clampDragX(1400f, 240f, 1080f, minVisible))
        assertEquals(500f, StudyBallDock.clampDragX(500f, 240f, 1080f, minVisible))
    }

    @Test
    fun expandedCapsuleMovesInwardFromEitherEdge() {
        assertEquals(16f, StudyBallDock.expandedX(StudyBallSide.LEFT, 240f, 1080f, 16f))
        assertEquals(824f, StudyBallDock.expandedX(StudyBallSide.RIGHT, 240f, 1080f, 16f))
        // 展开操作不能改变贴边几何本身，且两边位置不能重合。
        assertNotEquals(
            StudyBallDock.expandedX(StudyBallSide.LEFT, 240f, 1080f, 16f),
            StudyBallDock.expandedX(StudyBallSide.RIGHT, 240f, 1080f, 16f),
        )
    }

    @Test
    fun narrowContainerNeverExpandsOutsideBounds() {
        assertEquals(0f, StudyBallDock.expandedX(StudyBallSide.LEFT, 240f, 200f, 16f))
        assertEquals(0f, StudyBallDock.expandedX(StudyBallSide.RIGHT, 240f, 200f, 16f))
        assertEquals(StudyBallSide.NONE, StudyBallDock.sideFor(0f, 240f, 200f, 32f))
    }

    @Test
    fun dockedSideFollowsNewWidthAfterRotation() {
        val left = StudyBallDock.dockedX(StudyBallSide.LEFT, 240f, 1920f)
        val right = StudyBallDock.dockedX(StudyBallSide.RIGHT, 240f, 1920f)
        assertEquals(0f, left)
        assertEquals(1680f, right)
        // 左贴边仍是同一侧，右贴边按新的可用宽度重排。
        assertEquals(600f, StudyBallDock.dockedX(StudyBallSide.RIGHT, 240f, 840f))
    }

    @Test
    fun placementAndBottomBarAvoidanceClampBothAxes() {
        assertEquals(
            Pair(-80f, 0f),
            StudyBallDock.placement(-80f, -20f, 240f, 76f, 1080f, 1920f, 100f),
        )
        assertEquals(
            Pair(1056f, 1744f),
            StudyBallDock.placement(1200f, 5000f, 240f, 76f, 1080f, 1920f, 100f),
        )
        assertEquals(1772f, StudyBallDock.clampY(2000f, 48f, 1920f, 100f))
    }

    @Test
    fun collapseAndExpandKeepVerticalCenter() {
        val halfY = StudyBallDock.collapsedY(
            capsuleY = 1000f,
            capsuleHeight = 76f,
            parentHeight = 1920f,
            handleHeight = 48f,
            bottomAvoidPx = 100f,
        )
        assertEquals(1014f, halfY)
        val expandedY = StudyBallDock.clampY(
            StudyBallDock.centeredY(halfY, 48f, 76f),
            76f,
            1920f,
            100f,
        )
        assertEquals(1000f, expandedY)
        assertEquals(
            1772f,
            StudyBallDock.collapsedY(1810f, 76f, 1920f, 48f, 100f),
        )
    }

    @Test
    fun zeroAvoidanceAndShortContainerAreHarmless() {
        assertEquals(1844f, StudyBallDock.clampY(9999f, 76f, 1920f, 0f))
        assertEquals(0f, StudyBallDock.clampY(100f, 76f, 50f, 100f))
    }
}
