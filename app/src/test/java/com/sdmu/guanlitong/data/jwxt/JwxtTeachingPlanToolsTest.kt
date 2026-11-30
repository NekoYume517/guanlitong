package com.sdmu.guanlitong.data.jwxt

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 教学计划页的纯逻辑：从个人信息定位我的专业、按学期与关键词筛课程。 */
class JwxtTeachingPlanToolsTest {

    private fun profile(code: String = "", major: String = "", grade: String = ""): StudentProfile {
        val fields = buildList {
            if (code.isNotBlank()) add(ProfileField("专业代码", code))
            if (major.isNotBlank()) add(ProfileField("专业", major))
            if (grade.isNotBlank()) add(ProfileField("年级", grade))
        }
        return StudentProfile(listOf(ProfileGroup("院系专业", fields)))
    }

    private fun plan(
        id: String,
        major: String,
        code: String = "",
        grade: String = "",
        courseCount: String = "",
        category: String = "",
    ) = TeachingPlanItem(
        id = id, major = major, majorNo = code, grade = grade,
        years = "", courseCount = courseCount, category = category,
    )

    @Test fun majorFieldsAreReadFromTheProfile() {
        val major = JwxtTeachingPlanTools.majorFrom(profile("120102", "信息管理与信息系统", "2024"))
        assertEquals("120102", major.code)
        assertEquals("信息管理与信息系统", major.name)
        assertEquals("2024", major.grade)
    }

    @Test fun majorNameIgnoresDirectionFields() {
        val profile = StudentProfile(
            listOf(
                ProfileGroup(
                    "院系专业",
                    listOf(
                        ProfileField("专业方向", "信息系统"),
                        ProfileField("专业", "信息管理与信息系统"),
                        ProfileField("年级", "2024"),
                    ),
                ),
            ),
        )
        assertEquals("信息管理与信息系统", JwxtTeachingPlanTools.majorFrom(profile).name)
    }

    @Test fun exactMajorCodeWins() {
        val plans = listOf(
            plan("A", "别的专业", code = "999"),
            plan("B", "信息管理与信息系统", code = "120102"),
        )
        assertEquals("B", JwxtTeachingPlanTools.findOwnPlan(plans, profile("120102", "别的专业", "2024"))?.id)
    }

    @Test fun nameAndGradeMatchBeforeLooseMatching() {
        val plans = listOf(
            plan("A", "信息管理与信息系统", grade = "2023"),
            plan("B", "信息管理与信息系统", grade = "2024"),
        )
        assertEquals("B", JwxtTeachingPlanTools.findOwnPlan(plans, profile(major = "信息管理与信息系统", grade = "2024"))?.id)
    }

    @Test fun bracketsAndSpacesAreIgnoredWhenComparingNames() {
        val plans = listOf(plan("A", "信息管理与信息系统（本科）"))
        assertEquals(
            "A",
            JwxtTeachingPlanTools.findOwnPlan(plans, profile(major = "信息管理与 信息系统"))?.id,
        )
    }

    @Test fun containedNameStillMatches() {
        val plans = listOf(plan("A", "信息管理与信息系统（中外合作）"))
        assertEquals(
            "A",
            JwxtTeachingPlanTools.findOwnPlan(plans, profile(major = "信息管理与信息系统"))?.id,
        )
    }

    @Test fun severalCandidatesPreferTheSameGrade() {
        val plans = listOf(
            plan("A", "计算机科学与技术", grade = "2023"),
            plan("B", "计算机科学与技术", grade = "2024"),
        )
        assertEquals("B", JwxtTeachingPlanTools.findOwnPlan(plans, profile(major = "计算机科学与技术", grade = "2024"))?.id)
        // 年级对不上时取第一个候选，不返回空。
        assertEquals("A", JwxtTeachingPlanTools.findOwnPlan(plans, profile(major = "计算机科学与技术"))?.id)
    }

    @Test fun noMatchOrNoPlansReturnsNull() {
        val plans = listOf(plan("A", "英语"))
        assertNull(JwxtTeachingPlanTools.findOwnPlan(plans, profile(major = "数学")))
        assertNull(JwxtTeachingPlanTools.findOwnPlan(emptyList(), profile(major = "英语")))
        assertNull(JwxtTeachingPlanTools.findOwnPlan(plans, profile()))
    }

    @Test fun planSearchMatchesNameCodeGradeCountAndCategory() {
        val plan = plan("A", "信息管理与信息系统", code = "120102", grade = "2024", courseCount = "58", category = "本科")
        assertTrue(JwxtTeachingPlanTools.matchesPlanQuery(plan, "信息"))
        assertTrue(JwxtTeachingPlanTools.matchesPlanQuery(plan, "120102"))
        assertTrue(JwxtTeachingPlanTools.matchesPlanQuery(plan, "2024"))
        assertTrue(JwxtTeachingPlanTools.matchesPlanQuery(plan, "58"))
        assertTrue(JwxtTeachingPlanTools.matchesPlanQuery(plan, "本科"))
        assertTrue(JwxtTeachingPlanTools.matchesPlanQuery(plan, "  "))
        assertEquals(false, JwxtTeachingPlanTools.matchesPlanQuery(plan, "英语"))
    }

    private fun course(
        name: String,
        code: String = "",
        department: String = "",
        year: String,
        term: String,
    ) = TeachingPlanCourse(
        code = code, name = name, credit = "3", nature = "", category = "",
        department = department, year = year, term = term, extras = emptyList(),
    )

    @Test fun coursesAreFilteredBySemesterKey() {
        val courses = listOf(
            course("高等数学", year = "2014", term = "1"),
            course("大学英语", year = "2014", term = "2"),
            course("毕业设计", year = "2015", term = "1"),
        )
        assertEquals(3, JwxtTeachingPlanTools.coursesInSemester(courses, "").size)
        assertEquals(
            listOf("高等数学"),
            JwxtTeachingPlanTools.coursesInSemester(courses, JwxtSemesters.key("2014", "1")).map { it.name },
        )
        assertEquals(
            listOf("大学英语"),
            JwxtTeachingPlanTools.coursesInSemester(courses, JwxtSemesters.key("2014", "2")).map { it.name },
        )
    }

    @Test fun courseSearchMatchesNameCodeAndDepartment() {
        val course = course("数据库原理", code = "C001", department = "管理学院", year = "2014", term = "1")
        assertTrue(JwxtTeachingPlanTools.matchesCourseQuery(course, "数据库"))
        assertTrue(JwxtTeachingPlanTools.matchesCourseQuery(course, "c001"))
        assertTrue(JwxtTeachingPlanTools.matchesCourseQuery(course, "管理"))
        assertTrue(JwxtTeachingPlanTools.matchesCourseQuery(course, ""))
        assertEquals(false, JwxtTeachingPlanTools.matchesCourseQuery(course, "英语"))
    }

    // ── 全量分页扫描 ────────────────────────────────

    private fun fullPage(prefix: String) = (1..JwxtTeachingPlanTools.PLAN_PAGE_SIZE).map {
        plan("$prefix-$it", "专业$it")
    }

    @Test fun scansSecondPageSoMyMajorCanBeFound() = runBlocking {
        val page1 = fullPage("P1")
        val page2 = listOf(plan("TARGET", "信息管理与信息系统", grade = "2024"))
        var calls = 0
        val scan = JwxtTeachingPlanTools.scanAllPlans { page ->
            calls++
            when (page) {
                1 -> page1
                2 -> page2
                else -> emptyList()
            }
        }
        assertTrue(scan.complete)
        assertEquals(JwxtTeachingPlanTools.PLAN_PAGE_SIZE + 1, scan.plans.size)
        assertEquals(2, calls)
        // 目标在第二页：全量扫描后仍能定位到。
        assertEquals(
            "TARGET",
            JwxtTeachingPlanTools.findOwnPlan(
                scan.plans,
                profile(major = "信息管理与信息系统", grade = "2024"),
            )?.id,
        )
    }

    @Test fun repeatedPageWithoutNewIdsStopsAndIsIncomplete() = runBlocking {
        val page = fullPage("D")
        var calls = 0
        val scan = JwxtTeachingPlanTools.scanAllPlans {
            calls++
            page
        }
        // 第二页全是重复 id：按 id 去重后没有增长，停止并标记未扫完。
        assertEquals(JwxtTeachingPlanTools.PLAN_PAGE_SIZE, scan.plans.size)
        assertEquals(2, calls)
        assertEquals(false, scan.complete)
    }

    @Test fun pageCapIsBoundedAndReportedIncomplete() = runBlocking {
        var calls = 0
        val scan = JwxtTeachingPlanTools.scanAllPlans { page ->
            calls++
            (1..JwxtTeachingPlanTools.PLAN_PAGE_SIZE).map { plan("C$page-$it", "专业$it") }
        }
        assertEquals(JwxtTeachingPlanTools.MAX_PLAN_PAGES, calls)
        assertEquals(
            JwxtTeachingPlanTools.MAX_PLAN_PAGES * JwxtTeachingPlanTools.PLAN_PAGE_SIZE,
            scan.plans.size,
        )
        assertEquals(false, scan.complete)
    }

    @Test fun shortPageCompletesTheScanAndDuplicatesAreDropped() = runBlocking {
        val scan = JwxtTeachingPlanTools.scanAllPlans { page ->
            when (page) {
                1 -> fullPage("P")
                2 -> listOf(plan("P-1", "重复"), plan("P-101", "新计划"))
                else -> emptyList()
            }
        }
        assertTrue(scan.complete)
        assertEquals(JwxtTeachingPlanTools.PLAN_PAGE_SIZE + 1, scan.plans.size)
    }

    @Test fun emptyFirstPageIsComplete() = runBlocking {
        val scan = JwxtTeachingPlanTools.scanAllPlans { emptyList() }
        assertTrue(scan.complete)
        assertTrue(scan.plans.isEmpty())
    }
}
