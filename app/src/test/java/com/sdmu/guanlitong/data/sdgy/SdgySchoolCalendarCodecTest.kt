package com.sdmu.guanlitong.data.sdgy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** 只用虚构的页面和接口片段，验证服务端字段透传、周次算法和缓存往返。 */
class SdgySchoolCalendarCodecTest {
    private val terms = listOf(
        SdgySchoolTerm(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 7, 9)),
        SdgySchoolTerm(LocalDate.of(2026, 8, 24), LocalDate.of(2027, 1, 15)),
        SdgySchoolTerm(LocalDate.of(2026, 3, 9), LocalDate.of(2026, 7, 12)),
    )

    private fun day(text: String): LocalDate = LocalDate.parse(text)

    @Test fun readsTermsAndMarkedDaysRegardlessOfAttributeOrder() {
        val calendar = SdgySchoolCalendarCodec.parseIndex("""
            <html><body><input type="hidden" id="startTime" value="2027-03-01" />
            <input type="hidden" value="2027-07-09" id="endTime" />
            <input type="hidden" id="startTime2" value="2026-08-24" />
            <input type="hidden" id="endTime2" value="2027-01-15" />
            <input type="hidden" id="startTime3" value="2026-03-09" />
            <input type="hidden" id="endTime3" value="2026-07-12" />
            <input type="hidden" id="event" value="[20260404, 20260405,20260406, 20261399, &quot;20261001&quot;]" />
            <input type="text" id="ignored" value="x" /></body></html>
        """.trimIndent())
        // 页面里下一个学期排在最前，解析后按开始日期先后排列。
        assertEquals(terms.sortedBy { it.start }, calendar.terms)
        assertEquals(
            setOf(day("2026-04-04"), day("2026-04-05"), day("2026-04-06"), day("2026-10-01")),
            calendar.marked,
        )
    }

    @Test fun indexWithoutMarkedDaysStillWorks() {
        val calendar = SdgySchoolCalendarCodec.parseIndex(
            """<input id="startTime2" value="2026-08-24"><input id="endTime2" value="2027-01-15">""",
        )
        assertEquals(listOf(terms[1]), calendar.terms)
        assertTrue(calendar.marked.isEmpty())
    }

    @Test fun pageWithoutAnyTermIsRejected() {
        try {
            SdgySchoolCalendarCodec.parseIndex("<html><input id='userID' value='demo'></html>")
            throw AssertionError("没有学期日期的页面不应该解析成功")
        } catch (e: SdgyException) {
            assertEquals("bad_page", e.code)
        }
    }

    @Test fun eventsAreSortedAndRemarksBecomePlainLines() {
        val events = SdgySchoolCalendarCodec.parseEvents("""
            {"code":"200","msg":"成功","data":{"ks":"2026-08-24","js":"2027-01-15","list":[
             {"XLH":"2","BT":"国庆节","KSRQ":"2026-10-01","JSRQ":"2026-10-07","REMARK":"1.国庆节执行法定安排；&lt;br&gt; 2.放假时间：10月1日-10月7日。"},
             {"XLH":"1","BT":"中秋节","KSRQ":"2026-09-25","JSRQ":"2026-09-27","REMARK":"1.中秋节执行法定安排；<br>2.放假时间：9月25日-9月27日。"},
             {"XLH":"3","BT":"无备注事项","KSRQ":"2026-12-30","JSRQ":"2026-12-30","REMARK":null},
             {"XLH":"4","BT":"","KSRQ":"2026-12-01","JSRQ":"2026-12-02"},
             {"XLH":"5","BT":"缺开始日期","JSRQ":"2026-12-02"},
             {"XLH":"6","BT":"结束早于开始","KSRQ":"2026-12-20","JSRQ":"2026-12-10"}
            ]}}
        """.trimIndent())
        assertEquals(
            listOf("中秋节", "国庆节", "结束早于开始", "无备注事项"),
            events.map { it.title },
        )
        assertEquals("1.中秋节执行法定安排；\n2.放假时间：9月25日-9月27日。", events[0].remark)
        assertEquals("1.国庆节执行法定安排；\n2.放假时间：10月1日-10月7日。", events[1].remark)
        assertEquals("", events[2].remark)
        assertEquals(day("2026-12-20"), events[2].end)
        assertEquals(day("2026-12-30"), events[3].start)
    }

    @Test fun eventListMayBeMissingAndNumericCodeZeroIsSuccess() {
        assertTrue(SdgySchoolCalendarCodec.parseEvents("""{"code":"0","data":null}""").isEmpty())
        assertTrue(SdgySchoolCalendarCodec.parseEvents("""{"code":200,"data":{"list":[]}}""").isEmpty())
    }

    @Test fun failureCodeAndBrokenJsonAreRejected() {
        for (raw in listOf("""{"code":"500","msg":"失败"}""", "not json", "[]")) {
            try {
                SdgySchoolCalendarCodec.parseEvents(raw)
                throw AssertionError("失败的接口不应该解析成功")
            } catch (e: SdgyException) {
                assertEquals("bad_page", e.code)
            }
        }
    }

    @Test fun weekNumbersFollowTheOfficialSemesterRule() {
        fun week(text: String) = SdgySchoolCalendarCodec.weekNumber(day(text), terms)
        // 开学那天所在的周（周一起算）是第一周，开学前的周日不算。
        assertEquals(1, week("2026-08-24"))
        assertEquals(1, week("2026-08-30"))
        assertNull(week("2026-08-23"))
        assertEquals(2, week("2026-08-31"))
        assertEquals(14, week("2026-11-23"))
        assertEquals(14, week("2026-11-29"))
        assertEquals(15, week("2026-11-30"))
        // 结束日期在周五，那一周的周日仍算第 21 周，下周一放假。
        assertEquals(21, week("2027-01-11"))
        assertEquals(21, week("2027-01-17"))
        assertNull(week("2027-01-18"))
        // 与官方事项里的「第17-18周为考试周」「第20-21周为考试周」对得上。
        assertEquals(17, week("2026-06-29"))
        assertEquals(18, week("2026-07-06"))
        assertEquals(20, week("2027-01-04"))
        assertEquals(1, week("2027-03-01"))
        assertEquals(2, week("2027-03-08"))
        assertNull(week("2027-02-28"))
    }

    @Test fun monthWeeksStartOnMondayAndFlagVacation() {
        val november = SdgySchoolCalendarCodec.monthWeeks(YearMonth.of(2026, 11), terms)
        assertEquals(
            listOf("2026-10-26", "2026-11-02", "2026-11-09", "2026-11-16", "2026-11-23", "2026-11-30"),
            november.map { it.monday.toString() },
        )
        assertEquals(listOf(10, 11, 12, 13, 14, 15), november.map { it.week })
        val february = SdgySchoolCalendarCodec.monthWeeks(YearMonth.of(2027, 2), terms)
        assertEquals(4, february.size)
        assertTrue(february.all { it.monday.dayOfWeek.value == 1 && it.week == null })
    }

    @Test fun eventsInMonthAlsoIncludeOnesThatStartedLastMonth() {
        val exam = SdgyCalendarEvent("1", "考试周", day("2026-06-29"), day("2026-07-12"), "")
        val summer = SdgyCalendarEvent("2", "暑假", day("2026-07-13"), day("2026-08-23"), "")
        val byMonth = mapOf(
            YearMonth.of(2026, 6) to listOf(exam),
            YearMonth.of(2026, 7) to listOf(summer),
        )
        assertEquals(listOf(exam, summer), SdgySchoolCalendarCodec.eventsIn(YearMonth.of(2026, 7), byMonth))
        assertEquals(listOf(summer), SdgySchoolCalendarCodec.eventsIn(YearMonth.of(2026, 8), byMonth))
        assertTrue(SdgySchoolCalendarCodec.eventsIn(YearMonth.of(2026, 9), byMonth).isEmpty())
        assertTrue(exam.covers(day("2026-07-01")))
        assertFalse(exam.covers(day("2026-07-13")))
    }

    @Test fun dateRangeDropsRepeatedMonthAndYear() {
        assertEquals("9月25日", SdgySchoolCalendarCodec.dateRange(day("2026-09-25"), day("2026-09-25")))
        assertEquals("9月25日–27日", SdgySchoolCalendarCodec.dateRange(day("2026-09-25"), day("2026-09-27")))
        assertEquals("6月29日–7月12日", SdgySchoolCalendarCodec.dateRange(day("2026-06-29"), day("2026-07-12")))
        assertEquals(
            "2027年12月20日–2028年1月10日",
            SdgySchoolCalendarCodec.dateRange(day("2027-12-20"), day("2028-01-10")),
        )
    }

    @Test fun cacheRoundTripKeepsTermsMarkedDaysAndEvents() {
        val calendar = SdgySchoolCalendar(terms.reversed(), setOf(day("2026-10-01"), day("2026-10-02")))
        val months = mapOf(
            YearMonth.of(2026, 9) to listOf(
                SdgyCalendarEvent("1", "中秋节", day("2026-09-25"), day("2026-09-27"), "第一行\n第二行 &amp; 原样"),
            ),
            YearMonth.of(2026, 11) to emptyList(),
        )
        val decoded = SdgySchoolCalendarCodec.decode(
            SdgySchoolCalendarCodec.encode(calendar, months),
        )!!
        assertEquals(calendar, decoded.first)
        assertEquals(months, decoded.second)
    }

    @Test fun brokenOrIncompleteCacheIsIgnored() {
        assertNull(SdgySchoolCalendarCodec.decode("not json"))
        assertNull(SdgySchoolCalendarCodec.decode("""{"terms":[],"marked":["2026-10-01"]}"""))
    }

    @Test fun cacheSkipsMonthsItCannotRead() {
        val saved = SdgySchoolCalendarCodec.decode(
            """{"terms":[{"s":"2026-08-24","e":"2027-01-15"}],"months":{"not-a-month":[],"2026-11":[{"BT":"事项","KSRQ":"2026-11-05"}]}}""",
        )!!
        assertEquals(listOf(YearMonth.of(2026, 11)), saved.second.keys.toList())
        assertEquals("事项", saved.second.getValue(YearMonth.of(2026, 11)).single().title)
    }

    @Test fun requestUrlsMatchThePublicCalendarPage() {
        assertEquals("2026-11", SdgySchoolCalendarCodec.monthKey(YearMonth.of(2026, 11)))
        val root = SdgyConst.SERVER + "/thirdpart_ydxy/schoolCalendar/"
        assertEquals(root + "index", SdgySchoolCalendarApi.calendarUrl().toString())
        assertEquals(root + "getList?xn=2026-11", SdgySchoolCalendarApi.eventsUrl(YearMonth.of(2026, 11)).toString())
    }
}
