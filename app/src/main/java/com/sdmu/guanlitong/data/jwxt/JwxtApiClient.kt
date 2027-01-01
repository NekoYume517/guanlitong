package com.sdmu.guanlitong.data.jwxt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale

// ── 模型 ────────────────────────────────────────────────────

data class GradeItem(
    val name: String,
    val score: String,
    val credit: Double,
    val point: Double?,
    val nature: String,
    val type: String,
    val teacher: String,
    val semester: String,
    val semesterKey: String,
) {
    val numericScore: Double? = score.toDoubleOrNull()

    val passed: Boolean = numericScore?.let { it >= 60 } == true ||
        score.contains("合格") || score.contains("通过") || score.contains("优秀") ||
        score.contains("良好") || score.contains("中等") || score.contains("及格")
}

data class ExamItem(
    val name: String,
    val timeText: String,
    val date: String,
    val start: String,
    val end: String,
    val location: String,
    val type: String,
    val teacher: String,
    val campus: String,
    /** 学期显示名；接口没给就留空，不从日期推算。 */
    val semester: String = "",
) {
    /** 已结束 / 进行中 / 未开始，用于状态标签。 */
    fun status(nowMillis: Long): Int {
        val parse = runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
            val startAt = if (start.isNotBlank()) fmt.parse("$date $start") else fmt.parse("$date 00:00")
            val endAt = if (end.isNotBlank()) fmt.parse("$date $end") else fmt.parse("$date 23:59")
            startAt.time to endAt.time
        }.getOrNull() ?: return 2
        return when {
            nowMillis < parse.first -> 0
            nowMillis > parse.second -> 2
            else -> 1
        }
    }
}

data class TeachingClass(
    val jxbId: String,
    val doJxbId: String,
    val name: String,
    val time: String,
    val place: String,
    val teacher: String,
    val selected: Int?,
    val capacity: Int?,
    val credit: String,
    val type: String,
    val campus: String,
    val jxbzls: String = "0",
    val weeks: String = "",
    val examTime: String = "",
    val teachingMode: String = "",
    val nature: String = "",
    val explicitCanSelect: Boolean? = null,
) {
    val canSelect: Boolean = explicitCanSelect ?:
        (capacity == null || capacity <= 0 || (selected ?: 0) < capacity)
}

data class SelectionCourse(
    val kchId: String,
    val code: String,
    val name: String,
    val credit: String,
    val cxbj: String,
    val fxbj: String,
    val classes: List<TeachingClass> = emptyList(),
    val kklxdm: String = "",
    val xkkzId: String = "",
) {
    val identity: List<String> get() = listOf(kklxdm, xkkzId, kchId, cxbj, fxbj)
}

data class ChosenCourse(
    val kchId: String,
    val jxbId: String,
    val doJxbId: String,
    val name: String,
    val time: String,
    val place: String,
    val teacher: String,
    val credit: String,
    val type: String,
)

data class SelectionStatus(
    val open: Boolean,
    val courses: List<SelectionCourse>,
    val message: String,
    val page: Int = 1,
    val hasMore: Boolean = false,
)

data class OperationResult(val success: Boolean, val message: String)

// ── 客户端 ──────────────────────────────────────────────────

/**
 * 教务系统数据接口（成绩、考试、选课）。
 *
 * 与 [JwxtClient] 一样直接带 WebView 的 Cookie 请求教务系统；
 * 接口与参数移植自 sdmu-website-2 的 `jwxt_api.py` / `xk_api.py`。
 */
class JwxtApiClient(
    serviceUrl: String,
    private val cookie: String,
) {
    val baseUrl: String = JwxtClient.baseOf(serviceUrl)

    private val menuReferer = "$baseUrl/xtgl/index_initMenu.html"

    // ── 成绩 ────────────────────────────────────────────────

    suspend fun fetchGrades(): List<GradeItem> = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        val fields = linkedMapOf(
            "_search" to "false",
            "nd" to System.currentTimeMillis().toString(),
            "rows" to "300",
            "page" to "1",
            "sidx" to "",
            "sord" to "asc",
            "queryModel.showCount" to "300",
            "queryModel.currentPage" to "1",
            "queryModel.sortOrder" to "asc",
            "queryModel.sortName" to "",
            "xnm" to "",
            "xqm" to "",
            "sfzgcj" to "",
            "kcbj" to "",
            "pkey" to "",
        )
        val text = request(
            url = "$baseUrl/cjcx/cjcx_cxDgXscj.html?doType=query",
            body = form(fields),
            referer = "$baseUrl/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005",
        )
        if (text.contains("没有访问权限")) throw JwxtException("当前账号没有成绩查询权限")
        return@withContext parseGradeItems(jsonObject(text, "成绩数据"))
    }

    // ── 考试 ────────────────────────────────────────────────

    suspend fun fetchExams(): List<ExamItem> = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        val text = request(
            url = "$baseUrl/kwgl/kscx_cxXsksxxIndex.html?doType=query",
            body = form(linkedMapOf("page" to "1", "rows" to "300")),
            referer = "$baseUrl/kwgl/kscx_cxXsksxxIndex.html?gnmkdm=N358105&layout=default",
        )
        return@withContext parseExamItems(jsonObject(text, "考试数据"))
    }

    // ── 选课 ────────────────────────────────────────────────

    /** 选课入口参数；同一个 [JwxtApiClient] 实例内缓存，避免重复 GET 打乱会话。 */
    private var selectionParams: Map<String, String>? = null
    private var selectionIndexHtml: String? = null
    private var selectionTabsCache: List<SelectionTab>? = null

    /** 按 kklxdm 缓存的 Display 上下文；每次查询前连同入口页参数整份清空，重新读取批次开关。 */
    private val displayContexts = linkedMapOf<String, Map<String, String>>()

    /** 清空选课上下文；下拉刷新或批次变化后必须重新读取入口页与 Display，不能沿用旧开关。 */
    fun invalidateSelectionContext() {
        selectionParams = null
        selectionIndexHtml = null
        selectionTabsCache = null
        displayContexts.clear()
    }

    suspend fun selectionOpen(): Boolean = withContext(Dispatchers.IO) {
        requireSession()
        indexParams()["iskxk"] == "1"
    }

    suspend fun selectionTabs(): List<SelectionTab> = withContext(Dispatchers.IO) {
        requireSession()
        selectionTabsCache?.let { return@withContext it }
        val html = indexHtml()
        val tabs = parseSelectionTabsHtml(html)
        selectionTabsCache = tabs
        tabs
    }

    suspend fun queryCourses(keyword: String): SelectionStatus =
        queryCourses(keyword, selectionTabs().firstOrNull(), 1)

    suspend fun queryCourses(
        keyword: String,
        tab: SelectionTab?,
        page: Int,
    ): SelectionStatus = withContext(Dispatchers.IO) {
        requireSession()
        val p = indexParams()
        if (p["iskxk"] != "1") {
            return@withContext SelectionStatus(false, emptyList(), "当前不在选课时间")
        }
        val selected = tab ?: selectionTabs().firstOrNull()
        val display = selected?.let { displayContext(it) }.orEmpty()
        val payload = linkedMapOf<String, String>()
        p.forEach { (key, value) -> if (value.isNotBlank()) payload[key] = value }
        display.forEach { (key, value) -> if (value.isNotBlank()) payload[key] = value }
        val (kspage, jspage) = selectionPageRange(page)
        payload["filter_list[0]"] = keyword
        payload["kspage"] = kspage.toString()
        payload["jspage"] = jspage.toString()
        selected?.let {
            payload["xkkz_id"] = it.xkkzId
            payload["kklxdm"] = it.kklxdm
            if (it.controlOrder.isNotBlank()) payload["xkkz_xh"] = it.controlOrder
        }
        payload.putIfAbsent("xkkz_id", p.def("xkkz_id"))
        payload.putIfAbsent("kklxdm", p.def("kklxdm"))
        payload.putIfAbsent("xkkz_xh", p.def("xkkz_xh"))
        payload["gnmkdm"] = GNMKDM
        payload["rwlx"] = payload.def("rwlx", "2")
        payload["xklc"] = payload.def("xklc", "1")
        payload["xkly"] = payload.def("xkly", "0")
        val text = request(
            url = "$baseUrl/xsxk/zzxkyzb_cxZzxkYzbPartDisplay.html",
            body = form(payload),
            referer = menuReferer,
        )
        val root = runCatching { JSONObject(text.trim()) }.getOrNull()
        if (text.trim() == "0" || (root != null && root.str("flag") == "0" &&
                (root.optJSONArray("tmpList")?.length() ?: 0) == 0)
        ) {
            val message = root?.str("msg", "message").orEmpty()
                .ifBlank { "教务系统拒绝了查询（可能是选课批次已结束）" }
            return@withContext SelectionStatus(true, emptyList(), message, page, false)
        }
        if (root == null) {
            return@withContext SelectionStatus(true, emptyList(), "教务系统返回了无法识别的内容", page, false)
        }
        val courses = parseSelectionCourses(root.optJSONArray("tmpList") ?: JSONArray())
            .map { it.copy(kklxdm = selected?.kklxdm ?: it.kklxdm, xkkzId = selected?.xkkzId.orEmpty()) }
            .distinctBy { it.identity }
        SelectionStatus(
            open = true,
            courses = courses,
            message = if (courses.isEmpty()) "没有查询到课程" else "共 ${courses.size} 门课",
            page = page,
            hasMore = courses.size >= 50,
        )
    }

    /**
     * 入口页 + 该类型的 Display 页一起决定的选课上下文。
     *
     * Display 页的 hidden 字段每门课都一样，按 kklxdm 复用，切类型时再取。
     */
    private fun displayContext(tab: SelectionTab): Map<String, String> {
        displayContexts[tab.kklxdm]?.let { return it }
        val body = linkedMapOf(
            "xkkz_id" to tab.xkkzId,
            "kklxdm" to tab.kklxdm,
            "xszxzt" to indexParams().def("xszxzt"),
            "njdm_id" to tab.njdm.ifBlank { indexParams().def("njdm_id") },
            "zyh_id" to tab.zyh.ifBlank { indexParams().def("zyh_id") },
            "xkkz_xh" to tab.controlOrder,
            "kspage" to "0",
            "jspage" to "0",
            "gnmkdm" to GNMKDM,
        )
        val html = request(
            url = "$baseUrl/xsxk/zzxkyzb_cxZzxkYzbDisplay.html",
            body = form(body),
            referer = menuReferer,
        )
        val fields = parseHiddenFields(html)
        displayContexts[tab.kklxdm] = fields
        return fields
    }

    private suspend fun tabOf(course: SelectionCourse): SelectionTab? {
        val tabs = selectionTabs()
        return tabs.firstOrNull {
            it.kklxdm == course.kklxdm && (course.xkkzId.isBlank() || it.xkkzId == course.xkkzId)
        } ?: tabs.firstOrNull { it.kklxdm == course.kklxdm }
    }

    private fun indexHtml(): String {
        selectionIndexHtml?.let { return it }
        val html = request(
            url = "$baseUrl/xsxk/zzxkyzb_cxZzxkYzbIndex.html?gnmkdm=N253512&layout=default",
            body = null,
            referer = menuReferer,
        )
        selectionIndexHtml = html
        return html
    }

    suspend fun classes(course: SelectionCourse): List<TeachingClass> = withContext(Dispatchers.IO) {
        requireSession()
        val p = indexParams()
        val tab = tabOf(course)
        val display = tab?.let { displayContext(it) }.orEmpty()
        val payload = linkedMapOf(
            "searchInput" to "",
            "rwlx" to p.def("rwlx", "2"),
            "xkly" to p.def("xkly", "0"),
            "bklx_id" to p.def("bklx_id", "0"),
            "sfkkjyxdxnxq" to p.def("sfkkjyxdxnxq", "0"),
            "kzkcgs" to p.def("kzkcgs", "0"),
            "xqh_id" to p.def("xqh_id"),
            "jg_id" to p.def("jg_id_1"),
            "zyh_id" to p.def("zyh_id"),
            "zyfx_id" to p.def("zyfx_id"),
            "txbsfrl" to p.def("txbsfrl"),
            "njdm_id" to p.def("njdm_id"),
            "bh_id" to p.def("bh_id"),
            "xbm" to p.def("xbm"),
            "xslbdm" to p.def("xslbdm"),
            "mzm" to p.def("mzm"),
            "xz" to p.def("xz"),
            "ccdm" to p.def("ccdm"),
            "xsbj" to p.def("xsbj"),
            "sfkknj" to p.def("sfkknj"),
            "gnjkxdnj" to p.def("gnjkxdnj"),
            "sfkkzy" to p.def("sfkkzy"),
            "kzybkxy" to p.def("kzybkxy"),
            "sfznkx" to p.def("sfznkx"),
            "zdkxms" to p.def("zdkxms"),
            "sfkxq" to p.def("sfkxq"),
            "bhbcyxkjxb" to p.def("bhbcyxkjxb"),
            "sfkcfx" to p.def("sfkcfx"),
            "bbhzxjxb" to p.def("bbhzxjxb"),
            "kkbk" to p.def("kkbk"),
            "kkbkdj" to p.def("kkbkdj"),
            "bklbkcj" to p.def("bklbkcj"),
            "xkxnm" to p.def("xkxnm"),
            "xkxqm" to p.def("xkxqm"),
            "xkxskcgskg" to p.def("xkxskcgskg"),
            "rlkz" to p.def("rlkz"),
            "cdrlkz" to p.def("cdrlkz"),
            "rlzlkz" to p.def("rlzlkz"),
            "kklxdm" to (course.kklxdm.ifBlank { p.def("kklxdm") }),
            "kch_id" to course.kchId,
            "jxbzcxskg" to p.def("jxbzcxskg"),
            "xklc" to p.def("xklc"),
            "xkkz_id" to (course.xkkzId.ifBlank { p.def("xkkz_id") }),
            "cxbj" to course.cxbj,
            "fxbj" to course.fxbj,
        )
        display.forEach { (key, value) -> if (value.isNotBlank()) payload[key] = value }
        payload["searchInput"] = ""
        payload["kklxdm"] = course.kklxdm.ifBlank { p.def("kklxdm") }
        payload["kch_id"] = course.kchId
        payload["xkkz_id"] = course.xkkzId.ifBlank { p.def("xkkz_id") }
        payload["cxbj"] = course.cxbj
        payload["fxbj"] = course.fxbj
        payload["dzm"] = ""
        payload["adzxk"] = display.def("adzxk", "0")
        payload["gnmkdm"] = GNMKDM
        // 许可串即使为空也要显式发送：服务器把它与 xkkz_id/kklxdm 做配对校验。
        payload["xkkz_xh"] = tab?.controlOrder?.takeIf { it.isNotBlank() } ?: p.def("xkkz_xh")
        val text = request(
            url = "$baseUrl/xsxk/zzxkyzbjk_cxJxbWithKchZzxkYzb.html",
            body = form(payload),
            referer = menuReferer,
        )
        if (text.trim() == "0" || text.trim() == "null") {
            throw JwxtException("教学班没加载出来，选课批次或许可串可能已失效，请刷新重试")
        }
        val root = runCatching { JSONObject(text) }.getOrNull()
        val array = when {
            text.trim().startsWith("[") -> JSONArray(text)
            root != null -> root.optJSONArray("items") ?: JSONArray()
            else -> throw JwxtException("教务系统返回了无法识别的教学班数据")
        }
        return@withContext parseTeachingClasses(array)
    }

    suspend fun fetchChosen(): List<ChosenCourse> = withContext(Dispatchers.IO) {
        requireSession()
        val p = indexParams()
        val payload = linkedMapOf(
            "jg_id" to p.def("jg_id_1"),
            "zyh_id" to p.def("zyh_id"),
            "njdm_id" to p.def("njdm_id"),
            "zyfx_id" to p.def("zyfx_id"),
            "bh_id" to p.def("bh_id"),
            "xz" to p.def("xz"),
            "ccdm" to p.def("ccdm"),
            "xqh_id" to p.def("xqh_id"),
            "xkxnm" to p.def("xkxnm"),
            "xkxqm" to p.def("xkxqm"),
            "xkly" to p.def("xkly", "0"),
        )
        val text = request(
            url = "$baseUrl/xsxk/zzxkyzb_cxZzxkYzbChoosedDisplay.html",
            body = form(payload),
            referer = menuReferer,
        )
        val array = runCatching { JSONArray(text) }.getOrNull()
            ?: runCatching { JSONObject(text).optJSONArray("items") ?: JSONArray() }.getOrNull()
            ?: JSONArray()
        return@withContext parseChosenRows(array)
    }

    suspend fun choose(course: SelectionCourse, klass: TeachingClass): OperationResult =
        withContext(Dispatchers.IO) {
            runCatching {
                requireSession()
                val p = indexParams()
                if (p["iskxk"] != "1") return@runCatching OperationResult(false, "当前不在选课时间")
                val tab = tabOf(course)
                val display = tab?.let { displayContext(it) }.orEmpty()
                val rlkz = display.def("rlkz", p.def("rlkz", "0"))
                val cdrlkz = display.def("cdrlkz", p.def("cdrlkz", "0"))
                val rlzlkz = display.def("rlzlkz", p.def("rlzlkz", "0"))
                val payload = linkedMapOf<String, String>()
                display.forEach { (key, value) -> if (value.isNotBlank()) payload[key] = value }
                p.forEach { (key, value) -> if (value.isNotBlank()) payload.putIfAbsent(key, value) }
                payload["kcmc"] = course.name
                payload["kch_id"] = course.kchId
                payload["jxb_ids"] = klass.doJxbId.ifBlank { klass.jxbId }
                payload["rwlx"] = display.def("rwlx", p.def("rwlx", "2"))
                payload["rlkz"] = rlkz
                payload["cdrlkz"] = cdrlkz
                payload["rlzlkz"] = rlzlkz
                payload["sxbj"] = if (rlkz == "1" || cdrlkz == "1" || rlzlkz == "1") "1" else "0"
                payload["xxkbj"] = display.def("xxkbj", p.def("xxkbj", "0"))
                payload["cxbj"] = course.cxbj.ifBlank { display.def("cxbj", "0") }
                payload["xkkz_id"] = course.xkkzId.ifBlank { tab?.xkkzId ?: p.def("xkkz_id") }
                payload["kklxdm"] = course.kklxdm.ifBlank { tab?.kklxdm ?: p.def("kklxdm") }
                payload["njdm_id"] = tab?.njdm?.ifBlank { p.def("njdm_id") } ?: p.def("njdm_id")
                payload["zyh_id"] = tab?.zyh?.ifBlank { p.def("zyh_id") } ?: p.def("zyh_id")
                payload["xklc"] = display.def("xklc", p.def("xklc", "1"))
                payload["xkxnm"] = display.def("xkxnm", p.def("xkxnm"))
                payload["xkxqm"] = display.def("xkxqm", p.def("xkxqm"))
                payload["qz"] = display.def("qz", "0")
                payload["qzz"] = display.def("qzz", "0")
                payload["jcxx_id"] = ""
                payload["xkkz_xh"] = tab?.controlOrder?.takeIf { it.isNotBlank() } ?: p.def("xkkz_xh")
                val text = request(
                    url = "$baseUrl/xsxk/zzxkyzbjk_xkBcZyZzxkYzb.html?gnmkdm=N253512",
                    body = form(payload),
                    referer = menuReferer,
                )
                parseOperation(text, "选课")
            }.getOrElse { OperationResult(false, operationErrorMessage(it, "选课失败，请稍后重试")) }
        }

    suspend fun choose(
        kchId: String,
        doJxbId: String,
        courseName: String,
    ): OperationResult = withContext(Dispatchers.IO) {
        runCatching {
            requireSession()
            val html = request(
                url = "$baseUrl/xsxk/zzxkyzb_cxZzxkYzbIndex.html?gnmkdm=N253512&layout=default",
                body = null,
                referer = menuReferer,
            )
            if (!html.contains("id=\"iskxk\" value=\"1\"") &&
                !html.contains("id='iskxk' value='1'")
            ) {
                return@runCatching OperationResult(false, "当前不在选课时间")
            }
            val payload = linkedMapOf(
                "jxb_ids" to doJxbId,
                "kch_id" to kchId,
                "kcmc" to courseName,
                "rwlx" to hidden(html, "rwlx", "2"),
                "rlkz" to hidden(html, "rlkz", "0"),
                "cdrlkz" to hidden(html, "cdrlkz", "0"),
                "rlzlkz" to hidden(html, "rlzlkz", "1"),
                "sxbj" to hidden(html, "sxbj", "1"),
                "xxkbj" to hidden(html, "xxkbj", "0"),
                "qz" to hidden(html, "qz", "0"),
                "cxbj" to hidden(html, "cxbj", "0"),
                "xkkz_id" to hidden(html, "firstXkkzId"),
                "njdm_id" to hidden(html, "njdm_id"),
                "zyh_id" to hidden(html, "zyh_id"),
                "kklxdm" to hidden(html, "firstKklxdm"),
                "xklc" to "1",
                "xkxnm" to hidden(html, "xkxnm"),
                "xkxqm" to hidden(html, "xkxqm"),
                "jcxx_id" to "",
            )
            val text = request(
                url = "$baseUrl/xsxk/zzxkyzbjk_xkBcZyZzxkYzb.html?gnmkdm=N253512",
                body = form(payload),
                referer = menuReferer,
            )
            parseOperation(text, "选课")
        }.getOrElse { OperationResult(false, operationErrorMessage(it, "选课失败，请稍后重试")) }
    }

    suspend fun drop(
        kchId: String,
        doJxbId: String,
    ): OperationResult = withContext(Dispatchers.IO) {
        runCatching {
            requireSession()
            invalidateSelectionContext()
            val p = indexParams()
            if (p["iskxk"] != "1") return@runCatching OperationResult(false, "当前不在选课时间")
            runCatching {
                request(
                    url = "$baseUrl/xsxk/zzxkyzb_cxTkTitleMsg.html?gnmkdm=N253512",
                    body = form(
                        linkedMapOf(
                            "xkkz_id" to p.def("xkkz_id"),
                            "jxb_id" to doJxbId,
                            "bj" to "10",
                        ),
                    ),
                    referer = menuReferer,
                )
            }
            val text = request(
                url = "$baseUrl/xsxk/zzxkyzb_tuikBcZzxkYzb.html?gnmkdm=N253512",
                body = form(
                    linkedMapOf(
                        "kch_id" to kchId,
                        "jxb_ids" to doJxbId,
                        "xkxnm" to p.def("xkxnm"),
                        "xkxqm" to p.def("xkxqm"),
                        "txbsfrl" to p.def("txbsfrl", "0"),
                    ),
                ),
                referer = menuReferer,
            )
            parseOperation(text, "退课")
        }.getOrElse { OperationResult(false, operationErrorMessage(it, "退课失败，请稍后重试")) }
    }

    // ── 选课入口参数 ────────────────────────────────────────

    private fun indexParams(): Map<String, String> {
        selectionParams?.let { return it }
        val html = indexHtml()
        val params = linkedMapOf(
            "iskxk" to hidden(html, "iskxk"),
            "csrftoken" to hidden(html, "csrftoken"),
            "sessionUserKey" to hidden(html, "sessionUserKey"),
            "xkkz_id" to hidden(html, "firstXkkzId"),
            "kklxdm" to hidden(html, "firstKklxdm"),
            "kklxmc" to hidden(html, "firstKklxmc"),
            "njdm_id" to hidden(html, "firstNjdmId"),
            "zyh_id" to hidden(html, "firstZyhId"),
            "xkkz_xh" to hidden(html, "firstXkkzXh").ifBlank { hidden(html, "xkkz_xh") },
            "xkxnm" to hidden(html, "xkxnm"),
            "xkxqm" to hidden(html, "xkxqm"),
            "xszxzt" to hidden(html, "xszxzt"),
            "rwlx" to hidden(html, "rwlx"),
            "xklc" to hidden(html, "xklc"),
            "xkly" to hidden(html, "xkly"),
            "bklx_id" to hidden(html, "bklx_id"),
            "sfkkjyxdxnxq" to hidden(html, "sfkkjyxdxnxq"),
            "kzkcgs" to hidden(html, "kzkcgs"),
            "xqh_id" to hidden(html, "xqh_id"),
            "jg_id_1" to hidden(html, "jg_id_1"),
            "njdm_id_1" to hidden(html, "njdm_id_1"),
            "zyh_id_1" to hidden(html, "zyh_id_1"),
            "zyfx_id" to hidden(html, "zyfx_id"),
            "bh_id" to hidden(html, "bh_id"),
            "xbm" to hidden(html, "xbm"),
            "xslbdm" to hidden(html, "xslbdm"),
            "mzm" to hidden(html, "mzm"),
            "xz" to hidden(html, "xz"),
            "ccdm" to hidden(html, "ccdm"),
            "xsbj" to hidden(html, "xsbj"),
            "sfkknj" to hidden(html, "sfkknj"),
            "sfkkzy" to hidden(html, "sfkkzy"),
            "kzybkxy" to hidden(html, "kzybkxy"),
            "sfznkx" to hidden(html, "sfznkx"),
            "zdkxms" to hidden(html, "zdkxms"),
            "sfkxq" to hidden(html, "sfkxq"),
            "bhbcyxkjxb" to hidden(html, "bhbcyxkjxb"),
            "sfkcfx" to hidden(html, "sfkcfx"),
            "bbhzxjxb" to hidden(html, "bbhzxjxb"),
            "kkbk" to hidden(html, "kkbk"),
            "kkbkdj" to hidden(html, "kkbkdj"),
            "bklbkcj" to hidden(html, "bklbkcj"),
            "rlkz" to hidden(html, "rlkz"),
            "cdrlkz" to hidden(html, "cdrlkz"),
            "rlzlkz" to hidden(html, "rlzlkz"),
            "txbsfrl" to hidden(html, "txbsfrl"),
            "isinxksj" to hidden(html, "isinxksj"),
            "xkzgbj" to hidden(html, "xkzgbj"),
            "jzxkf" to hidden(html, "jzxkf"),
            "xkxfqzfs" to hidden(html, "xkxfqzfs"),
            "kklxpx" to hidden(html, "kklxpx"),
            "jxbzbkg" to hidden(html, "jxbzbkg"),
            "jxbzhkg" to hidden(html, "jxbzhkg"),
            "sfkgbcx" to hidden(html, "sfkgbcx"),
            "sfrxtgkcxd" to hidden(html, "sfrxtgkcxd"),
            "tykczgxdcs" to hidden(html, "tykczgxdcs"),
            "bjgkczxbbjwcx" to hidden(html, "bjgkczxbbjwcx"),
            "gnjkxdnj" to hidden(html, "gnjkxdnj"),
            "xkmcjzxskcs" to hidden(html, "xkmcjzxskcs").ifBlank { "10" },
        )
        if (params["iskxk"].orEmpty().isBlank() && html.contains("login_slogin")) {
            throw JwxtSessionExpiredException()
        }
        selectionParams = params
        return params
    }

    private fun selectionQueryPayload(p: Map<String, String>): LinkedHashMap<String, String> =
        linkedMapOf(
            "filter_list[0]" to "",
            "xkkz_id" to p.def("xkkz_id"),
            "kklxdm" to p.def("kklxdm"),
            "rwlx" to p.def("rwlx", "2"),
            "xklc" to p.def("xklc", "1"),
            "xkly" to p.def("xkly", "0"),
            "bklx_id" to p.def("bklx_id", "0"),
            "sfkkjyxdxnxq" to p.def("sfkkjyxdxnxq", "0"),
            "kzkcgs" to p.def("kzkcgs", "0"),
            "xqh_id" to p.def("xqh_id"),
            "jg_id" to p.def("jg_id_1"),
            "njdm_id_1" to p.def("njdm_id_1"),
            "zyh_id_1" to p.def("zyh_id_1"),
            "gnjkxdnj" to p.def("gnjkxdnj"),
            "zyh_id" to p.def("zyh_id"),
            "zyfx_id" to p.def("zyfx_id"),
            "njdm_id" to p.def("njdm_id"),
            "bh_id" to p.def("bh_id"),
            "bjgkczxbbjwcx" to p.def("bjgkczxbbjwcx"),
            "xbm" to p.def("xbm"),
            "xslbdm" to p.def("xslbdm"),
            "mzm" to p.def("mzm"),
            "xz" to p.def("xz"),
            "ccdm" to p.def("ccdm"),
            "xsbj" to p.def("xsbj"),
            "sfkknj" to p.def("sfkknj"),
            "sfkkzy" to p.def("sfkkzy"),
            "kzybkxy" to p.def("kzybkxy"),
            "sfznkx" to p.def("sfznkx"),
            "zdkxms" to p.def("zdkxms"),
            "sfkxq" to p.def("sfkxq"),
            "bhbcyxkjxb" to p.def("bhbcyxkjxb"),
            "sfkcfx" to p.def("sfkcfx"),
            "kkbk" to p.def("kkbk"),
            "kkbkdj" to p.def("kkbkdj"),
            "bklbkcj" to p.def("bklbkcj"),
            "sfkgbcx" to p.def("sfkgbcx"),
            "sfrxtgkcxd" to p.def("sfrxtgkcxd"),
            "tykczgxdcs" to p.def("tykczgxdcs"),
            "xkxnm" to p.def("xkxnm"),
            "xkxqm" to p.def("xkxqm"),
            "bbhzxjxb" to p.def("bbhzxjxb"),
            "rlkz" to p.def("rlkz"),
            "xkzgbj" to p.def("xkzgbj"),
            "gnmkdm" to "N253512",
        )

    // ── 学业进度、重修、教学计划、教材、个人信息 ─────────────

    suspend fun fetchAcademicStatus(studentId: String): AcademicStatus = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        val html = request(
            "$baseUrl/xsxy/xsxyqk_cxXsxyqkIndex.html",
            form(
                linkedMapOf(
                    "xh_id" to studentId,
                    "xxdm" to "14438",
                    "jsdm" to "xs",
                    "gnmkdm" to "N105515",
                    "layout" to "default",
                ),
            ),
            menuReferer,
        )
        if (html.contains("无功能权限")) throw JwxtException("教务系统没有开放学业情况")
        JwxtAcademicParsing.academicStatus(html)
    }

    /** Kcxx 与 FKcxx 各返回一部分课程，合并去重后再给页面。 */
    suspend fun fetchAcademicCourses(studentId: String, nodeId: String): AcademicCourseList =
        withContext(Dispatchers.IO) {
            requireSession()
            ensureSession()
            val merged = linkedMapOf<String, AcademicCourse>()
            for (suffix in listOf("Kcxx", "FKcxx")) {
                val url = "$baseUrl/xsxy/xsxyqk_cxJxzxjhxfyq$suffix.html?gnmkdm=N105515"
                val text = request(
                    url,
                    form(linkedMapOf("fromXh_id" to "", "xfyqjd_id" to nodeId, "xh_id" to studentId)),
                    menuReferer,
                ).trim()
                if (text.isBlank() || text == "null") continue
                val array = runCatching { JSONArray(text) }.getOrNull() ?: continue
                JwxtAcademicParsing.academicCourses(array).courses.forEach { course ->
                    merged.putIfAbsent("${course.code}|${course.name}", course)
                }
            }
            val courses = merged.values.toList()
            AcademicCourseList(courses, courses.count { it.passed })
        }

    suspend fun fetchAcademicWarning(studentId: String): List<WarningCategory> = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        val url = "$baseUrl/xjyj/xjyj_cxXjyjjdlb.html?id=" +
            URLEncoder.encode(studentId, "UTF-8")
        val text = request(url, form(linkedMapOf("jg_id" to "", "njdm_id" to "", "zyh_id" to "")), menuReferer).trim()
        if (text.isBlank() || text == "null") return@withContext emptyList()
        val root = if (text.startsWith("[")) JSONObject().put("items", JSONArray(text)) else jsonObject(text, "学业预警")
        JwxtAcademicParsing.academicWarning(root)
    }

    suspend fun fetchRetakeOptions(): RetakeOptions = withContext(Dispatchers.IO) {
        requireSession()
        val html = request("$baseUrl/cxkccx/cxkccx_cxCxkccxIndex.html", null, menuReferer)
        JwxtAcademicParsing.retakeOptions(html)
    }

    suspend fun fetchRetakeCourses(
        year: String,
        term: String,
        departmentId: String,
        categoryId: String,
        page: Int,
        pageSize: Int = 100,
    ): RetakePage = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        val fields = linkedMapOf(
            "doType" to "query",
            "queryModel.showCount" to pageSize.toString(),
            "queryModel.currentPage" to page.toString(),
        )
        if (year.isNotBlank()) fields["cxxnm"] = year
        if (term.isNotBlank()) fields["cxxqm"] = term
        if (departmentId.isNotBlank()) fields["kkbm_id"] = departmentId
        if (categoryId.isNotBlank()) fields["kclbdm"] = categoryId
        val text = request("$baseUrl/cxkccx/cxkccx_cxCxkccxIndex.html", form(fields), menuReferer)
        JwxtAcademicParsing.retakePage(jsonObject(text, "重修课程"))
    }

    suspend fun fetchTeachingPlans(page: Int = 1, pageSize: Int = 100): List<TeachingPlanItem> =
        withContext(Dispatchers.IO) {
            requireSession()
            ensureSession()
            val fields = linkedMapOf(
                "doType" to "query",
                "queryModel.showCount" to pageSize.toString(),
                "queryModel.currentPage" to page.toString(),
                "gnmkdm" to "N153540",
            )
            val text = request("$baseUrl/jxzxjhgl/jxzxjhck_cxJxzxjhckIndex.html", form(fields), menuReferer)
            JwxtAcademicParsing.teachingPlans(jsonObject(text, "教学计划"))
        }

    suspend fun fetchTeachingPlanRequirements(planId: String): List<CreditNode> =
        withContext(Dispatchers.IO) {
            requireSession()
            ensureSession()
            val url = "$baseUrl/jxzxjhgl/jxzxjhck_cxJxzxjhxdyqIndex.html?jxzxjhxx_id=" +
                URLEncoder.encode(planId, "UTF-8") + "&gnmkdm=N153540"
            JwxtAcademicParsing.creditNodes(request(url, null, menuReferer))
        }

    suspend fun fetchTeachingPlanCourses(
        planId: String,
        page: Int = 1,
        pageSize: Int = 200,
    ): List<TeachingPlanCourse> = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        val fields = linkedMapOf(
            "jxzxjhxx_id" to planId,
            "doType" to "query",
            "queryModel.showCount" to pageSize.toString(),
            "queryModel.currentPage" to page.toString(),
            "gnmkdm" to "N153540",
        )
        val text = request("$baseUrl/jxzxjhgl/jxzxjhkcxx_cxJxzxjhkcxxIndex.html", form(fields), menuReferer)
        JwxtAcademicParsing.teachingPlanCourses(jsonObject(text, "教学计划课程"))
    }

    suspend fun fetchTextbookOptions(): TextbookOptions = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        // 学年/学期下拉在教材预订页自身（xkxnm/xkxqm）；教材明细页的 xnm/xqm 只作兜底。
        // 下拉只用于筛选，页面取不到时返回空选项，不能让列表跟着失败。
        val orderPage = "$baseUrl/xsxk/tjxkyzb_cxXkResultTjxkYzb.html?gnmkdm=N253520"
        val fromOrderPage = runCatching { request(orderPage, null, orderPage) }
            .getOrNull()
            ?.let(JwxtAcademicParsing::textbookOrderOptions)
            ?: TextbookOptions()
        if (fromOrderPage.years.isNotEmpty() || fromOrderPage.terms.isNotEmpty()) {
            return@withContext fromOrderPage
        }
        runCatching { request("$baseUrl/jcmxcx/jcmxcx_cxJcmxcxIndex.html", null, menuReferer) }
            .getOrNull()
            ?.let(JwxtAcademicParsing::textbookOptions)
            ?: TextbookOptions()
    }

    suspend fun fetchTextbooks(
        year: String,
        term: String,
        status: String,
        page: Int,
        pageSize: Int = 100,
    ): TextbookPage = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        val fields = linkedMapOf(
            "doType" to "query",
            "queryType" to "1",
            "page" to page.toString(),
            "srows" to pageSize.toString(),
            "queryModel.showCount" to pageSize.toString(),
            "queryModel.currentPage" to page.toString(),
            "queryModel.sortOrder" to "asc",
            "queryModel.sortName" to "",
            "xyzt" to status,
            "ydzt" to "",
        )
        if (year.isNotBlank()) fields["xnm"] = year
        if (term.isNotBlank()) fields["xqm"] = term
        val url = "$baseUrl/jcmxcx/jcmxcx_cxJcmxcxIndex.html?" + form(fields)
        JwxtAcademicParsing.textbooks(
            jsonObject(request(url, null, menuReferer), "教材明细"),
        )
    }

    suspend fun fetchStudentProfile(): StudentProfile = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        JwxtAcademicParsing.studentProfileFromHtml(
            request("$baseUrl/xsxxxggl/xsgrxxwh_cxXsgrxx.html", null, menuReferer),
        )
    }

    // ── 教材预订 ────────────────────────────────────────────

    suspend fun fetchTextbookOrders(
        year: String,
        term: String,
        page: Int,
        pageSize: Int = 1500,
    ): TextbookOrderPage = withContext(Dispatchers.IO) {
        requireSession()
        ensureSession()
        val url = "$baseUrl/xsxk/tjxkyzb_cxXkResultTjxkYzb.html?doType=query&gnmkdm=N253520"
        val text = request(
            url,
            form(JwxtTextbookOrders.queryForm(year, term, page, pageSize)),
            menuReferer,
        ).trim()
        if (text.startsWith("<")) throw JwxtSessionExpiredException("教务系统登录已过期")
        if (text.isBlank()) throw JwxtException("教务系统没有返回教材预订列表")
        JwxtTextbookOrders.page(jsonObject(text, "教材预订"))
    }

    /** 预订或退订；[ordered]=true 预订，false 退订。 */
    suspend fun setTextbookOrdered(jxbId: String, ordered: Boolean): TextbookOrderResult =
        withContext(Dispatchers.IO) {
            requireSession()
            ensureSession()
            val url = "$baseUrl/xsxk/tjxkyzb_tjXkJcytbj.html?gnmkdm=N253520"
            val text = request(url, form(JwxtTextbookOrders.orderForm(jxbId, ordered)), menuReferer).trim()
            if (text.startsWith("<")) throw JwxtSessionExpiredException("教务系统登录已过期")
            JwxtTextbookOrders.resultFromText(text)
        }

    // ── HTTP ────────────────────────────────────────────────

    private fun requireSession() {
        if (baseUrl.isBlank()) throw JwxtException("尚未配置教务系统地址")
        if (cookie.isBlank()) throw JwxtSessionExpiredException("还没登录教务系统")
    }

    /** 先 GET 一次教务首页确认会话，避免直接 POST 数据接口被网关拦成 901。 */
    private fun ensureSession() {
        val text = request(menuReferer, null, menuReferer)
        if (text.contains("login_slogin", ignoreCase = true)) {
            throw JwxtSessionExpiredException()
        }
    }

    private fun request(url: String, body: String?, referer: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = if (body == null) "GET" else "POST"
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("Cookie", cookie)
            setRequestProperty("Referer", referer)
            setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
            setRequestProperty("User-Agent", USER_AGENT)
            if (body == null) {
                setRequestProperty(
                    "Accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                )
            } else {
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
                setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
                setRequestProperty(
                    "Content-Type",
                    "application/x-www-form-urlencoded; charset=UTF-8",
                )
                doOutput = true
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_TEMP || code == HttpURLConnection.HTTP_MOVED_PERM) {
                throw JwxtSessionExpiredException("登录状态已失效，请重新登录教务系统")
            }
            if (code == 901) {
                throw JwxtSessionExpiredException("教务网关拒绝了本次请求（901），请重新登录或在网页中使用")
            }
            if (code !in 200..299) {
                val detail = connection.errorStream
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw JwxtException("教务系统返回 HTTP $code ${detail.take(80)}".trim())
            }
            val text = connection.inputStream
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (text.contains("login_slogin", ignoreCase = true) && !text.contains("id=\"iskxk\"")) {
                throw JwxtSessionExpiredException()
            }
            if (text.contains("无功能权限")) {
                throw JwxtException("教务系统密码已到期（无功能权限），需要重置密码")
            }
            return text
        } catch (e: JwxtException) {
            throw e
        } catch (e: IOException) {
            throw JwxtException("无法连接教务系统，请检查网络后重试")
        } finally {
            connection.disconnect()
        }
    }

    private fun jsonObject(text: String, label: String): JSONObject {
        val trimmed = text.trim()
        if (trimmed.startsWith("{")) {
            return runCatching { JSONObject(trimmed) }
                .getOrElse { throw JwxtException("$label 格式异常") }
        }
        if (trimmed.startsWith("<")) {
            throw JwxtException("教务系统返回了网页而不是$label")
        }
        throw JwxtException("教务系统返回了无法识别的$label")
    }

    private fun form(fields: Map<String, String>): String =
        fields.entries.joinToString("&") {
            "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
        }

    private fun parseOperation(text: String, action: String): OperationResult {
        val trimmed = text.trim()
        if (trimmed == "1" || trimmed == "\"1\"" || trimmed.equals("true", true)) {
            return OperationResult(true, "${action}成功")
        }
        val root = runCatching { JSONObject(trimmed) }.getOrNull()
        if (root != null) {
            val flag = root.optString("flag").ifBlank { root.optString("code") }
            val message = root.optString("msg").ifBlank { root.optString("message") }
            if (flag.isNotBlank()) {
                val ok = flag in setOf("1", "true", "success", "ok")
                return OperationResult(ok, message.ifBlank { if (ok) "${action}成功" else "${action}失败" })
            }
        }
        if (trimmed.contains("成功")) return OperationResult(true, "${action}成功")
        val tip = Regex("""[>「【]([^<>」】]{0,100}(?:失败|错误|不可|无余量|冲突)[^<>」】]{0,50})[<」】]""")
            .find(trimmed)?.groupValues?.get(1)
        return OperationResult(false, tip?.trim() ?: "${action}失败：${trimmed.take(80)}")
    }

    /** 从入口页 HTML 取 hidden input 的值（兼容 id/name 两种写法）。 */
    private fun hidden(html: String, field: String, default: String = ""): String {
        val escaped = Regex.escape(field)
        val patterns = listOf(
            Regex("""name=["']$escaped["'][^>]*value=["']([^"']*)["']""", RegexOption.IGNORE_CASE),
            Regex("""id=["']$escaped["'][^>]*value=["']([^"']*)["']""", RegexOption.IGNORE_CASE),
            Regex("""value=["']([^"']*)["'][^>]*name=["']$escaped["']""", RegexOption.IGNORE_CASE),
            Regex("""value=["']([^"']*)["'][^>]*id=["']$escaped["']""", RegexOption.IGNORE_CASE),
        )
        for (pattern in patterns) {
            pattern.find(html)?.let { return it.groupValues[1] }
        }
        return default
    }

    companion object {
        private fun operationErrorMessage(error: Throwable, fallback: String): String = when (error) {
            is JwxtSessionExpiredException -> "登录状态已失效，请重新登录"
            is JwxtException -> error.message
                ?.takeUnless { it.isBlank() || it.contains("HTTP") }
                ?: fallback
            else -> "操作失败，请检查网络后重试"
        }

        private const val GNMKDM = "N253512"

        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}