package com.sdmu.guanlitong.data.jwxt

import org.json.JSONArray
import org.json.JSONObject

/** 一门已选课程的教材预订行；[books] 是 jcxx 按分隔符拆出的原文片段。 */
data class TextbookOrderItem(
    val classId: String,
    val course: String,
    val nature: String,
    val teacher: String,
    val place: String,
    val time: String,
    val orderTime: String,
    val status: String,
    val books: List<String>,
    val ordered: Boolean,
    /** 接口真实返回的学年/学期代码与显示名；缺失时留空，不推算。 */
    val yearCode: String = "",
    val termCode: String = "",
    val yearLabel: String = "",
    val termLabel: String = "",
) {
    val semester: String get() = JwxtSemesters.label(yearLabel, termLabel)
}

/** 预订页面的学期选项；[coded] 为 true 时选中值是「学年|学期」代码，可交给服务端。 */
data class TextbookSemesterTabs(val options: List<SelectOption>, val coded: Boolean)

data class TextbookOrderPage(val items: List<TextbookOrderItem>, val total: Int)

/** 预订/退订的结果；只有 [success] 为 true 才算服务端明确成功。 */
data class TextbookOrderResult(val success: Boolean, val message: String)

/**
 * 教材预订的请求表单、响应解析和本地筛选。
 *
 * 官方教务是一套 form + 纯文本响应，教务助手是 JSON；两边字段名不同大小写，
 * 这里统一按不区分大小写读取，并且区分「业务失败」和「结果不确定」。
 */
object JwxtTextbookOrders {

    private val BOOK_SPLIT = Regex("[/／]")

    fun queryForm(year: String, term: String, page: Int, pageSize: Int = 1500): Map<String, String> =
        linkedMapOf(
            "xkxnm" to year,
            "xkxqm" to term,
            "_search" to "false",
            "nd" to System.currentTimeMillis().toString(),
            "queryModel.showCount" to pageSize.toString(),
            "queryModel.currentPage" to page.toString(),
            "queryModel.sortName" to " ",
            "queryModel.sortOrder" to "asc",
            "time" to "0",
        )

    /** jcytbj=1 预订，0 退订。 */
    fun orderForm(jxbId: String, ordered: Boolean): Map<String, String> = linkedMapOf(
        "jcytbj" to if (ordered) "1" else "0",
        "jxb_id" to jxbId,
    )

    fun page(json: JSONObject): TextbookOrderPage {
        val array = json.optJSONArray("items") ?: json.optJSONArray("rows") ?: JSONArray()
        val items = (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(::item)
        }
        // 官方 jqGrid 的 total 是总页数，记录数在 totalResult；教务助手返回 total 即记录数。
        val total = when {
            json.has("totalResult") -> json.optInt("totalResult", items.size)
            json.has("total") -> json.optInt("total", items.size)
            else -> items.size
        }
        return TextbookOrderPage(items, total)
    }

    private fun item(row: JSONObject): TextbookOrderItem {
        val status = row.text("zdzt", "ZDZT")
        val rawBooks = row.text("jcxx", "JCXX")
        return TextbookOrderItem(
            classId = row.text("jxb_id", "JXB_ID", "jxbId"),
            course = row.text("kcmc", "KCMC"),
            nature = row.text("kcxzmc", "KCXZMC"),
            teacher = row.text("jsxx", "JSXX"),
            place = row.text("jxdd", "JXDD"),
            time = row.text("xksj", "XKSJ"),
            orderTime = row.text("jcydsj", "JCYDSJ"),
            status = status,
            books = rawBooks.split(BOOK_SPLIT).map { it.trim() }.filter { it.isNotEmpty() },
            ordered = status == "1" || status.contains("已订"),
            yearCode = row.text("xnm", "XNM"),
            termCode = row.text("xqm", "XQM"),
            yearLabel = row.text("xnmc", "XNMC").ifBlank { row.text("xnm", "XNM") },
            termLabel = row.text("xqmmc", "XQMMC").ifBlank { row.text("xqm", "XQM") },
        )
    }

    /** 官方返回的是（可能带引号的）纯文本，含「成功」才算成功；原文就是给用户看的原因。 */
    fun resultFromText(raw: String): TextbookOrderResult {
        var text = raw.trim()
        if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            text = text.substring(1, text.length - 1).trim()
        }
        return TextbookOrderResult(success = text.contains("成功"), message = text.ifBlank { "服务端没有返回结果" })
    }

    /** 教务助手返回 {success, message}；没有明确 success=true 一律按失败处理。 */
    fun resultFromJson(json: JSONObject): TextbookOrderResult = TextbookOrderResult(
        success = json.optBoolean("success", false),
        message = json.optString("message").ifBlank {
            if (json.optBoolean("success", false)) "操作成功" else "操作没成功"
        },
    )

    /**
     * 可以操作的行：必须有 jxb_id，同一个教学班只留一条。
     * 空 ID 发不出有意义的写请求，重复 ID 会让列表的 key 冲突。
     */
    fun operableItems(items: List<TextbookOrderItem>): List<TextbookOrderItem> =
        items.filter { it.classId.isNotBlank() }.distinctBy { it.classId }

    /** 写请求进行中或写后等待刷新时都不能再点，避免重复提交同一门课。 */
    fun operationEnabled(
        classId: String,
        running: Set<String>,
        awaitingRefresh: Set<String>,
    ): Boolean = classId.isNotBlank() && classId !in running && classId !in awaitingRefresh

    /** 写成功后把该行挂起，直到列表重新拉取完成才解除。 */
    fun afterWriteSucceeded(awaitingRefresh: Set<String>, classId: String): Set<String> =
        awaitingRefresh + classId

    /**
     * 一次写请求结束后从运行集合里移除该行。
     *
     * 只把该行置为 false 会留下 key，[operationEnabled] 按 key 判断，同一行就再也点不动了。
     */
    fun runningAfterFinish(running: Set<String>, classId: String): Set<String> =
        running - classId

    /**
     * 列表是否还属于切换前的学期。
     *
     * 切换学期后首屏刷新失败会保留旧列表；这时不能拿旧教学班 ID 去预订/退订，
     * 也不能用新学期去拉下一页拼进旧列表。
     */
    fun isStaleList(listSemester: Pair<String, Boolean>, current: Pair<String, Boolean>): Boolean =
        listSemester != current

    /** 确认框文案：预订和退订都要明确提示会修改教务数据。 */
    fun confirmMessage(course: String, ordering: Boolean): String {
        val name = course.ifBlank { "这门课" }
        val action = if (ordering) "预订" else "退订"
        return "「$name」将${action}教材，会直接修改教务系统数据。"
    }

    /**
     * 学期选项：官方有学年/学期下拉时直接用代码生成；教务助手没有下拉时，
     * 数据里带 xnm/xqm 就用代码，只有显示名就只能本地筛。
     */
    fun semesterTabs(
        items: List<TextbookOrderItem>,
        options: TextbookOptions,
    ): TextbookSemesterTabs {
        if (options.years.isNotEmpty()) {
            val terms = options.terms.ifEmpty { listOf(SelectOption("", "")) }
            val tabs = options.years.flatMap { year ->
                terms.map { term ->
                    SelectOption(
                        JwxtSemesters.key(year.value, term.value),
                        JwxtSemesters.label(year.label, term.label),
                    )
                }
            }.distinctBy { it.value }
            return TextbookSemesterTabs(tabs, coded = true)
        }
        if (items.any { it.yearCode.isNotBlank() || it.termCode.isNotBlank() }) {
            val tabs = items.map {
                SelectOption(
                    JwxtSemesters.key(it.yearCode, it.termCode),
                    JwxtSemesters.label(it.yearLabel.ifBlank { it.yearCode }, it.termLabel.ifBlank { it.termCode }),
                )
            }.filter { it.value.isNotBlank() }.distinctBy { it.value }
            return TextbookSemesterTabs(tabs, coded = true)
        }
        val tabs = items.map { it.semester }.filter { it.isNotBlank() }.distinct()
            .map { SelectOption(it, it) }
        return TextbookSemesterTabs(tabs, coded = false)
    }

    /** 只有代码选项才把选中值发给服务端；显示值选项一律传空。 */
    fun query(selected: String, coded: Boolean): Pair<String, String> =
        if (coded && selected.isNotBlank()) JwxtSemesters.query(selected) else "" to ""

    fun matches(item: TextbookOrderItem, status: String, semester: String, coded: Boolean): Boolean =
        statusMatches(item, status) &&
            // 代码选项由服务端按 xnm/xqm 筛过，本地不再二次比较；
            // 只有显示值选项才在已加载数据里按学期名过滤。
            (semester.isBlank() || coded || item.semester == semester)

    /** 不带学期维度的状态筛选（原有调用保持可用）。 */
    fun matches(item: TextbookOrderItem, status: String): Boolean = statusMatches(item, status)

    private fun statusMatches(item: TextbookOrderItem, status: String): Boolean = when (status) {
        "1" -> item.ordered
        "0" -> !item.ordered
        else -> true
    }

    private fun JSONObject.text(vararg keys: String): String {
        for (key in keys) {
            val value = opt(key) ?: continue
            if (value == JSONObject.NULL) continue
            val text = value.toString().trim()
            if (text.isNotEmpty() && !text.equals("null", ignoreCase = true)) return text
        }
        return ""
    }
}
