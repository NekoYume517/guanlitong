package com.sdmu.guanlitong.service

import com.sdmu.guanlitong.data.cx.CxCourse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 多课程并发：8 槽上限、聚合百分比、单课结束不连累其它、整批收尾。 */
class CxTaskStatusBatchTest {

    @Before
    fun setUp() {
        BrushTaskRegistry.clear()
        CxTaskStatus.reset()
    }

    @After
    fun tearDown() {
        CxTaskStatus.reset()
        BrushTaskRegistry.clear()
    }

    private fun course(id: String) = CxCourse(
        courseId = id,
        clazzId = "clazz-$id",
        personId = "",
        name = "课程$id",
        teacher = "",
        coverUrl = "",
        link = "",
    )

    @Test
    fun startBatchCapsAtEightSlots() {
        CxTaskStatus.startBatch((1..10).map { course("$it") })

        val courses = CxTaskStatus.state.value.courses
        assertEquals(CxTaskStatus.MAX_SLOTS, courses.size)
        assertEquals((0 until 8).toList(), courses.map { it.slot })
        assertTrue(CxTaskStatus.state.value.running)
    }

    @Test
    fun overallPercentWeightsFinishedCourseAsFull() {
        CxTaskStatus.startBatch(listOf(course("a"), course("b")))
        CxTaskStatus.updateCourse("a") { it.copy(total = 4, currentIndex = 4) }
        CxTaskStatus.updateCourse("b") { it.copy(total = 4, currentIndex = 3) }
        // a 完成（记满 4），b 当前第 3 节（记 2），合计 6/8。
        CxTaskStatus.finishCourse("a", "完成")

        assertEquals(75, CxTaskStatus.state.value.overallPercent)
    }

    @Test
    fun finishingOneCourseKeepsOthersRunning() {
        CxTaskStatus.startBatch(listOf(course("a"), course("b")))
        CxTaskStatus.finishCourse("a", "完成")

        val state = CxTaskStatus.state.value
        val a = state.courses.first { it.courseId == "a" }
        val b = state.courses.first { it.courseId == "b" }
        assertTrue(a.finished)
        assertFalse(a.running)
        assertTrue(b.running)
        assertFalse(b.finished)
        assertTrue(state.running)

        val task = BrushTaskRegistry.tasks.value.single()
        assertTrue(task.title.contains("1/8"))
    }

    @Test
    fun finishAllStopsEverythingAndClearsRegistry() {
        CxTaskStatus.startBatch(listOf(course("a"), course("b")))
        CxTaskStatus.finishAll("批量完成")

        val state = CxTaskStatus.state.value
        assertFalse(state.running)
        assertTrue(state.courses.none { it.running })
        assertEquals("批量完成", state.message)
        assertTrue(BrushTaskRegistry.tasks.value.isEmpty())
    }
}
