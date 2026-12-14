package com.sdmu.guanlitong.data.jwxt

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.ServerSocket
import java.net.URLDecoder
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
 * 官方教务选课的请求构造与响应解析。
 *
 * 用本机 ServerSocket 顶替教务系统，走真实 HttpURLConnection 路径；不访问真实服务器。
 */
class OfficialSelectionApiTest {

    private data class Recorded(val path: String, val body: String) {
        fun params(): Map<String, String> = body.split('&').filter { it.isNotBlank() }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to
                URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
        }
    }

    private class StubServer(replies: List<String>) : AutoCloseable {
        private val socket = ServerSocket(0)
        val records = CopyOnWriteArrayList<Recorded>()
        val menuReplies = mutableListOf<String>()

        private val thread = thread(isDaemon = true) {
            var index = 0
            while (true) {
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
                        val path = lines.firstOrNull()?.split(' ')?.getOrNull(1).orEmpty()
                        records += Recorded(path, String(bytes, 0, read, Charsets.UTF_8))
                        val body = replies.getOrElse(index) { replies.lastOrNull().orEmpty() }
                        index++
                        val payload = body.toByteArray(Charsets.UTF_8)
                        val out = BufferedOutputStream(client.getOutputStream())
                        out.write(
                            ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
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

    private val indexHtml = """
        <html><body>
        <input type="hidden" id="iskxk" value="1"/>
        <input type="hidden" id="xszxzt" value="1"/>
        <input type="hidden" id="rwlx" value="2"/>
        <input type="hidden" id="xklc" value="1"/>
        <input type="hidden" id="xkly" value="0"/>
        <input type="hidden" id="xkxnm" value="2025"/>
        <input type="hidden" id="xkxqm" value="12"/>
        <input type="hidden" id="firstKklxdm" value="01"/>
        <input type="hidden" id="firstXkkzId" value="KZ1"/>
        <input type="hidden" id="njdm_id" value="2023"/>
        <input type="hidden" id="zyh_id" value="ZY1"/>
        <a id="tab_kklx_01_KZ1_2023_ZY1" onclick="query('01','KZ1','2023','ZY1','许可甲')">专业课</a>
        <a id="tab_kklx_02_KZ2_2023_ZY2" onclick="query('02','KZ2','2023','ZY2','许可乙')">公共选修课</a>
        </body></html>
    """.trimIndent()

    private val displayHtml = """
        <html><body>
        <input type="hidden" name="adzxk" value="7"/>
        <input type="hidden" name="rlkz" value="1"/>
        <input type="hidden" name="cdrlkz" value="0"/>
        <input type="hidden" name="rlzlkz" value="0"/>
        <input type="hidden" name="xxkbj" value="0"/>
        <input type="hidden" name="qz" value="0"/>
        <input type="hidden" name="qzz" value="0"/>
        <input type="hidden" name="kklxdm" value="01"/>
        <input type="hidden" name="xkkz_id" value="KZ1"/>
        </body></html>
    """.trimIndent()

    private val courseJson = """
        {"flag":"1","tmpList":[{"kch_id":"K1","kch":"B1","kcmc":"高等数学","xf":"4","kklxdm":"01",
          "cxbj":"0","fxbj":"0"}]}
    """.trimIndent()

    private val classesJson = """
        [{"jxb_id":"J1","do_jxb_id":"D1","jxbmc":"01班","jxbrl":"60","yxzrs":"20","sksj":"周一","jxdd":"A101"}]
    """.trimIndent()

    private fun clientOf(server: StubServer) = JwxtApiClient(server.baseUrl, "JSESSIONID=stub")

    private fun StubServer.calls(pathPart: String) = records.filter { it.path.contains(pathPart) }

    @Test
    fun `tabs 与分页查询按协议下发`() {
        StubServer(listOf(indexHtml, displayHtml, courseJson, indexHtml)).use { server ->
            val client = clientOf(server)
            val status = runBlocking {
                val tab = client.selectionTabs().first()
                client.queryCourses("数学", tab, 2)
            }
            val tabs = runBlocking { client.selectionTabs() }
            assertEquals(2, tabs.size)
            assertEquals("许可甲", tabs[0].controlOrder)
            // tabs 复用已取过的入口页，不重复请求。
            assertEquals(1, server.calls("Index.html").size)

            val displayCall = server.calls("cxZzxkYzbDisplay.html").single()
            val displayParams = displayCall.params()
            assertEquals("KZ1", displayParams["xkkz_id"])
            assertEquals("01", displayParams["kklxdm"])
            assertEquals("许可甲", displayParams["xkkz_xh"])
            assertEquals("2023", displayParams["njdm_id"])
            assertEquals("ZY1", displayParams["zyh_id"])
            assertEquals("0", displayParams["kspage"])
            assertEquals("0", displayParams["jspage"])

            val query = server.calls("PartDisplay.html").single().params()
            assertTrue(query["kspage"] == "51")
            assertTrue(query["jspage"] == "100")
            assertTrue(query["filter_list[0]"] == "数学")
            assertEquals("KZ1", query["xkkz_id"])
            assertEquals("01", query["kklxdm"])
            assertEquals("许可甲", query["xkkz_xh"])
            assertEquals("7", query["adzxk"])
            assertEquals("2", query["rwlx"])
            assertEquals("1", query["xklc"])

            assertEquals(1, status.courses.size)
            assertEquals("01", status.courses[0].kklxdm)
            assertEquals("KZ1", status.courses[0].xkkzId)
            assertEquals("共 1 门课", status.message)
            assertEquals(2, status.page)
            assertFalse(status.hasMore)
        }
    }

    @Test
    fun `分页满50条表示可以继续`() {
        val many = (1..50).joinToString(",") {
            """{"kch_id":"K$it","kcmc":"课程$it","kklxdm":"01"}"""
        }
        StubServer(listOf(indexHtml, displayHtml, """{"flag":"1","tmpList":[$many]}""")).use { server ->
            val status = runBlocking { clientOf(server).queryCourses("", null, 1) }
            assertTrue(status.hasMore)
            assertEquals(50, status.courses.size)
        }
    }

    @Test
    fun `纯0视为业务失败透出原因`() {
        StubServer(listOf(indexHtml, displayHtml, "0")).use { server ->
            val status = runBlocking { clientOf(server).queryCourses("", null, 1) }
            assertTrue(status.courses.isEmpty())
            assertTrue(status.message.contains("拒绝") || status.message.contains("结束"))
            assertFalse(status.hasMore)
        }
    }

    @Test
    fun `flag为0且无列表时透出 msg`() {
        StubServer(listOf(indexHtml, displayHtml, """{"flag":"0","msg":"选课批次已关闭"}""")).use { server ->
            val status = runBlocking { clientOf(server).queryCourses("", null, 1) }
            assertEquals("选课批次已关闭", status.message)
            assertTrue(status.courses.isEmpty())
        }
    }

    @Test
    fun `教学班复用 display 上下文且带课程类型`() {
        StubServer(listOf(indexHtml, displayHtml, classesJson)).use { server ->
            val course = SelectionCourse("K1", "B1", "高等数学", "4", "0", "0",
                kklxdm = "01", xkkzId = "KZ1")
            val classes = runBlocking { clientOf(server).classes(course) }
            assertEquals(1, classes.size)
            assertEquals("D1", classes[0].doJxbId)
            val params = server.calls("cxJxbWithKchZzxkYzb.html").single().params()
            assertEquals("K1", params["kch_id"])
            assertEquals("KZ1", params["xkkz_id"])
            assertEquals("01", params["kklxdm"])
            assertEquals("许可甲", params["xkkz_xh"])
            assertEquals("7", params["adzxk"])
            assertEquals("", params["searchInput"])
            assertEquals("", params["dzm"])
            assertEquals("0", params["cxbj"])
            assertEquals("0", params["fxbj"])
        }
    }

    @Test
    fun `选课使用课程所属 tab 与两种ID`() {
        StubServer(listOf(indexHtml, displayHtml, """{"flag":"1","msg":"ok"}""")).use { server ->
            val course = SelectionCourse("K1", "B1", "高等数学", "4", "0", "0",
                kklxdm = "02", xkkzId = "KZ2")
            val klass = TeachingClass("J1", "D1", "01班", "周一", "A101", "李四", 20, 60, "4",
                "必修", "长清")
            val result = runBlocking { clientOf(server).choose(course, klass) }
            assertTrue(result.success)
            val params = server.calls("xkBcZyZzxkYzb.html").single().params()
            assertEquals("D1", params["jxb_ids"])
            assertEquals("K1", params["kch_id"])
            assertEquals("高等数学", params["kcmc"])
            assertEquals("02", params["kklxdm"])
            assertEquals("KZ2", params["xkkz_id"])
            assertEquals("许可乙", params["xkkz_xh"])
            assertEquals("2023", params["njdm_id"])
            assertEquals("ZY2", params["zyh_id"])
            // 三个留痕开关任一为 1，sxbj 才是 1。
            assertEquals("1", params["rlkz"])
            assertEquals("1", params["sxbj"])
            assertEquals("", params["jcxx_id"])
            assertEquals("0", params["qz"])
            assertEquals("0", params["qzz"])
        }
    }

    @Test
    fun `课程ID为空时回退 jxbId`() {
        StubServer(listOf(indexHtml, displayHtml, """{"flag":"1"}""")).use { server ->
            val course = SelectionCourse("K1", "B1", "高等数学", "4", "0", "0", kklxdm = "01")
            val klass = TeachingClass("J9", "", "01班", "周一", "A101", "李四", 1, 60, "4", "必修", "长清")
            runBlocking { clientOf(server).choose(course, klass) }
            assertEquals("J9", server.calls("xkBcZyZzxkYzb.html").single().params()["jxb_ids"])
        }
    }

    @Test
    fun `旧查询接口取首个 tab 第一页`() {
        StubServer(listOf(indexHtml, displayHtml, courseJson)).use { server ->
            val status = runBlocking { clientOf(server).queryCourses("") }
            assertEquals(1, status.page)
            assertFalse(status.hasMore)
            val params = server.calls("PartDisplay.html").single().params()
            assertEquals("0", params["kspage"])
            assertEquals("50", params["jspage"])
            assertEquals("KZ1", params["xkkz_id"])
            assertEquals("01", params["kklxdm"])
        }
    }

    @Test
    fun `官方没有线路配置也不支持抢课任务`() {
        StubServer(listOf(indexHtml)).use { server ->
            val source: JwxtDataSource = JwxtDataSourceFactory.create(
                JwxtSource.Official, server.baseUrl, "", "JSESSIONID=stub",
            )!!
            val lines = runBlocking { source.selectionLines() }
            assertFalse(lines.enabled)
            // 官方数据源沿用接口默认实现：不提供抢课任务。
            val task = runCatching { runBlocking { source.fetchTasks() } }.exceptionOrNull()
            assertTrue(task is JwxtException)
        }
    }

    @Test
    fun `未登录不发请求`() {
        StubServer(listOf(indexHtml)).use { server ->
            val failure = runCatching {
                runBlocking { JwxtApiClient(server.baseUrl, "").selectionTabs() }
            }.exceptionOrNull()
            assertTrue(failure is JwxtSessionExpiredException)
            assertTrue(server.records.isEmpty())
        }
    }
}
