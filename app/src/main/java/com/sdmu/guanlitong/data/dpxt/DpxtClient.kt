package com.sdmu.guanlitong.data.dpxt

import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/** 督评系统的固定常量，与 `dpxt_cli.py` 保持一致。 */
object DpxtConst {
    /** 督评系统在校园内网，手机不在校内网时可能连不上。 */
    const val BASE = "http://10.224.2.225:81"

    /** 评价项树与提交时都要带的固定 libtaskid。 */
    const val LIB_TASK_ID = "57dc4812145920148c31781488511546"

    const val PATH_USER_INFO = "/api/AuthenticationController/user/info"
    const val PATH_TASKS = "/api/TSysDdJxapController/tSysDdJxap/findJdpXqByTaskidHZ"
    const val PATH_COURSES = "/api/TSysDdJxapController/tSysDdJxap/findJdpXqByTaskid"
    const val PATH_TASK_LIB = "/api/TSysDdKbxxController/getTasklib/57dc4812145920148c31781488511546"
    const val PATH_TARGETS = "/api/TSysDdEvalTargetController/queryEvalTargetTreeForEval"
    const val PATH_SAVE = "/api/TSysDdEvalResultJdpController/tSysDdEvalResultJdp/saveJdp"
}

/** 督评接口失败的类型，界面据此给出可操作提示，不直接暴露异常细节。 */
class DpxtException(message: String, val kind: Kind) : Exception(message) {
    enum class Kind {
        /** 校园内网连不上（超时 / 拒绝 / DNS 失败），多半是不在校园网。 */
        NeedCampusNetwork,

        /** JWT 失效，需要重新换票。 */
        TokenExpired,

        /** 服务端返回非 2xx。 */
        Server,

        /** 返回内容无法解析。 */
        Unavailable,
    }
}

/**
 * 督评 API 客户端，只持有一枚内存中的 JWT，不落盘、不打印。
 *
 * 所有方法都在调用线程同步执行，调用方负责放到 IO 线程。
 */
class DpxtClient(private val jwt: String) {

    private var cachedLibId: String = ""

    fun userInfo(): DpxtUser? = DpxtParsing.parseUser(
        request("GET", DpxtConst.PATH_USER_INFO).body,
    )

    fun tasks(semester: String): List<DpxtTask> {
        val body = pagedBody(pageSize = 20, paginationEnable = false).apply {
            put("xnxq", semester)
        }
        return DpxtParsing.parseTasks(
            request("POST", DpxtConst.PATH_TASKS, jsonBody = body).body,
        )
    }

    fun courses(taskId: String, semester: String): List<DpxtCourse> {
        // 服务端分页返回，每页 50 条；必须翻完所有页，否则超过 50 门时后面的课会被静默丢掉。
        val result = linkedMapOf<String, DpxtCourse>()
        var page = 1
        while (page <= MAX_COURSE_PAGES) {
            val body = pagedBody(pageIndex = page, pageSize = COURSE_PAGE_SIZE, paginationEnable = true).apply {
                put("xnxq", semester)
                put("taskid", taskId)
            }
            val items = DpxtParsing.parseCourses(
                request("POST", DpxtConst.PATH_COURSES, jsonBody = body).body,
            )
            items.forEach { result.putIfAbsent(it.xspjId, it) }
            if (!DpxtParsing.hasMoreCourses(items.size, COURSE_PAGE_SIZE)) break
            page++
        }
        return result.values.toList()
    }

    /** 取评价项 id 列表（10 个 zbid）。 */
    fun targetIds(course: DpxtCourse, semester: String): List<String> {
        val params = mapOf(
            "libid" to libId(),
            "tkid" to "",
            "taskid" to course.xspjId,
            "xnxqid" to semester,
            "type" to "student_jdp",
            "jxapid" to "",
            "jg0101id" to "",
            "libtaskid" to DpxtConst.LIB_TASK_ID,
            "kkdwid" to course.kkdwId,
            "kclbcode" to "",
        )
        return DpxtParsing.parseTargetIds(
            request("POST", DpxtConst.PATH_TARGETS, query = params).body,
        )
    }

    /**
     * 提交一门课的评教。先取评价项，再按 [scores] 组装并提交。
     * 返回 true 表示服务端明确回了 `success`。
     */
    fun submit(course: DpxtCourse, scores: List<Int>, semester: String): Boolean {
        val zbids = targetIds(course, semester)
        if (zbids.isEmpty()) return false
        val payload = DpxtParsing.buildSavePayload(
            course = course,
            zbidList = zbids,
            scores = scores,
            semester = semester,
            libId = libId(),
        )
        val result = request("POST", DpxtConst.PATH_SAVE, jsonBody = payload)
        return result.body.trim() == "success"
    }

    private fun libId(): String {
        if (cachedLibId.isNotBlank()) return cachedLibId
        cachedLibId = runCatching {
            DpxtParsing.parseLibId(request("POST", DpxtConst.PATH_TASK_LIB, jsonBody = JSONObject()).body)
        }.getOrDefault("")
        return cachedLibId
    }

    private fun pagedBody(
        pageSize: Int,
        paginationEnable: Boolean,
        pageIndex: Int = 1,
    ): JSONObject = JSONObject().apply {
        put(
            "page",
            JSONObject().apply {
                put("conditions", "")
                put("custom", JSONObject())
                put("orderBy", "")
                put("pageIndex", pageIndex)
                put("pageSize", pageSize)
                put("paginationEnable", paginationEnable)
            },
        )
    }

    private data class Reply(val status: Int, val body: String)

    private fun request(
        method: String,
        path: String,
        query: Map<String, String>? = null,
        jsonBody: JSONObject? = null,
    ): Reply {
        var url = DpxtConst.BASE + path
        if (!query.isNullOrEmpty()) {
            url += "?" + query.entries.joinToString("&") { (key, value) ->
                URLEncoder.encode(key, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8")
            }
        }

        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Authorization", "Bearer $jwt")
                setRequestProperty("Accept", "application/json")
                if (jsonBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
            }
        } catch (e: IOException) {
            throw DpxtException("督评系统连不上", DpxtException.Kind.NeedCampusNetwork)
        }

        try {
            if (jsonBody != null) {
                val bytes = jsonBody.toString().toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status == 401 || status == 403) {
                throw DpxtException("督评登录态已失效", DpxtException.Kind.TokenExpired)
            }
            if (status !in 200..299) {
                throw DpxtException("督评系统返回 HTTP $status", DpxtException.Kind.Server)
            }
            return Reply(status, text)
        } catch (e: DpxtException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw DpxtException("督评系统连接超时", DpxtException.Kind.NeedCampusNetwork)
        } catch (e: ConnectException) {
            throw DpxtException("督评系统连不上", DpxtException.Kind.NeedCampusNetwork)
        } catch (e: UnknownHostException) {
            throw DpxtException("督评系统地址无法解析", DpxtException.Kind.NeedCampusNetwork)
        } catch (e: IOException) {
            throw DpxtException("督评系统网络异常", DpxtException.Kind.NeedCampusNetwork)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 25_000
        private const val COURSE_PAGE_SIZE = 50
        /** 防御性上限：最多翻 20 页（1000 门），避免服务端异常时无限翻页。 */
        private const val MAX_COURSE_PAGES = 20
    }
}
