package com.sdmu.guanlitong.data.sdgy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.time.LocalDate

/**
 * 一次操作只换一次票：入口页、backIndex、查询和课表共用同一个会话，
 * 后续请求用的是最新一次响应带回的 token 和页面上下文。夹具与假传输层，不连网。
 */
class SdgyFreeClassroomSessionTest {
    private val entry = "http://example.test/springboard?yyid=common_freeclassroom"

    private fun contextPage(
        selectedDate: String = "2030-12-29",
        weekNum: Int = 19,
        dayOfWeek: Int = 7,
        lessons: String = "5,6",
        building: String = "",
    ) = """
        <html><input id="userID" value="demo-user">
        <input id="userType" value="1"><input id="c_session_key" value="demo-session">
        <input id="schoolCode" value="demo-school"><input id="selectedDate" value="$selectedDate">
        <input id="startingDate" value="2030-08-24"><input id="endingDate" value="2031-01-15">
        <input id="weekNum" value="$weekNum"><input id="dayOfWeek" value="$dayOfWeek">
        <input id="firstDayOfWeek" value="1"><input id="maxLesson" value="12">
        <input id="lessons" value="$lessons"><input id="campusValue" value="">
        <input id="smallTerm" value=""><input id="building" value="$building">
        <input id="buildingList" value="[]"><input id="campusList" value="[]"></html>
    """.trimIndent()

    private val roomsJson = """{"code":"200","result":[{"SKDD":"示例东楼","YN":"1"}]}"""

    private val scheduleHtml = """
        <div id="classroomSchedulesJson">{"xq1":[],"xq2":[{"ksjc":"3","jsjc":"4","KCMC":"示例课程","SKLS":"示例教师","SKDD":"示例教室"}],"xq3":[],"xq4":[],"xq5":[],"xq6":[],"xq7":[]}</div>
        <div id="classtimeListJson">[{"DJJ":3,"SKSJ":"10:10"}]</div>
    """.trimIndent()

    private class FakeTransport(
        private val respond: (url: String) -> Pair<String, String>,
    ) : SdgyFreeClassroomTransport {
        val calls = mutableListOf<String>()
        val forms = mutableListOf<Map<String, String>>()
        val headers = mutableListOf<Map<String, String>>()

        override fun page(url: String, form: Map<String, String>): SdgyFreeClassroomResponse =
            handle(url, form, emptyMap())

        override fun request(
            url: String,
            form: Map<String, String>,
            headers: Map<String, String>,
            method: String,
        ): SdgyFreeClassroomResponse = handle(url, form, headers)

        private fun handle(
            url: String,
            form: Map<String, String>,
            headers: Map<String, String>,
        ): SdgyFreeClassroomResponse {
            calls += url
            forms += form
            this.headers += headers
            val (body, token) = respond(url)
            return SdgyFreeClassroomResponse(body, url, token)
        }
    }

    private fun sha1(text: String): String = MessageDigest.getInstance("SHA-1")
        .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    @Test fun oneRefreshExchangesTheTicketOnlyOnce() {
        val transport = FakeTransport { url ->
            when {
                "backIndex" in url -> contextPage("2030-12-30", weekNum = 20, dayOfWeek = 1) to "token-2"
                "getList" in url -> roomsJson to "token-2"
                else -> contextPage() to "token-1"
            }
        }
        val session = SdgyFreeClassroomSession(transport, entry)

        session.context()
        session.context()
        session.query(SdgyFreeClassroomQuery(LocalDate.of(2030, 12, 30), setOf(5, 6)), 1)

        assertEquals(1, transport.calls.count { it == entry })
    }

    @Test fun queryAfterRefreshUsesTheNewTokenAndNewPageContext() {
        val transport = FakeTransport { url ->
            when {
                "backIndex" in url -> contextPage("2030-12-30", weekNum = 20, dayOfWeek = 1) to "token-2"
                "getList" in url -> roomsJson to "token-2"
                else -> contextPage() to "token-1"
            }
        }
        val session = SdgyFreeClassroomSession(transport, entry)

        val page = session.query(SdgyFreeClassroomQuery(LocalDate.of(2030, 12, 30), setOf(5, 6)), 1)

        // backIndex 用的是入口那次换票的 token。
        val backIndex = transport.calls.indexOfFirst { "backIndex" in it }
        assertEquals(sha1("token-1"), transport.forms[backIndex]["t"])
        // getList 用刷新后的 token，且页面参数来自刷新后的页面。
        assertEquals("token-2", transport.headers.last()["t"])
        assertEquals("20", transport.forms.last()["weekNum"])
        assertEquals("1", transport.forms.last()["dayOfWeek"])
        assertEquals(20, page.context.weekNum)
        assertEquals(listOf("示例东楼"), page.rooms)
    }

    @Test fun queryWithoutChangesSkipsBackIndexAndKeepsTheEntryToken() {
        val transport = FakeTransport { url ->
            if ("getList" in url) roomsJson to "token-1" else contextPage() to "token-1"
        }
        val session = SdgyFreeClassroomSession(transport, entry)

        session.query(SdgyFreeClassroomQuery(LocalDate.of(2030, 12, 29), setOf(5, 6)), 1)

        assertFalse(transport.calls.any { "backIndex" in it })
        assertEquals("token-1", transport.headers.last()["t"])
        assertEquals("19", transport.forms.last()["weekNum"])
    }

    @Test fun scheduleAfterRefreshUsesTheRefreshedContextAndToken() {
        val transport = FakeTransport { url ->
            when {
                "backIndex" in url -> contextPage("2030-12-30", weekNum = 20, dayOfWeek = 1) to "token-2"
                "showClassroomSchedules" in url -> scheduleHtml to "token-2"
                else -> contextPage() to "token-1"
            }
        }
        val session = SdgyFreeClassroomSession(transport, entry)
        val caller = session.context().copy(selectedDate = LocalDate.of(2030, 12, 30), weekNum = 20)

        val schedule = session.schedule(caller, "示例教室")

        assertEquals(1, transport.calls.count { it == entry })
        assertEquals(sha1("token-2"), transport.forms.last()["t"])
        assertEquals("2030-12-30", transport.forms.last()["selectedDate"])
        assertEquals("20", transport.forms.last()["weekNum"])
        assertEquals("示例课程", schedule.courses.single().name)
    }

    @Test fun scheduleSkipsRefreshOnlyWhenEveryFilterMatches() {
        val transport = FakeTransport { url ->
            if ("showClassroomSchedules" in url) scheduleHtml to "token-1" else contextPage() to "token-1"
        }
        val session = SdgyFreeClassroomSession(transport, entry)

        session.schedule(session.context(), "示例教室")

        assertFalse(transport.calls.any { "backIndex" in it })
        assertEquals(sha1("token-1"), transport.forms.last()["t"])
        assertEquals("19", transport.forms.last()["weekNum"])
    }

    @Test fun scheduleRefreshesWhenOnlyLessonsDiffer() {
        val transport = FakeTransport { url ->
            when {
                "backIndex" in url -> contextPage(weekNum = 20, lessons = "1,2") to "token-2"
                "showClassroomSchedules" in url -> scheduleHtml to "token-2"
                else -> contextPage() to "token-1"
            }
        }
        val session = SdgyFreeClassroomSession(transport, entry)
        val caller = session.context().copy(lessons = setOf(1, 2))

        session.schedule(caller, "示例教室")

        assertEquals(1, transport.calls.count { "backIndex" in it })
        // backIndex 用入口 token。
        val backIndex = transport.calls.indexOfFirst { "backIndex" in it }
        assertEquals(sha1("token-1"), transport.forms[backIndex]["t"])
        // 课表用刷新后的 token 与刷新后的页面上下文。
        assertEquals(sha1("token-2"), transport.forms.last()["t"])
        assertEquals("20", transport.forms.last()["weekNum"])
    }

    @Test fun scheduleRefreshesWhenOnlyBuildingDiffers() {
        val transport = FakeTransport { url ->
            when {
                "backIndex" in url -> contextPage(weekNum = 20, building = "示例楼") to "token-2"
                "showClassroomSchedules" in url -> scheduleHtml to "token-2"
                else -> contextPage() to "token-1"
            }
        }
        val session = SdgyFreeClassroomSession(transport, entry)
        val caller = session.context().copy(building = "示例楼")

        session.schedule(caller, "示例教室")

        assertEquals(1, transport.calls.count { "backIndex" in it })
        assertEquals("示例楼", transport.forms[transport.calls.indexOfFirst { "backIndex" in it }]["building"])
        assertEquals(sha1("token-2"), transport.forms.last()["t"])
        assertEquals("20", transport.forms.last()["weekNum"])
    }

    @Test fun buildingsUsesTheSameSessionAndItsToken() {
        val transport = FakeTransport { url ->
            if ("getBuildingList" in url) """{"code":"0","data":["示例东楼"]}""" to "token-1"
            else contextPage() to "token-1"
        }
        val session = SdgyFreeClassroomSession(transport, entry)

        assertEquals(listOf("示例东楼"), session.buildings("示例校区"))
        assertEquals(1, transport.calls.count { it == entry })
        assertEquals("token-1", transport.headers.last()["t"])
    }

    @Test fun blankCampusNeedsNoRequestAtAll() {
        val transport = FakeTransport { contextPage() to "token-1" }
        val session = SdgyFreeClassroomSession(transport, entry)

        assertTrue(session.buildings("  ").isEmpty())
        assertTrue(transport.calls.isEmpty())
    }
}
