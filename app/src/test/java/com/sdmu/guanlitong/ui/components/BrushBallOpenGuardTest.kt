package com.sdmu.guanlitong.ui.components

import com.sdmu.guanlitong.ui.navigation.Routes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 刷课浮球打开守卫：同页判定（忽略 query 只比路径）与 800ms 防连点。 */
class BrushBallOpenGuardTest {

    @Before
    fun setUp() {
        // 同一个 object 进程内单例，逐条用例前重置，避免状态串扰。
        BrushBallOpenGuard.reset()
    }

    @Test
    fun identicalRouteIsSamePage() {
        assertTrue(BrushBallOpenGuard.isSamePage(Routes.CX_STUDY, Routes.CX_STUDY))
        assertTrue(BrushBallOpenGuard.isSamePage(Routes.ZHS_STUDY, Routes.ZHS_STUDY))
    }

    @Test
    fun onlyQueryDiffersIsStillSamePage() {
        val a = Routes.cxCourseMaterials("c1", "k1")
        val b = Routes.cxCourseMaterials("c2", "k2")
        assertTrue(BrushBallOpenGuard.isSamePage(a, b))
        // 同路径，带不带 query 都视为同一页。
        assertTrue(BrushBallOpenGuard.isSamePage(Routes.CX_COURSE_MATERIALS, a))
    }

    @Test
    fun differentRoutesAreNotSamePage() {
        assertFalse(BrushBallOpenGuard.isSamePage(Routes.CX_STUDY, Routes.ZHS_STUDY))
        assertFalse(
            BrushBallOpenGuard.isSamePage(Routes.CX_STUDY, Routes.cxCourseMaterials("c", "k")),
        )
    }

    @Test
    fun nullOrBlankIsNotSamePage() {
        assertFalse(BrushBallOpenGuard.isSamePage(null, Routes.CX_STUDY))
        assertFalse(BrushBallOpenGuard.isSamePage(Routes.CX_STUDY, null))
        assertFalse(BrushBallOpenGuard.isSamePage(null, null))
        assertFalse(BrushBallOpenGuard.isSamePage("", ""))
    }

    @Test
    fun firstOpenIsAllowed() {
        assertTrue(BrushBallOpenGuard.allow(1_000L))
    }

    @Test
    fun secondOpenWithinWindowIsRejected() {
        assertTrue(BrushBallOpenGuard.allow(1_000L))
        assertFalse(BrushBallOpenGuard.allow(1_000L + 799L))
    }

    @Test
    fun openAfterWindowIsAllowed() {
        assertTrue(BrushBallOpenGuard.allow(1_000L))
        assertFalse(BrushBallOpenGuard.allow(1_500L))
        // 距首次已满 800ms，重新放行。
        assertTrue(BrushBallOpenGuard.allow(1_800L))
    }
}
