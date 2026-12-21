package com.sdmu.guanlitong.data.dpxt

import org.json.JSONObject
import java.time.LocalDate
import kotlin.random.Random

/** 督评系统里的登录用户。 */
data class DpxtUser(
    val name: String,
    val departmentId: String,
)

/** 一条评教任务。`count` 是课程总数，`pending` 是未评数量。 */
data class DpxtTask(
    val taskId: String,
    val name: String,
    val count: Int,
    val pending: Int,
)

/**
 * 一门待评课程。
 *
 * `totalScore` 是服务端的 `zpf`：`null` 或 `0` 表示未评，已评时是 100。
 * `xspjId/pjsjId` 是提交 saveJdp 时必须原样带回的两个上游 ID。
 */
data class DpxtCourse(
    val xspjId: String,
    val pjsjId: String,
    val name: String,
    val teacher: String,
    val kkdwId: String,
    val dwId: String,
    val totalScore: Int?,
) {
    val rated: Boolean
        get() = (totalScore ?: 0) > 0
}

/**
 * 督评协议的纯解析与组装，全部接收原始 JSON 文本，便于用假 JSON 做 JVM 单测。
 * 字段缺失或类型异常时尽量退化为安全默认值，不抛异常给界面。
 */
object DpxtParsing {

    /** 服务端把 null 返回成 JSONObject.NULL 时，optString 会给出字面量 "null"。 */
    private fun JSONObject.text(vararg keys: String): String {
        for (key in keys) {
            val value = opt(key) ?: continue
            if (value == JSONObject.NULL) continue
            val text = value.toString().trim()
            if (text.isNotEmpty() && !text.equals("null", ignoreCase = true)) return text
        }
        return ""
    }

    private fun JSONObject.intOrNull(vararg keys: String): Int? {
        for (key in keys) {
            val value = opt(key) ?: continue
            if (value == JSONObject.NULL) continue
            val parsed = when (value) {
                is Number -> value.toInt()
                else -> value.toString().trim().toIntOrNull()
            }
            if (parsed != null) return parsed
        }
        return null
    }

    fun parseUser(raw: String): DpxtUser? = runCatching {
        val obj = JSONObject(raw)
        val name = obj.text("userNameZh", "userName", "xm")
        val department = obj.text("departmentId", "dwid", "department")
        if (name.isBlank() && department.isBlank()) null else DpxtUser(name, department)
    }.getOrNull()

    fun parseTasks(raw: String): List<DpxtTask> = runCatching {
        val items = JSONObject(raw).optJSONArray("items") ?: return@runCatching emptyList()
        (0 until items.length()).mapNotNull { index ->
            items.optJSONObject(index)?.let { obj ->
                val taskId = obj.text("taskid", "taskId")
                DpxtTask(
                    taskId = taskId,
                    name = obj.text("taskname", "taskName"),
                    count = obj.intOrNull("count") ?: 0,
                    pending = obj.intOrNull("wpcount", "wpCount") ?: 0,
                )
            }
        }
    }.getOrDefault(emptyList())

    fun parseCourses(raw: String): List<DpxtCourse> = runCatching {
        val items = JSONObject(raw).optJSONArray("items") ?: return@runCatching emptyList()
        (0 until items.length()).mapNotNull { index ->
            items.optJSONObject(index)?.let { obj ->
                val xspjId = obj.text("xspjid", "xspjId")
                if (xspjId.isBlank()) return@mapNotNull null
                DpxtCourse(
                    xspjId = xspjId,
                    pjsjId = obj.text("pjsjid", "pjsjId"),
                    name = obj.text("kcmc", "kcmcName"),
                    teacher = obj.text("jsmc", "teacher", "skjs"),
                    kkdwId = obj.text("kkdwid", "kkdwId"),
                    dwId = obj.text("dwid", "dwId"),
                    totalScore = obj.intOrNull("zpf", "totalScore"),
                )
            }
        }
    }.getOrDefault(emptyList())

    /** 分页接口判断：本页条数达到页大小说明后面还有，不足一页即最后一页。 */
    fun hasMoreCourses(returnedOnPage: Int, pageSize: Int): Boolean =
        pageSize > 0 && returnedOnPage >= pageSize

    /** 评价项树：只取 evaltype == 1 的叶子项，返回它们的 zbid 列表。 */
    fun parseTargetIds(raw: String): List<String> = runCatching {
        val list = JSONObject(raw).optJSONArray("list") ?: return@runCatching emptyList()
        (0 until list.length())
            .mapNotNull { list.optJSONObject(it) }
            .filter { (it.intOrNull("evaltype", "evalType") ?: 0) == 1 }
            .map { it.text("zbid", "zbId") }
            .filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    /** getTasklib 返回数组，取第一条的 id 作为 libid。 */
    fun parseLibId(raw: String): String = runCatching {
        val array = org.json.JSONArray(raw)
        array.optJSONObject(0)?.text("id").orEmpty()
    }.getOrDefault("")

    /**
     * 组装 saveJdp 的请求体。10 项各 1-5 分，服务端按「分 × 2」存，总分 100。
     * [scores] 少于评价项数量时，多出的项按满分 5 分补齐（与参考实现一致）。
     */
    fun buildSavePayload(
        course: DpxtCourse,
        zbidList: List<String>,
        scores: List<Int>,
        semester: String,
        libId: String,
    ): JSONObject {
        val resultList = org.json.JSONArray()
        zbidList.forEachIndexed { index, zbid ->
            val score = scores.getOrNull(index)?.coerceIn(1, 5) ?: 5
            resultList.put(
                JSONObject().apply {
                    put("id", "")
                    put("taskid", course.xspjId)
                    put("zbid", zbid)
                    put("dfdj", score.toString())
                    put("subjectContent", "")
                    put("xnxqid", semester)
                    put("zblx", "")
                    put("rwid", DpxtConst.LIB_TASK_ID)
                    put("kkdwid", course.kkdwId)
                    put("dwid", course.dwId)
                    put("libid", libId)
                    put("score", score * 2)
                    put("evaltype", 1)
                    put("mlid", "")
                    put("mlmc", "")
                    put("pjsjid", course.pjsjId)
                    put("cpztcode", "1")
                    put("issubmit", 0)
                },
            )
        }
        val total = zbidList.indices.sumOf { index ->
            (scores.getOrNull(index)?.coerceIn(1, 5) ?: 5) * 2
        }
        return JSONObject().apply {
            put("resultList", resultList)
            put(
                "task",
                JSONObject().apply {
                    put("id", course.xspjId)
                    put("zpf", total)
                    put("issave", "0")
                    put("issubmit", 0)
                    put("libid", libId)
                    put("dfyy", "")
                    put("pjsc", 30)
                },
            )
        }
    }
}

/**
 * 评分策略。10 项，每项 1-5 分，总分 = Σ 分数 × 2（满分 100）。
 * 全部是纯函数，随机源由调用方注入，便于单测。
 */
object DpxtScoring {

    val ITEMS: List<String> = listOf(
        "1.为人师表，言行举止得当，授课认真，关爱尊重学生。",
        "2.课程内容巧妙融合德、智、体、美、劳或核心价值观。",
        "3.问题引导，联系实际或前沿。",
        "4.节奏适中、精讲重点、难点，条理清晰，逻辑严密。",
        "5.鼓励批判性思考、质疑、争论和创新意识的启迪。",
        "6.启发、提问、互动、研讨，课堂气氛活跃。",
        "7.作业量适当，多读、多练和实践的指导。",
        "8.课下师生有交流，考核灵活、开放、公平。",
        "9.体会到课程在我学业和能力培养中有重要支撑作用。",
        "10.被老师的讲课热情所感染，精彩的内容所吸引，收获丰富。",
    )

    val ITEM_COUNT: Int get() = ITEMS.size

    /** 满分总分：每项 5 分。 */
    const val FULL_SCORE = 100

    fun full(): List<Int> = List(ITEM_COUNT) { 5 }

    /** 随机一项扣 1 分（总分 98）。 */
    fun oneFour(random: Random = Random.Default): List<Int> {
        val scores = MutableList(ITEM_COUNT) { 5 }
        scores[random.nextInt(ITEM_COUNT)] = 4
        return scores
    }

    /**
     * 自定义总分的贪心分配：从全满分开始，随机挑一项降 1 分（总分 -2），
     * 直到不高于目标总分。目标为奇数时会落在目标 -1（与参考实现一致）。
     */
    fun forTotal(target: Int, random: Random = Random.Default): List<Int> {
        val clamped = target.coerceIn(0, FULL_SCORE)
        val scores = MutableList(ITEM_COUNT) { 5 }
        var current = FULL_SCORE
        while (current > clamped) {
            val candidates = scores.indices.filter { scores[it] > 1 }
            if (candidates.isEmpty()) break
            scores[candidates[random.nextInt(candidates.size)]] -= 1
            current -= 2
        }
        return scores
    }

    fun total(scores: List<Int>): Int = scores.sumOf { it.coerceIn(1, 5) } * 2
}

/** 学期代码（形如 `2026-2027-1`）的计算与展示；不联网。 */
object DpxtSemester {

    private const val DEFAULT_HINT = "请选择学期"

    /** 按 8 月为学年分界：8 月及以后算新学年第一学期，1 月仍属上一学年第一学期。 */
    fun current(date: LocalDate = LocalDate.now()): String {
        val month = date.monthValue
        val start = when {
            month >= 8 -> date.year
            month == 1 -> date.year - 1
            else -> date.year - 1
        }
        val term = if (month in 2..7) 2 else 1
        return "$start-${start + 1}-$term"
    }

    /** `2026-2027-1` → `2026-2027学年 第一学期`。无法识别时原样返回。 */
    fun label(code: String): String {
        val parts = code.split('-')
        if (parts.size != 3) return code
        val term = when (parts[2]) {
            "1" -> "第一学期"
            "2" -> "第二学期"
            else -> return code
        }
        return "${parts[0]}-${parts[1]}学年 $term"
    }

    /** 上一个学期代码；无法识别时返回自身。 */
    fun previous(code: String): String {
        val parts = code.split('-')
        if (parts.size != 3) return code
        val start = parts[0].toIntOrNull() ?: return code
        val end = parts[1].toIntOrNull() ?: (start + 1)
        return when (parts[2]) {
            "1" -> "${start - 1}-$start-2"
            "2" -> "$start-$end-1"
            else -> code
        }
    }

    /** 下一个学期代码；无法识别时返回自身。 */
    fun next(code: String): String {
        val parts = code.split('-')
        if (parts.size != 3) return code
        val start = parts[0].toIntOrNull() ?: return code
        val end = parts[1].toIntOrNull() ?: (start + 1)
        return when (parts[2]) {
            "1" -> "$start-$end-2"
            "2" -> "${start + 1}-${end + 1}-1"
            else -> code
        }
    }

    /** 当前学期起向前共 [count] 个选项，返回 (code, 显示名)。 */
    fun options(
        currentCode: String = current(),
        count: Int = 4,
    ): List<Pair<String, String>> {
        val out = LinkedHashMap<String, String>()
        var code = currentCode
        repeat(count.coerceAtLeast(1)) {
            if (out.containsKey(code)) return@repeat
            out[code] = label(code)
            code = previous(code)
        }
        return out.map { it.key to it.value }
    }

    /**
     * 以 [code] 为中心，包含之后 [after] 个学期与之前 [before] 个学期，
     * 按「新 → 旧」排列，供统一学期选择控件使用。
     */
    fun optionsAround(
        code: String = current(),
        before: Int = 3,
        after: Int = 1,
    ): List<Pair<String, String>> {
        var top = code
        repeat(after.coerceAtLeast(0)) { top = next(top) }
        val out = LinkedHashMap<String, String>()
        var cursor = top
        repeat(after.coerceAtLeast(0) + before.coerceAtLeast(0) + 1) {
            if (out.containsKey(cursor)) return@repeat
            out[cursor] = label(cursor)
            cursor = previous(cursor)
        }
        return out.map { it.key to it.value }
    }

    fun display(code: String): String = if (code.isBlank()) DEFAULT_HINT else label(code)
}
