package com.sdmu.guanlitong.data.dpxt

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** 督评协议解析、组装与评分的纯逻辑单测；全部用假 JSON，不连任何网络。 */
class DpxtProtocolTest {

    // ── 解析 ──────────────────────────────────────

    @Test fun tasksParseWithMissingAndNullFields() {
        val raw = """
            {"items":[
              {"taskid":"T1","taskname":"2026-2027-1 评教","count":12,"wpcount":3},
              {"taskid":"T2","taskname":null,"count":"5","wpcount":null},
              {"taskname":"缺 taskid","count":1,"wpcount":0}
            ]}
        """.trimIndent()
        val tasks = DpxtParsing.parseTasks(raw)
        assertEquals(3, tasks.size)
        assertEquals(DpxtTask("T1", "2026-2027-1 评教", 12, 3), tasks[0])
        assertEquals(DpxtTask("T2", "", 5, 0), tasks[1])
        assertEquals("", tasks[2].taskId)
    }

    @Test fun tasksHandleBadJsonOrMissingItems() {
        assertTrue(DpxtParsing.parseTasks("not json").isEmpty())
        assertTrue(DpxtParsing.parseTasks("{}").isEmpty())
        assertTrue(DpxtParsing.parseTasks("""{"items":[]}""").isEmpty())
    }

    @Test fun coursesMapFieldsAndRatedState() {
        val raw = """
            {"items":[
              {"xspjid":"X1","pjsjid":"P1","kcmc":"高等数学","jsmc":"张老师",
               "kkdwid":"K1","dwid":"D1","zpf":100},
              {"xspjid":"X2","pjsjid":"P2","kcmc":"大学英语","jsmc":null,
               "kkdwid":null,"dwid":"D2","zpf":0},
              {"xspjid":"X3","pjsjid":"P3","kcmc":"没有分数","jsmc":"李老师",
               "kkdwid":"K3","dwid":"D3","zpf":null},
              {"xspjid":"","pjsjid":"P4","kcmc":"缺课程 ID","jsmc":"王老师"}
            ]}
        """.trimIndent()
        val courses = DpxtParsing.parseCourses(raw)
        assertEquals(3, courses.size)

        assertEquals("高等数学", courses[0].name)
        assertEquals("张老师", courses[0].teacher)
        assertEquals("K1", courses[0].kkdwId)
        assertEquals("D1", courses[0].dwId)
        assertEquals(100, courses[0].totalScore)
        assertTrue(courses[0].rated)
        assertFalse(courses[1].rated)
        assertFalse(courses[2].rated)
        assertNull(courses[2].totalScore)
        assertEquals("", courses[1].teacher)
        assertEquals("", courses[1].kkdwId)
    }

    @Test fun targetIdsOnlyKeepEvalTypeOne() {
        val raw = """
            {"list":[
              {"zbid":"Z1","evaltype":1,"name":"项一"},
              {"zbid":"Z2","evaltype":0,"name":"分组"},
              {"zbid":"Z3","evaltype":"1","name":"项三"},
              {"zbid":"","evaltype":1,"name":"缺 id"},
              {"zbid":"Z4","name":"缺类型"}
            ]}
        """.trimIndent()
        assertEquals(listOf("Z1", "Z3"), DpxtParsing.parseTargetIds(raw))
        assertTrue(DpxtParsing.parseTargetIds("{}").isEmpty())
    }

    @Test fun userAndLibIdParse() {
        val user = DpxtParsing.parseUser("""{"userNameZh":"张三","departmentId":"D01"}""")
        assertEquals(DpxtUser("张三", "D01"), user)
        assertNull(DpxtParsing.parseUser("{}"))
        assertNull(DpxtParsing.parseUser("boom"))
        assertEquals("LIB9", DpxtParsing.parseLibId("""[{"id":"LIB9"}]"""))
        assertEquals("", DpxtParsing.parseLibId("[]"))
        assertEquals("", DpxtParsing.parseLibId("{}"))
    }

    // ── 组装 saveJdp ──────────────────────────────

    private val sampleCourse = DpxtCourse(
        xspjId = "X1",
        pjsjId = "P1",
        name = "高等数学",
        teacher = "张老师",
        kkdwId = "K1",
        dwId = "D1",
        totalScore = null,
    )

    @Test fun savePayloadCarriesScoresAndCourseIds() {
        val scores = List(10) { 5 }.toMutableList().also { it[2] = 4 }
        val payload = DpxtParsing.buildSavePayload(
            course = sampleCourse,
            zbidList = List(10) { "Z${it + 1}" },
            scores = scores,
            semester = "2026-2027-1",
            libId = "LIB9",
        )
        val resultList = payload.getJSONArray("resultList")
        assertEquals(10, resultList.length())
        val third = resultList.getJSONObject(2)
        assertEquals("X1", third.getString("taskid"))
        assertEquals("Z3", third.getString("zbid"))
        assertEquals("4", third.getString("dfdj"))
        assertEquals(8, third.getInt("score"))
        assertEquals("2026-2027-1", third.getString("xnxqid"))
        assertEquals(DpxtConst.LIB_TASK_ID, third.getString("rwid"))
        assertEquals("K1", third.getString("kkdwid"))
        assertEquals("D1", third.getString("dwid"))
        assertEquals("LIB9", third.getString("libid"))
        assertEquals("P1", third.getString("pjsjid"))
        assertEquals(1, third.getInt("evaltype"))
        assertEquals("1", third.getString("cpztcode"))
        assertEquals(0, third.getInt("issubmit"))

        val task = payload.getJSONObject("task")
        assertEquals("X1", task.getString("id"))
        assertEquals(98, task.getInt("zpf"))
        assertEquals("0", task.getString("issave"))
        assertEquals(30, task.getInt("pjsc"))
        assertEquals("LIB9", task.getString("libid"))
    }

    @Test fun savePayloadPadsMissingScoresWithFullMarks() {
        val payload = DpxtParsing.buildSavePayload(
            course = sampleCourse,
            zbidList = listOf("Z1", "Z2", "Z3"),
            scores = listOf(1),
            semester = "s",
            libId = "",
        )
        val list = payload.getJSONArray("resultList")
        assertEquals("1", list.getJSONObject(0).getString("dfdj"))
        assertEquals("5", list.getJSONObject(1).getString("dfdj"))
        assertEquals("5", list.getJSONObject(2).getString("dfdj"))
        assertEquals(22, payload.getJSONObject("task").getInt("zpf"))
    }

    // ── 评分 ──────────────────────────────────────

    @Test fun fullScoreIsHundred() {
        val scores = DpxtScoring.full()
        assertEquals(10, scores.size)
        assertTrue(scores.all { it == 5 })
        assertEquals(100, DpxtScoring.total(scores))
    }

    @Test fun oneFourHasExactlyOneItemAtFour() {
        repeat(20) { seed ->
            val scores = DpxtScoring.oneFour(Random(seed))
            assertEquals(10, scores.size)
            assertEquals(1, scores.count { it == 4 })
            assertEquals(9, scores.count { it == 5 })
            assertEquals(98, DpxtScoring.total(scores))
        }
    }

    @Test fun customTotalNeverExceedsTargetAndKeepsItemsInRange() {
        for (target in 0..100) {
            val scores = DpxtScoring.forTotal(target, Random(target))
            assertEquals(10, scores.size)
            assertTrue(scores.all { it in 1..5 })
            val total = DpxtScoring.total(scores)
            // 每项最低 1 分，全 1 分时总分 20 是下限。
            if (target <= 20) {
                assertEquals("target=$target", 20, total)
            } else {
                assertTrue("target=$target total=$total", total <= target)
                // 每次减 2，目标为奇数时最多比目标差 1。
                assertTrue("target=$target total=$total", total >= target - 1)
            }
        }
    }

    @Test fun customTotalClampsOutOfRange() {
        assertEquals(100, DpxtScoring.total(DpxtScoring.forTotal(999, Random(1))))
        assertEquals(20, DpxtScoring.total(DpxtScoring.forTotal(-5, Random(1))))
    }

    // ── 学期 ──────────────────────────────────────

    @Test fun currentSemesterFollowsAugustBoundary() {
        assertEquals("2026-2027-1", DpxtSemester.current(LocalDate.of(2026, 12, 17)))
        assertEquals("2026-2027-1", DpxtSemester.current(LocalDate.of(2026, 8, 1)))
        assertEquals("2026-2027-1", DpxtSemester.current(LocalDate.of(2027, 1, 15)))
        assertEquals("2026-2027-2", DpxtSemester.current(LocalDate.of(2027, 2, 1)))
        assertEquals("2026-2027-2", DpxtSemester.current(LocalDate.of(2027, 7, 31)))
    }

    @Test fun semesterLabelAndPrevious() {
        assertEquals("2026-2027学年 第一学期", DpxtSemester.label("2026-2027-1"))
        assertEquals("2026-2027学年 第二学期", DpxtSemester.label("2026-2027-2"))
        assertEquals("奇怪的学期", DpxtSemester.label("奇怪的学期"))
        assertEquals("2025-2026-2", DpxtSemester.previous("2026-2027-1"))
        assertEquals("2026-2027-1", DpxtSemester.previous("2026-2027-2"))
        // 无法识别的代码原样返回，不猜一个学期出来。
        assertEquals("x", DpxtSemester.previous("x"))
    }

    @Test fun semesterOptionsStartAtSelectedAndGoBackwards() {
        val options = DpxtSemester.options("2026-2027-1", count = 3)
        assertEquals(
            listOf("2026-2027-1", "2025-2026-2", "2025-2026-1"),
            options.map { it.first },
        )
        assertEquals("2026-2027学年 第一学期", options.first().second)
        assertEquals("请选择学期", DpxtSemester.display(""))
    }

    @Test fun nextSemesterFlipsTermThenAdvancesYear() {
        assertEquals("2026-2027-2", DpxtSemester.next("2026-2027-1"))
        assertEquals("2027-2028-1", DpxtSemester.next("2026-2027-2"))
        // 无法识别的代码原样返回。
        assertEquals("x", DpxtSemester.next("x"))
    }

    @Test fun optionsAroundIncludesOneFutureAndPastSemesters() {
        val codes = DpxtSemester.optionsAround("2026-2027-1", before = 3, after = 1)
            .map { it.first }
        assertEquals(
            listOf("2026-2027-2", "2026-2027-1", "2025-2026-2", "2025-2026-1", "2024-2025-2"),
            codes,
        )
        // 显示名来自统一格式化。
        assertEquals(
            "2026-2027学年 第二学期",
            DpxtSemester.optionsAround("2026-2027-1", before = 0, after = 1).first().second,
        )
    }

    @Test fun payloadJsonIsSerializable() {
        // 确保组装出的 JSON 可以直接 toString 再解析（发送前的最后一步）。
        val payload = DpxtParsing.buildSavePayload(
            sampleCourse,
            List(10) { "Z$it" },
            DpxtScoring.full(),
            "2026-2027-1",
            "LIB",
        )
        val roundTrip = JSONObject(payload.toString())
        assertNotNull(roundTrip.optJSONArray("resultList"))
    }

    @Test fun coursePaginationStopsAtShortPage() {
        assertTrue(DpxtParsing.hasMoreCourses(50, 50))
        assertTrue(DpxtParsing.hasMoreCourses(51, 50))
        assertFalse(DpxtParsing.hasMoreCourses(49, 50))
        assertFalse(DpxtParsing.hasMoreCourses(0, 50))
        assertFalse(DpxtParsing.hasMoreCourses(10, 0))
    }
}
