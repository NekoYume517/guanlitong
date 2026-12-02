package com.sdmu.guanlitong.service

import com.sdmu.guanlitong.ui.navigation.Routes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** 刷分任务接入任务表后的导航事实：单任务直达、多任务走选择器、知到刷分路由。 */
class BrushTaskNavigationTest {

    @Before
    fun setUp() = BrushTaskRegistry.clear()

    @After
    fun tearDown() = BrushTaskRegistry.clear()

    private fun task(id: String, route: String) = BrushTaskSnapshot(
        id = id,
        source = BrushTaskSource.ZHS_EXAM,
        title = "任务 $id",
        running = true,
        startedAt = 1,
        route = route,
    )

    @Test
    fun singleRunningTaskOpensDirectly() {
        assertNull(BrushTaskRegistry.directTarget(emptyList()))
        BrushTaskRegistry.register(task("exam", BrushTaskRoutes.ZHS_EXAM))
        assertEquals("zhs.exam", BrushTaskRegistry.directTarget(BrushTaskRegistry.tasks.value)?.route)
    }

    @Test
    fun multipleTasksNeedPicker() {
        BrushTaskRegistry.register(task("exam", BrushTaskRoutes.ZHS_EXAM))
        BrushTaskRegistry.register(task("study", BrushTaskRoutes.ZHS_STUDY))
        assertNull(BrushTaskRegistry.directTarget(BrushTaskRegistry.tasks.value))
    }

    @Test
    fun zhsExamRouteAndSourceAreStable() {
        assertEquals("zhs.exam", BrushTaskRoutes.ZHS_EXAM)
        assertEquals("知到", BrushTaskSource.ZHS_EXAM.label)
        assertEquals("知到刷分", BrushOverlaySummary.sourceTitle(BrushTaskSource.ZHS_EXAM))
    }

    @Test
    fun zhsExamProgressPageRouteIsInternalAndStable() {
        assertEquals("zhs_exam_progress", Routes.ZHS_EXAM_PROGRESS)
        assertEquals(Routes.ZHS_EXAM_PROGRESS, Routes.zhsExamProgress())
        // 内部页不进深链白名单：无法从外部路由还原是预期行为。
        assertNull(Routes.decode(Routes.zhsExamProgress()))
    }
}