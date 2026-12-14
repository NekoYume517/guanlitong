package com.sdmu.guanlitong.data.jwxt

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 选课接口的请求构造与响应解析。
 *
 * 用本机 ServerSocket 顶替教务助手，只验证协议层；不访问真实服务器，也不需要凭据。
 */
class GrabSelectionApiTest {

    private data class Recorded(val line: String, val headers: Map<String, String>, val body: String) {
        val path: String get() = line.split(' ').getOrElse(1) { "" }
    }

    private class StubServer(private val replies: List<Pair<Int, String>>) : AutoCloseable {
        constructor(status: Int, body: String) : this(listOf(status to body))
        constructor(first: Pair<Int, String>, second: Pair<Int, String>) : this(listOf(first, second))

        private val socket = ServerSocket(0)
        val records = CopyOnWriteArrayList<Recorded>()
        private val thread = thread(isDaemon = true) {
            for ((status, body) in replies) {
                try {
                    socket.accept().use { client ->
                        val input = BufferedInputStream(client.getInputStream())
                        val head = StringBuilder()
                        while (true) {
                            val byte = input.read()
                            if (byte == -1) break
                            head.append(byte.toChar())
                            if (head.endsWith("\r\n\r\n")) break
                        }
                        val lines = head.toString().split("\r\n")
                        val headers = lines.drop(1).filter { it.contains(": ") }
                            .associate { it.substringBefore(": ").lowercase() to it.substringAfter(": ") }
                        val length = headers["content-length"]?.toIntOrNull() ?: 0
                        val bytes = ByteArray(length)
                        var read = 0
                        while (read < length) {
                            val n = input.read(bytes, read, length - read)
                            if (n <= 0) break
                            read += n
                        }
                        records += Recorded(lines.firstOrNull().orEmpty(), headers,
                            String(bytes, 0, read, Charsets.UTF_8))
                        val payload = body.toByteArray(Charsets.UTF_8)
                        val out = BufferedOutputStream(client.getOutputStream())
                        out.write(
                            ("HTTP/1.1 $status OK\r\nContent-Type: application/json; charset=utf-8\r\n" +
                                "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n")
                                .toByteArray(Charsets.ISO_8859_1),
                        )
                        out.write(payload)
                        out.flush()
                    }
                } catch (_: Exception) {
                    return@thread
                }
            }
        }

        val baseUrl: String get() = "http://127.0.0.1:${socket.localPort}"

        override fun close() {
            runCatching { socket.close() }
        }
    }

    private fun clientOf(server: StubServer) = GrabApiClient(server.baseUrl, "sid=stub")

    @Test
    fun `search_full 请求携带类型控制ID分页且解析班级`() {
        StubServer(
            200,
            """
            {"success":true,"is_open":true,"kklxdm":"01","kklxmc":"专业课","total":51,
             "courses":[{"kch_id":"K1","kch":"B001","kcmc":"数据结构","xf":"3","kklxdm":"01",
               "cxbj":"0","fxbj":"0","sftj":"1","jxbs":2,"jxb_count":1,"has_vacancy":false,
               "klass":[{"jxb_id":"J1","do_jxb_id":"D1","jxbmc":"01班","jxbzls":"3",
                 "yxzrs":"40","jxbrl":"40","sksj":"周二","jxdd":"B202","jsxx":"1001/李四",
                 "kssj":"2026-01-05","jxms":"线下","kclbmc":"必修","kcxzmc":"必修","xqumc":"长清",
                 "can_select":false}]}]}
            """.trimIndent(),
        ).use { server ->
            val status = runBlocking {
                clientOf(server).queryCourses(
                    "数据 结构", SelectionTab("01", "CTRL-1", "专业课"), 2,
                )
            }
            val request = server.records.single()
            assertEquals("GET", request.line.substringBefore(' '))
            assertTrue(request.path.contains("keyword=%E6%95%B0%E6%8D%AE+%E7%BB%93%E6%9E%84"))
            assertTrue(request.path.contains("kklxdm=01"))
            assertTrue(request.path.contains("xkkz_id=CTRL-1"))
            assertTrue(request.path.contains("page=2"))
            assertTrue(request.path.contains("page_size=50"))
            assertTrue(request.headers["cookie"] == "sid=stub")
            // 单页只有 1 条课程，少于 page_size=50，没有更多。
            assertFalse(status.hasMore)
            assertEquals(2, status.page)
            assertEquals(1, status.courses.size)
            val course = status.courses.single()
            assertEquals("01", course.kklxdm)
            assertEquals("CTRL-1", course.xkkzId)
            val klass = course.classes.single()
            assertEquals("J1", klass.jxbId)
            assertEquals("D1", klass.doJxbId)
            assertEquals("3", klass.jxbzls)
            assertFalse(klass.canSelect)
            assertEquals("2026-01-05", klass.examTime)
        }
    }

    @Test
    fun `不足一页时没有更多`() {
        StubServer(200, """{"success":true,"is_open":true,"courses":[]}""").use { server ->
            val status = runBlocking { clientOf(server).queryCourses("", null, 1) }
            assertFalse(status.hasMore)
            assertTrue(status.courses.isEmpty())
            assertTrue(server.records.single().path.contains("kklxdm=&xkkz_id="))
        }
    }

    @Test
    fun `满一页时还有更多`() {
        val rows = (1..50).joinToString(",") {
            """{"kch_id":"K$it","kch":"B$it","kcmc":"课程$it","xf":"2","klass":[]}"""
        }
        StubServer(200, """{"success":true,"is_open":true,"total":50,"courses":[$rows]}""").use { server ->
            val status = runBlocking { clientOf(server).queryCourses("", null, 1) }
            assertEquals(50, status.courses.size)
            assertTrue(status.hasMore)
            assertTrue(server.records.single().path.contains("page_size=50"))
        }
    }

    @Test
    fun `选课请求保留两种ID与类型`() {
        StubServer(200, """{"success":true,"message":"选课成功"}""").use { server ->
            val course = SelectionCourse("K1", "B001", "数据结构", "3", "0", "0", kklxdm = "01")
            val klass = TeachingClass("J1", "D1", "01班", "周二", "B202", "李四", 10, 40, "3",
                "必修", "长清", jxbzls = "3")
            val result = runBlocking { clientOf(server).choose(course, klass) }
            assertTrue(result.success)
            val request = server.records.single()
            assertEquals("POST", request.line.substringBefore(' '))
            assertEquals("/api/courses/add", request.path)
            val body = JSONObject(request.body)
            assertEquals("J1", body.getString("jxb_id"))
            assertEquals("D1", body.getString("do_jxb_id"))
            assertEquals("K1", body.getString("kch_id"))
            assertEquals("01", body.getString("kklxdm"))
            assertEquals("数据结构", body.getString("kcmc"))
        }
    }

    @Test
    fun `退课请求按原ID发送且不带类型`() {
        StubServer(200, """{"success":false,"message":"不在已选列表"}""").use { server ->
            val chosen = ChosenCourse("K1", "J1", "D1", "数据结构", "周二", "B202", "李四", "3", "必修")
            val result = runBlocking { clientOf(server).drop(chosen) }
            assertFalse(result.success)
            assertEquals("不在已选列表", result.message)
            val body = JSONObject(server.records.single().body)
            assertEquals("J1", body.getString("jxb_id"))
            assertEquals("D1", body.getString("do_jxb_id"))
            assertEquals("K1", body.getString("kch_id"))
            assertFalse(body.has("kklxdm"))
            // 失败不自动换另一个ID重试。
            assertEquals(1, server.records.size)
        }
    }

    @Test
    fun `抢课任务使用课程类型与班级jxbzls`() {
        StubServer(200, """{"success":true,"message":"任务已创建"}""").use { server ->
            val course = SelectionCourse("K1", "B001", "数据结构", "3", "0", "0", kklxdm = "01")
            val klass = TeachingClass("J1", "D1", "01班", "周二", "B202", "李四", 40, 40, "3",
                "必修", "长清", jxbzls = "3")
            runBlocking { clientOf(server).createTask(course, klass) }
            val body = JSONObject(server.records.single().body)
            assertEquals("01", body.getString("kklxdm"))
            assertEquals("3", body.getString("jxbzls"))
            assertEquals("immediate", body.getString("task_type"))
            assertEquals("J1", body.getString("course_id"))
            assertEquals("J1", body.getString("jxb_id"))
            assertEquals("D1", body.getString("do_jxb_id"))
            assertTrue(body.isNull("rules"))
        }
    }

    @Test
    fun `类型 tabs 解析控制ID配对`() {
        StubServer(
            200,
            """{"success":true,"tabs":[{"kklxdm":"01","xkkz_id":"C1","kklxmc":"专业课","px":"1"},
               {"kklxdm":"02","xkkz_id":"C2","kklxmc":"公选课","px":"2","xkkz_xh":"9"}]}""",
        ).use { server ->
            val tabs = runBlocking { clientOf(server).selectionTabs() }
            assertEquals(2, tabs.size)
            assertEquals("01" to "C1", tabs[0].kklxdm to tabs[0].xkkzId)
            assertEquals("9", tabs[1].controlOrder)
        }
    }

    @Test
    fun `线路列表与400业务失败读取message`() {
        StubServer(
            200 to """{"multi_line_enabled":true,"current_line":"a","current_url":"https://a",
               "my_line":"b","lines":[{"tag":"a","url":"https://a","latency":12,"is_current":true},
               {"tag":"b","url":"https://b","latency":80,"prewarmed":true}]}""",
            400 to """{"success":false,"message":"线路不可用"}""",
        ).use { server ->
            val client = clientOf(server)
            val lines = runBlocking { client.selectionLines() }
            assertTrue(lines.enabled)
            assertEquals("b", lines.myLine)
            assertEquals(2, lines.lines.size)
            assertTrue(lines.lines[1].prewarmed)
            val result = runBlocking { client.selectLine("b") }
            assertFalse(result.success)
            assertEquals("线路不可用", result.message)
            val body = JSONObject(server.records.last().body)
            assertEquals("b", body.getString("line"))
        }
    }

    @Test
    fun `线路 auto 原样提交`() {
        StubServer(200, """{"success":true,"message":"已切换"}""").use { server ->
            val result = runBlocking { clientOf(server).selectLine("auto") }
            assertTrue(result.success)
            assertEquals("auto", JSONObject(server.records.single().body).getString("line"))
        }
    }

    @Test
    fun `未登录不发请求`() {
        StubServer(200, """{"success":true}""").use { server ->
            val client = GrabApiClient(server.baseUrl, "")
            val failure = runCatching { runBlocking { client.selectionTabs() } }.exceptionOrNull()
            assertTrue(failure is JwxtSessionExpiredException)
            assertTrue(server.records.isEmpty())
        }
    }

    @Test
    fun `类型切换后旧关键词不再出现在新请求`() {
        StubServer(
            200 to """{"success":true,"is_open":true,"courses":[]}""",
            200 to """{"success":true,"is_open":true,"courses":[]}""",
        ).use { server ->
            val client = clientOf(server)
            runBlocking {
                val tab = SelectionTab("02", "C2", "公选课")
                client.queryCourses("数学", tab, 1)
                client.queryCourses("", tab, 1)
            }
            val second = server.records[1].path
            assertFalse(second.contains("keyword=%E6%95%B0%E5%AD%A6"))
            assertTrue(second.contains("kklxdm=02"))
        }
    }
}
