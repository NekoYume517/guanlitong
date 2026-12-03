package com.sdmu.guanlitong.data.rating

import org.junit.Assert.assertEquals
import org.junit.Test

/** 课程键必须与服务端 `name_key` / `make_course` 完全一致，否则绑定快照对不上。 */
class RatingCourseKeyTest {

    @Test
    fun normNameFoldsWidthCaseAndWhitespace() {
        assertEquals("高等数学", RatingCourseKey.normName(" 高等 数学 "))
        assertEquals("abc123", RatingCourseKey.normName("ＡＢＣ　１２３"))
        assertEquals("datastructure", RatingCourseKey.normName("Data Structure"))
    }

    @Test
    fun teacherTakesFirstSemicolonThenNameSegment() {
        assertEquals("张三", RatingCourseKey.normTeacher("T001/张三/副教授;李四/讲师"))
        assertEquals("李四", RatingCourseKey.normTeacher("李四"))
        assertEquals("王五", RatingCourseKey.displayTeacher("T002/王五/教授"))
    }

    @Test
    fun fallbackKeyMatchesServerFormat() {
        assertEquals(
            "sdmu|高等数学|张三",
            RatingCourseKey.nameKey("", " 高等 数学 ", "T001/张三/教授"),
        )
    }

    @Test
    fun codeWinsOverNameForEachSource() {
        assertEquals(
            "jwxt:kch:C1",
            RatingCourseKey.courseKey(RatingSource.Jwxt, " C1 ", "高等数学", "张三"),
        )
        assertEquals(
            "sdgy:id:88",
            RatingCourseKey.courseKey(RatingSource.Sdgy, "88", "高等数学", "张三"),
        )
        assertEquals(
            "sdmu|高等数学|张三",
            RatingCourseKey.courseKey(RatingSource.Jwxt, "", "高等数学", "张三"),
        )
    }

    @Test
    fun semesterUsesServerYearTermFormat() {
        assertEquals("2026-2027-1", RatingCourseKey.serverSemester("2026", "3"))
        assertEquals("2025-2026-2", RatingCourseKey.serverSemester("2025", "12"))
        assertEquals("2026-2027-1", RatingCourseKey.serverSemester("2026-2027", "3"))
        assertEquals("2026-2027-2", RatingCourseKey.serverSemester("2026", "第二学期"))
    }
}