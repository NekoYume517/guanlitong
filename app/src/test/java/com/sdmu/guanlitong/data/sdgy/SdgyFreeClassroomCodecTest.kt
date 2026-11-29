package com.sdmu.guanlitong.data.sdgy

import com.sdmu.guanlitong.ui.sdgy.TimetableCourseSlot
import com.sdmu.guanlitong.ui.sdgy.timetableCoursePositions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 只验证虚构匿名响应中的服务端字段透传，不计算或模拟“今天”。 */
class SdgyFreeClassroomCodecTest {
    private val context = SdgyFreeClassroomCodec.parseContext("""
        <html><input id="userID" value="demo-user">
        <input id="userType" value="1"><input id="c_session_key" value="demo-session">
        <input id="schoolCode" value="demo-school"><input id="selectedDate" value="2030-12-29">
        <input id="startingDate" value="2030-08-24"><input id="endingDate" value="2031-01-15">
        <input id="weekNum" value="19"><input id="dayOfWeek" value="7"><input id="firstDayOfWeek" value="1">
        <input id="maxLesson" value="12"><input id="lessons" value="5,6">
        <input id="campusValue" value=""><input id="smallTerm" value="">
        <input id="building" value=""><input id="buildingList" value="[&quot;示例教学楼&quot;]">
        <input id="campusList" value="[]"></html>
    """.trimIndent())

    @Test fun readsDateAndWeekFromServerPage() {
        assertEquals("demo-user", context.userId)
        assertEquals(LocalDate.of(2030, 12, 29), context.selectedDate)
        assertEquals(LocalDate.of(2030, 8, 24), context.termStart)
        assertEquals(19, context.weekNum)
        assertEquals(7, context.dayOfWeek)
        assertEquals(1, context.firstDayOfWeek)
        assertEquals(setOf(5, 6), context.lessons)
        assertEquals(12, context.maxLesson)
        assertEquals(listOf("示例教学楼"), context.buildings)
    }

    @Test fun inputAttributeOrderDoesNotMatter() {
        val page = """
            <input type="hidden" value="demo-user" id="userID" />
            <input id="userType" value="1"><input value="demo-session" id="c_session_key">
            <input id="schoolCode" value="demo-school"><input value="2030-12-29" id="selectedDate">
            <input id="startingDate" value="2030-08-24"><input id="endingDate" value="2031-01-15">
            <input value="19" id="weekNum"><input id="dayOfWeek" value="7"><input id="firstDayOfWeek" value="1">
            <input id="maxLesson" value="12"><input id="lessons" value="1,2">
        """.trimIndent()
        assertEquals("demo-user", SdgyFreeClassroomCodec.parseContext(page).userId)
        assertEquals(19, SdgyFreeClassroomCodec.parseContext(page).weekNum)
    }

    @Test fun requestUsesVerifiedFieldsWithoutCalendarGuessing() {
        val query = SdgyFreeClassroomQuery(
            context.selectedDate, setOf(6, 5), building = "示例教学楼", keyword = " A101 ",
        )
        val form = SdgyFreeClassroomCodec.requestForm(context, query, page = 2)
        assertEquals("19", form["weekNum"])
        assertEquals("7", form["dayOfWeek"])
        assertEquals("5,6", form["lessons"])
        assertEquals("2", form["pageNum"])
        assertEquals("10", form["pageSize"])
        assertEquals("A101", form["keyword"])
        assertEquals("示例教学楼", form["building"])
        assertEquals("demo-session", form["c_session_key"])
        assertEquals("", form["campusValue"])
    }

    @Test fun changedServerDateAndWeekPassThroughDirectly() {
        val changed = context.copy(selectedDate = LocalDate.of(2030, 9, 7), weekNum = 2, dayOfWeek = 1)
        val form = SdgyFreeClassroomCodec.requestForm(changed,
            SdgyFreeClassroomQuery(changed.selectedDate, setOf(1)), 1)
        assertEquals("2", form["weekNum"])
        assertEquals("1", form["dayOfWeek"])
        val back = SdgyFreeClassroomCodec.backIndexQuery(context, changed.selectedDate, setOf(2, 1), "", "demo-token")
        assertEquals("2030-09-07", back["selectedDate"])
        assertEquals("1,2", back["lessons"])
        assertEquals(40, back["t"]?.length)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDateOutsideServerTerm() {
        SdgyFreeClassroomCodec.requestForm(context,
            SdgyFreeClassroomQuery(LocalDate.of(2030, 8, 23), setOf(1)), 1)
    }

    @Test fun parsesOnlyVerifiedResultFieldsAndPagination() {
        val rooms = SdgyFreeClassroomCodec.parseRooms("""
            {"code":"0","msg":"ok","result":[{"SKDD":"示例A101","YN":"是"},{"SKDD":"示例A102","YN":"是"}]}
        """.trimIndent())
        assertEquals(listOf("示例A101", "示例A102"), rooms)
        assertFalse(SdgyFreeClassroomCodec.hasMoreRooms(rooms.size, 10))
    }

    @Test fun parsesFullPageAndBuildings() {
        val raw = (1..10).joinToString(",") { """{"SKDD":"示例$it","YN":"是"}""" }
        assertTrue(SdgyFreeClassroomCodec.parseRooms("""{"code":0,"result":[$raw]}""").size == 10)
        assertTrue(SdgyFreeClassroomCodec.hasMoreRooms(10, 10))
        val duplicateRaw = """{"code":0,"result":[{"SKDD":"示例A","YN":"是"},{"SKDD":"示例A","YN":"是"}]}"""
        assertEquals(1, SdgyFreeClassroomCodec.parseRooms(duplicateRaw).size)
        assertTrue(SdgyFreeClassroomCodec.hasMoreRooms(2, 2))
        assertEquals(listOf("示例东楼", "示例西楼"),
            SdgyFreeClassroomCodec.parseBuildings("""{"code":"0","data":["示例东楼","示例西楼"]}"""))
    }

    @Test
    fun acceptsIdentityFieldsBlankedByWebSession() {
        val context = SdgyFreeClassroomCodec.parseContext("""
            <input id="userID" value=""><input id="userType" value="">
            <input id="c_session_key" value=""><input id="schoolCode" value="">
            <input id="selectedDate" value="2030-12-29"><input id="startingDate" value="2030-08-24">
            <input id="endingDate" value="2031-01-15"><input id="weekNum" value="19">
            <input id="dayOfWeek" value="7"><input id="firstDayOfWeek" value="1">
            <input id="maxLesson" value="12"><input id="lessons" value="5,6">
            <input id="campusValue" value=""><input id="smallTerm" value="">
            <input id="building" value=""><input id="buildingList" value="[]">
            <input id="campusList" value="[]">
        """.trimIndent())
        assertEquals("", context.userId)
        assertEquals("", context.sessionKey)
        assertEquals(19, context.weekNum)
        assertEquals(7, context.dayOfWeek)
        assertEquals("2030-12-29", SdgyFreeClassroomCodec.backIndexQuery(context,
            LocalDate.of(2030, 12, 29), setOf(5, 6), "", "token")["selectedDate"])
        val form = SdgyFreeClassroomCodec.requestForm(context,
            SdgyFreeClassroomQuery(LocalDate.of(2030, 12, 29), setOf(5, 6)), 1, 10)
        assertEquals("19", form["weekNum"])
        assertEquals("7", form["dayOfWeek"])
    }

    @Test fun parsesClassroomScheduleUsingOfficialWeekOrderAndSpan() {
        val schedule = SdgyFreeClassroomCodec.parseSchedule("""
            <div id="classroomSchedulesJson">{"xq1":[],"xq2":[{"ksjc":"3","jsjc":"4","KCMC":"示例课程","SKLS":"示例教师","SKDD":"示例教室"}],"xq3":[],"xq4":[],"xq5":[],"xq6":[],"xq7":[]}</div>
            <div id="classtimeListJson">[{"DJJ":3,"SKSJ":"10:10"},{"DJJ":4,"SKSJ":"11:00"}]</div>
        """.trimIndent(), context, "示例教室")
        assertEquals(listOf("2030-12-23", "2030-12-29"), schedule.dates.map { it.toString() }.let { listOf(it.first(), it.last()) })
        assertEquals(1, schedule.courses.size)
        assertEquals(2, schedule.courses.single().day)
        assertEquals(3..4, schedule.courses.single().start..schedule.courses.single().end)
        assertEquals("示例教师", schedule.courses.single().teacher)
        assertEquals("10:10", schedule.sections[3])
        assertEquals("示例教室", SdgyFreeClassroomCodec.scheduleQuery(context, "示例教室", "token")["classroom"])
        assertEquals("2030-12-23", SdgyFreeClassroomCodec.scheduleQuery(context, "示例教室", "token")["firstDateOfWeek"])
    }

    @Test fun parsesOfficialSuccessAndEmptyResult() {
        assertEquals(listOf("示例东楼", "示例西楼"),
            SdgyFreeClassroomCodec.parseRooms("""{"code":"200","msg":"success","result":[{"SKDD":"示例东楼","YN":"1"},{"SKDD":"示例西楼"}]}"""))
        assertTrue(SdgyFreeClassroomCodec.parseRooms("""{"code":"200","result":[]}""").isEmpty())
    }

    @Test fun separatesOfficialSameCellCoursesWithoutOverlap() {
        val a = com.sdmu.guanlitong.ui.sdgy.TimetableCourseSlot(3, 7, 8, "课程甲")
        val b = com.sdmu.guanlitong.ui.sdgy.TimetableCourseSlot(3, 7, 8, "课程乙")
        val c = com.sdmu.guanlitong.ui.sdgy.TimetableCourseSlot(3, 9, 10, "课程丙")
        val positions = com.sdmu.guanlitong.ui.sdgy.timetableCoursePositions(listOf(b, a, c))
        assertEquals(0.5f, positions.single { it.course == a }.widthFraction)
        assertEquals(0.5f, positions.single { it.course == b }.widthFraction)
        assertEquals(0.5f, positions.single { it.course == a }.startFraction)
        assertEquals(0.0f, positions.single { it.course == b }.startFraction)
        assertEquals(1.0f, positions.single { it.course == c }.widthFraction)
    }

    @Test fun givesEveryCourseInTheSameCellItsOwnLane() {
        val a = com.sdmu.guanlitong.ui.sdgy.TimetableCourseSlot(3, 7, 8, "课程甲")
        val b = com.sdmu.guanlitong.ui.sdgy.TimetableCourseSlot(3, 7, 8, "课程乙")
        val c = com.sdmu.guanlitong.ui.sdgy.TimetableCourseSlot(3, 7, 8, "课程丙")
        val positions = com.sdmu.guanlitong.ui.sdgy.timetableCoursePositions(listOf(b, c, a))
        assertEquals(3, positions.size)
        assertEquals(listOf(0f, 1f / 3, 2f / 3), positions.map { it.startFraction })
        positions.forEach { assertEquals(1f / 3, it.widthFraction) }
    }

    @Test fun keepsPartiallyOverlappingCoursesInSeparateLanes() {
        val a = slot(3, 7, 8, "A")
        val b = slot(3, 8, 9, "B")
        val c = slot(3, 7, 8, "C")
        val positions = timetableCoursePositions(listOf(b, c, a))
        assertEquals(listOf(0f, 2f / 3, 1f / 3), listOf(a, b, c).map { course ->
            positions.single { it.course == course }.startFraction
        })
    }

    @Test fun letsCoursesThatDoNotOverlapUseTheWholeColumn() {
        val a = slot(3, 7, 8, "A")
        val b = slot(3, 9, 10, "B")
        val positions = timetableCoursePositions(listOf(b, a))
        positions.forEach {
            assertEquals(0, it.lane)
            assertEquals(1, it.laneCount)
            assertEquals(1.0f, it.widthFraction)
        }
    }

    @Test fun reusesALaneOnceTheEarlierCourseHasEnded() {
        val a = slot(5, 1, 2, "A")
        val b = slot(5, 1, 4, "B")
        val c = slot(5, 3, 4, "C")
        val d = slot(5, 3, 4, "D")
        val positions = timetableCoursePositions(listOf(d, c, b, a))
        assertEquals(listOf(0, 1, 0, 2), listOf(a, b, c, d).map { course ->
            positions.single { it.course == course }.lane
        })
    }

    @Test fun laysOutEachDayIndependently() {
        val positions = timetableCoursePositions(listOf(slot(2, 7, 8, "B"), slot(1, 7, 8, "A")))
        assertEquals(2, positions.size)
        positions.forEach { assertEquals(1, it.laneCount) }
    }

    @Test fun neverPutsOverlappingCoursesInTheSameLane() {
        var seed = 42
        fun next(bound: Int): Int {
            seed = seed * 1103515245 + 12345
            return (seed ushr 16).mod(bound)
        }
        repeat(200) { round ->
            val courses = (0 until 24).map { index ->
                val start = next(12) + 1
                slot(3, start, start + next(3), "C${index % 9}")
            }
            val positions = timetableCoursePositions(courses)
            assertEquals("第 $round 轮", courses.distinct().size, positions.size)
            for (a in positions) {
                assertTrue(a.lane in 0 until a.laneCount)
                for (b in positions) {
                    val overlaps = a !== b && a.course.start <= b.course.end && b.course.start <= a.course.end
                    if (overlaps) assertTrue("第 $round 轮 ${a.course.name} 与 ${b.course.name} 同栏", a.lane != b.lane)
                }
            }
        }
    }

    private fun slot(day: Int, start: Int, end: Int, name: String) = TimetableCourseSlot(day, start, end, name)

    @Test(expected = SdgyException::class)
    fun rejectsMissingRequiredPageFields() {
        SdgyFreeClassroomCodec.parseContext("<input id='userID' value='demo'>")
    }
}
