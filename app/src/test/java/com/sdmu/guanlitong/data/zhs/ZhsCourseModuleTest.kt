package com.sdmu.guanlitong.data.zhs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 知到课程功能页的模块列表：内容、顺序、可用状态与目标映射。 */
class ZhsCourseModuleTest {

    @Test
    fun moduleListHasExpectedOrderAndTitles() {
        assertEquals(
            listOf("chapters", "homework", "meet", "report", "qa"),
            zhsCourseModules.map { it.id },
        )
        assertEquals(
            listOf("章节刷课", "作业考试", "见面课", "成绩分析", "课程问答"),
            zhsCourseModules.map { it.title },
        )
    }

    @Test
    fun everyModuleHasDescriptionAndUniqueId() {
        assertTrue(zhsCourseModules.all { it.description.isNotBlank() })
        assertEquals(zhsCourseModules.size, zhsCourseModules.map { it.id }.toSet().size)
    }

    @Test
    fun everyModuleIsAvailableAndMapsToItsPage() {
        assertTrue(zhsCourseModules.all { it.available })
        assertEquals(ZhsCoursePage.Chapters, zhsCourseModuleTarget("chapters"))
        assertEquals(ZhsCoursePage.Homework, zhsCourseModuleTarget("homework"))
        assertEquals(ZhsCoursePage.Meet, zhsCourseModuleTarget("meet"))
        assertEquals(ZhsCoursePage.Report, zhsCourseModuleTarget("report"))
        assertEquals(ZhsCoursePage.Qa, zhsCourseModuleTarget("qa"))
    }

    @Test
    fun unknownModuleHasNoTarget() {
        assertNull(zhsCourseModuleTarget("not-a-module"))
    }
}
