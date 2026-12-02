package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 作业任务点取题 URL：参数齐全、去掉 work- 前缀、值做 URL 编码。 */
class CxWorkTaskUrlTest {

    private val course = CxStudyCourse(
        courseId = "2449",
        clazzId = "1523",
        personId = "p1",
        name = "课程",
        cpi = "4863",
        enc = "courseEnc",
    )

    private fun card(jobid: String = "work-9901") = CxTaskCard(
        chapterId = "ch1",
        jobid = jobid,
        objectId = "",
        mid = "",
        type = "workid",
        name = "作业",
        isPassed = false,
        duration = 0,
        attDuration = null,
        attDurationEnc = "",
        begins = 0,
        ends = 0,
        otherInfo = "",
        reportUrl = "",
        enc = "encA",
        ktoken = "kt",
        knowledgeid = "k-1",
    )

    @Test
    fun buildsWorkApiUrlWithAllRequiredParams() {
        val url = CxWorkTaskUrl.build(course, card())
        assertTrue(url.startsWith("https://mooc1.chaoxing.com/mooc-ans/api/work?"))
        assertTrue(url.contains("workId=9901"))
        assertTrue(url.contains("jobid=work-9901"))
        assertTrue(url.contains("knowledgeid=k-1"))
        assertTrue(url.contains("ktoken=kt"))
        assertTrue(url.contains("cpi=4863"))
        assertTrue(url.contains("clazzId=1523"))
        assertTrue(url.contains("courseid=2449"))
        assertTrue(url.contains("enc=encA"))
        assertFalse(url.contains("workId=work-"))
    }

    @Test
    fun workTaskHelperMatchesBothTypeNames() {
        assertTrue(card().isWorkTask)
        assertTrue(card().copy(type = "work").isWorkTask)
        assertFalse(card().copy(type = "video").isWorkTask)
    }

    @Test
    fun pendingStudyTasksHonorsIncludeWork() {
        val cards = listOf(card(), card("v1").copy(type = "video", jobid = "v1"))
        assertEquals(1, cards.pendingStudyTasks(includeWork = false).size)
        assertEquals(2, cards.pendingStudyTasks(includeWork = true).size)
    }
}
