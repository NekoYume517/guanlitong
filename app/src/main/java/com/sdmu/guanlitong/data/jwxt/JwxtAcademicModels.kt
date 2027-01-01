package com.sdmu.guanlitong.data.jwxt

import org.json.JSONArray
import org.json.JSONObject

// ── 学业进度 ────────────────────────────────────────────────

/** 培养方案里的一个学分节点；[children] 是下一级要求。 */
data class CreditNode(
    val id: String,
    val parentId: String,
    val name: String,
    val earned: Double,
    val required: Double,
    val passed: Boolean,
    val children: List<CreditNode> = emptyList(),
)

data class AcademicStatus(
    val studentName: String,
    val gpa: String,
    val statTime: String,
    val totalEarned: Double,
    val totalRequired: Double,
    /** 顶层节点；子节点在各自 children 里。 */
    val nodes: List<CreditNode>,
)

data class AcademicCourse(
    val code: String,
    val name: String,
    val credit: String,
    val score: String,
    val point: String,
    val semester: String,
    val nature: String,
    val category: String,
    val passed: Boolean,
)

data class AcademicCourseList(val courses: List<AcademicCourse>, val passed: Int)

// ── 学业预警 ────────────────────────────────────────────────

data class WarningCourse(
    val name: String,
    val credit: String,
    val score: String,
    val semester: String,
    val status: String,
)

data class WarningCategory(
    val name: String,
    val requiredCredit: String,
    val courses: List<WarningCourse>,
)

// ── 重修课程 ────────────────────────────────────────────────

data class RetakeCourse(
    val code: String,
    val name: String,
    val department: String,
    val category: String,
    val credit: String,
    val teacher: String,
    val time: String,
    val place: String,
    /** 学年与学期分开，页面各自作为一组筛选；服务端参数也用这两个值。 */
    val year: String,
    val term: String,
    val status: String,
)

data class RetakePage(val items: List<RetakeCourse>, val total: Int)

/** 下拉筛选的值；[value] 为空表示「全部」。 */
data class RetakeOptions(
    val years: List<SelectOption> = emptyList(),
    val terms: List<SelectOption> = emptyList(),
    val departments: List<SelectOption> = emptyList(),
    val categories: List<SelectOption> = emptyList(),
)

// ── 教学计划 ────────────────────────────────────────────────

data class TeachingPlanItem(
    val id: String,
    val major: String,
    val majorNo: String,
    val grade: String,
    val years: String,
    val courseCount: String,
    val category: String,
    /** 办学形式原始代码：1=全日制，2=非全日制，3=其他。 */
    val trainingForm: String = "",
    /** 是否归档原始值：1/0 或 是/否。 */
    val archived: String = "",
    /** 计划学年名称，例如 2024-2025。 */
    val planYearName: String = "",
)

data class TeachingPlanCourse(
    val code: String,
    val name: String,
    val credit: String,
    val nature: String,
    val category: String,
    val department: String,
    /** 建议修读学年；教学计划的学期筛选按它分组。 */
    val year: String,
    /** 建议修读学期：1/2 或 3/12。 */
    val term: String,
    /** 其余实际返回字段，已换成中文标签。 */
    val extras: List<Pair<String, String>>,
    /** 是否必修；来源返回 1/0、是/否 或缺失。 */
    val required: Boolean? = null,
    /** 是否选修。 */
    val elective: Boolean? = null,
    /** 是否限选。 */
    val limited: Boolean? = null,
    /** 是否学位课程。 */
    val degreeCourse: Boolean? = null,
    /** 是否专业核心课程。 */
    val majorCore: Boolean? = null,
    /** 修读要求节点文本。 */
    val requirementNode: String = "",
    val totalHours: String = "",
    val theoryHours: String = "",
    val practiceHours: String = "",
    val experimentHours: String = "",
    val computerHours: String = "",
    /** 允许修读学年/学期，与建议值分开保存。 */
    val allowedYear: String = "",
    val allowedTerm: String = "",
)

data class TeachingPlanDetail(
    val requirements: List<CreditNode>,
    val courses: List<TeachingPlanCourse>,
)

// ── 教材明细 ────────────────────────────────────────────────

data class TextbookItem(
    val name: String,
    val author: String,
    val publisher: String,
    val edition: String,
    val isbn: String,
    val price: String,
    val course: String,
    val year: String,
    val term: String,
    val selected: String,
)

data class TextbookPage(val items: List<TextbookItem>, val total: Int)

data class TextbookOptions(
    val years: List<SelectOption> = emptyList(),
    val terms: List<SelectOption> = emptyList(),
)

// ── 个人信息 ────────────────────────────────────────────────

data class ProfileField(val label: String, val value: String)

data class ProfileGroup(val title: String, val fields: List<ProfileField>)

data class StudentProfile(val groups: List<ProfileGroup>)

/**
 * 教务学业、重修、教学计划、教材和个人信息的解析。
 *
 * 官方教务返回大写键、教务助手返回小写键，这里统一按不区分大小写读取；
 * 全部是纯函数，可以直接用虚构响应做 JVM 测试。
 */
object JwxtAcademicParsing {

    // ── 学业情况 ──────────────────────────────────

    // 不能用裸 xfyqjd_id，否则会把 fxfyqjd_id（父节点）也当成自己的 ID。
    private val NODE_ID = Regex("""(?<![A-Za-z_])xfyqjd_id='([A-Za-z0-9]+)'""")
    private val NODE_REQUIRED = Regex("""yqzdxf='([^']*)'""")
    private val NODE_EARNED = Regex("""yxxf='([^']*)'""")
    private val NODE_PASSED = Regex("""sftg='([^']*)'""")
    private val NODE_PARENT = Regex("""fxfyqjd_id='([^']*)'""")
    private val NODE_NAME = Regex("""data-content='([^']+)'""")
    private val STUDENT_NAME = Regex("""<font[^>]*>([^<]+?)(?:&nbsp;)?\s*同学，您的课程修读情况""")
    private val GPA = Regex("""style="color:\s*red;">\s*([\d.]+)""")
    private val STAT_TIME = Regex("""统计时间[^0-9]*([0-9]{4}-[0-9]{2}-[0-9]{2}\s+[0-9:]+)""")
    private val TITLE_TEXT = Regex("""<p\s+class='title1'[^>]*>([^<&]+)""")
    // 与教务助手一致：名称可能在下一行 JS 字符串里，如 `"培养方案完成度" +` 或 `" + "培养方案完成度" +`。
    private val NEXT_LINE_TEXT = Regex("""^\s*"([^"&<]+)""")

    fun academicStatus(html: String): AcademicStatus {
        val nodes = creditNodes(html)
        val roots = nodes.filter { it.parentId.isBlank() || nodes.none { node -> node.id == it.parentId } }
        return AcademicStatus(
            studentName = STUDENT_NAME.find(html)?.groupValues?.get(1)?.trim().orEmpty(),
            gpa = GPA.find(html)?.groupValues?.get(1)?.trim().orEmpty(),
            statTime = STAT_TIME.find(html)?.groupValues?.get(1)?.trim().orEmpty(),
            totalEarned = roots.sumOf { it.earned },
            totalRequired = roots.sumOf { it.required },
            nodes = roots.map { withChildren(it, nodes) },
        )
    }

    /** 修读要求页面与学业情况页面共用同一套节点写法，只取节点、不取页头信息。 */
    fun creditNodes(html: String): List<CreditNode> {
        val lines = html.lines()
        val found = LinkedHashMap<String, CreditNode>()
        lines.forEachIndexed { index, line ->
            val id = NODE_ID.find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
            if (id in found) return@forEachIndexed
            val required = NODE_REQUIRED.find(line)?.groupValues?.get(1)?.toDoubleOrNull() ?: return@forEachIndexed
            val parent = (index downTo (index - 6).coerceAtLeast(0)).firstNotNullOfOrNull { row ->
                NODE_PARENT.find(lines[row])?.groupValues?.get(1)
            }.orEmpty()
            found[id] = CreditNode(
                id = id,
                parentId = parent,
                name = nodeName(lines, index),
                earned = NODE_EARNED.find(line)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0,
                required = required,
                passed = (NODE_PASSED.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 0) != 0,
            )
        }
        return found.values.toList()
    }

    /**
     * 节点名称：官方页面由 JS 字符串拼接渲染，`<p class='title1'>" +` 这类残留不能当成名字。
     * 依次看自己这一行、往上 6 行（遇到上一个节点 ID 行就停）、往下 3 行（遇到下一个节点 ID 行就停），
     * 往下时兼容下一行的 JS 字符串文本（`"名称" +`）；全部取不到时退回节点 ID 前 8 位。
     */
    private fun nodeName(lines: List<String>, index: Int): String {
        fun nameFrom(line: String, allowNextLine: Boolean): String {
            NODE_NAME.find(line)?.groupValues?.get(1)?.let { raw ->
                val cleaned = cleanNodeName(raw)
                if (cleaned.isNotBlank()) return cleaned
            }
            TITLE_TEXT.find(line)?.groupValues?.get(1)?.let { raw ->
                val cleaned = cleanNodeName(raw)
                if (cleaned.isNotBlank()) return cleaned
            }
            if (allowNextLine) {
                NEXT_LINE_TEXT.find(line)?.groupValues?.get(1)?.let { raw ->
                    val cleaned = cleanNodeName(raw)
                    if (cleaned.isNotBlank() && !looksLikeHtml(raw)) return cleaned
                }
            }
            // JS 字符串拼接里名称可能夹在引号中间：`" + "培养方案完成度" +`。
            // 引号可能被前后拼接共用（`" + "` 与 `"文本"` 相邻），所以按相邻引号两两取文本。
            val quotes = line.indices.filter { line[it] == '"' }
            for (i in 0 until quotes.lastIndex) {
                val raw = line.substring(quotes[i] + 1, quotes[i + 1])
                val cleaned = cleanNodeName(raw)
                if (cleaned.isNotBlank() && !looksLikeHtml(raw)) return cleaned
            }
            return ""
        }
        nameFrom(lines[index], allowNextLine = false).takeIf { it.isNotBlank() }?.let { return it }
        for (row in index - 1 downTo (index - 6).coerceAtLeast(0)) {
            if (NODE_ID.containsMatchIn(lines[row])) break
            nameFrom(lines[row], allowNextLine = false).takeIf { it.isNotBlank() }?.let { return it }
        }
        for (row in index + 1..minOf(lines.lastIndex, index + 3)) {
            if (NODE_ID.containsMatchIn(lines[row])) break
            nameFrom(lines[row], allowNextLine = true).takeIf { it.isNotBlank() }?.let { return it }
        }
        return NODE_ID.find(lines[index])?.groupValues?.get(1)?.take(8)?.ifBlank { "未命名" } ?: "未命名"
    }

    private fun looksLikeHtml(raw: String): Boolean = raw.any { it == '<' || it == '>' || it == '=' }

    /** 清理 JS 字符串拼接残留（引号、空白、加号），与教务助手解析保持一致。 */
    private fun cleanNodeName(raw: String): String =
        raw.trim().trim { it == '"' || it == '\'' || it == '+' || it.isWhitespace() }

    private fun withChildren(node: CreditNode, all: List<CreditNode>): CreditNode =
        node.copy(children = all.filter { it.parentId == node.id }.map { withChildren(it, all) })

    /** 教务助手已给出树结构时直接读；否则按节点列表自己拼。 */
    fun creditTree(json: JSONObject): List<CreditNode> {
        val roots = json.optJSONArray("tree") ?: json.optJSONArray("nodes") ?: return emptyList()
        return (0 until roots.length()).mapNotNull { roots.optJSONObject(it) }.map(::creditNode)
    }

    private fun creditNode(item: JSONObject): CreditNode = CreditNode(
        id = item.text("id", "xfyqjd_id"),
        parentId = item.text("parent_id", "fxfyqjd_id"),
        name = cleanNodeName(item.text("name", "xfyqjdmc", "fxfyqjdmc"))
            .ifBlank { item.text("id").take(8) },
        earned = item.text("earned_credits", "yxxf").toDoubleOrNull() ?: 0.0,
        required = item.text("required_credits", "yqzdxf").toDoubleOrNull() ?: 0.0,
        passed = item.opt("passed").let { it == true || it?.toString() == "1" || it?.toString() == "true" },
        children = item.optJSONArray("children")?.let { children ->
            (0 until children.length()).mapNotNull { children.optJSONObject(it) }.map(::creditNode)
        }.orEmpty(),
    )

    // ── 学业课程 ──────────────────────────────────

    fun academicCourses(json: JSONObject): AcademicCourseList =
        academicCourses(json.optJSONArray("courses") ?: json.optJSONArray("items") ?: JSONArray())

    fun academicCourses(array: JSONArray): AcademicCourseList {
        var passed = 0
        val courses = (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val score = item.text("cj", "CJ", "bfzcj", "BFZCJ")
            val state = item.text("kczt", "KCZT")
            val isPassed = state == "1" || (score.isNotBlank() && score != "未开放" && score.toDoubleOrNull()?.let { it >= 60 } != false)
            if (isPassed) passed++
            AcademicCourse(
                code = item.text("kch", "KCH", "kch_id"),
                name = item.text("kcmc", "KCMC"),
                credit = item.text("xf", "XF"),
                score = score,
                point = item.text("jd", "JD"),
                semester = listOf(item.text("xnmc", "XNMC"), item.text("xqmmc", "XQMMC"))
                    .filter { it.isNotBlank() }.joinToString(" "),
                nature = item.text("kcxz", "KCXZ", "KCXZMC"),
                category = item.text("kclb", "KCLB", "KCLBMC"),
                passed = isPassed,
            )
        }
        return AcademicCourseList(courses, passed)
    }

    // ── 学业预警 ──────────────────────────────────

    fun academicWarning(json: JSONObject): List<WarningCategory> {
        val array = json.optJSONArray("items") ?: json.optJSONArray("list") ?: JSONArray()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val courses = item.optJSONArray("kcList") ?: item.optJSONArray("kclist") ?: JSONArray()
            WarningCategory(
                name = item.text("xfyqjdmc", "fxfyqjdMc", "fxfyqjdmc", "name")
                    .ifBlank { "预警 ${index + 1}" },
                requiredCredit = item.text("yqzdxf", "required_credits"),
                courses = (0 until courses.length()).mapNotNull { row ->
                    courses.optJSONObject(row)?.let { course ->
                        val score = course.text("bfzcj", "cj", "CJ")
                        WarningCourse(
                            name = course.text("kcmc", "KCMC"),
                            credit = course.text("xf", "XF"),
                            score = score,
                            semester = course.text("xnmc", "XNMC"),
                            status = when {
                                course.text("tdbj", "TDBJ") == "1" -> "退课"
                                score.isBlank() -> "未修"
                                score.toDoubleOrNull()?.let { it >= 60 } == true -> "通过"
                                else -> "不及格"
                            },
                        )
                    }
                },
            )
        }
    }

    // ── 重修 ──────────────────────────────────────

    fun retakePage(json: JSONObject): RetakePage {
        val array = json.optJSONArray("items") ?: JSONArray()
        val items = (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            RetakeCourse(
                code = item.text("kch", "KCH", "kch_id"),
                name = item.text("kcmc", "KCMC"),
                department = item.text("kkbmmc", "KKBMMC", "kkbm"),
                category = item.text("kclbmc", "KCLBMC", "kclb"),
                credit = item.text("xf", "XF"),
                teacher = item.text("jsxm", "JSXM", "jsxx"),
                time = item.text("sksj", "SKSJ"),
                place = item.text("skdd", "SKDD", "jxdd"),
                year = item.text("cxxnmc", "CXXNMC", "cxxnm", "CXXNM", "xnm", "XNM"),
                term = item.text("cxxqmc", "CXXQMC", "cxxqm", "CXXQM", "xqmmc", "XQMMC", "xqm", "XQM"),
                status = item.text("cxzt", "CXZT"),
            )
        }
        return RetakePage(items, json.optInt("total", json.optInt("totalResult", items.size)))
    }

    /** 从重修页面的下拉框取筛选值；教务助手没有这组选项，返回空由页面从数据里归纳。 */
    fun retakeOptions(html: String): RetakeOptions = RetakeOptions(
        years = selects(html, "xnm", "cxxnm"),
        terms = selects(html, "xqm", "cxxqm"),
        departments = selects(html, "kkbm_id"),
        categories = selects(html, "kclbdm"),
    )

    // ── 教学计划 ──────────────────────────────────

    private val COURSE_LABELS = mapOf(
        "kch" to "课程号", "kcmc" to "课程名称", "kclb" to "课程类别", "kclx" to "课程类型",
        "kcsx" to "课程性质", "xf" to "学分", "zxs" to "周学时", "zxss" to "总学时",
        "llss" to "理论学时", "sjss" to "实践学时", "syxs" to "实验学时", "sxss" to "上机学时",
        "khfs" to "考核方式", "ksfs" to "考试方式", "kkbm" to "开课部门",
        "kkbmmc" to "开课部门", "jyxdxnm" to "教学年度", "jyxdxqm" to "教学学期",
        "kknj" to "开课年级", "xqmc" to "校区", "zyfx" to "专业方向",
        "sfxwkc" to "是否学位课程", "sfbx" to "是否必修", "sfxx" to "是否选修",
        "sxbj" to "是否限选", "sfyjkc" to "是否预置课程", "bz" to "备注",
    )

    fun teachingPlans(json: JSONObject): List<TeachingPlanItem> {
        val array = json.optJSONArray("items") ?: JSONArray()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.text("jxzxjhxx_id", "JXZXJHXX_ID", "WID", "wid")
            if (id.isBlank()) return@mapNotNull null
            TeachingPlanItem(
                id = id,
                major = item.text("zymc", "ZYMC"),
                majorNo = item.text("zyh", "ZYH"),
                grade = item.text("njmc", "NJMC"),
                years = item.text("xz", "XZ"),
                courseCount = item.text("kcs", "KCS"),
                category = item.text("dlbs", "DLBS"),
                trainingForm = item.text("bjgs", "BJGS"),
                archived = item.text("sfgazy", "SFGAZY"),
                planYearName = item.text("jhxnmc", "JHXNMC", "jhnxmc", "JHXNMC"),
            )
        }
    }

    fun teachingPlanCourses(json: JSONObject): List<TeachingPlanCourse> {
        val array = json.optJSONArray("items") ?: JSONArray()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val known = setOf(
                "kch", "kcmc", "xf", "kcsx", "kclb", "kkbm", "kkbmmc",
                "jyxdxnm", "jyxdxqm", "kclx", "zxs", "zxss",
                "sfbx", "sfxx", "sxbj", "sfxwkc", "sfzyhxkc", "xdyqjd",
                "llss", "sjss", "syxs", "sxss", "yxxdxnm", "yxxdxqm",
            )
            val extras = item.keys().asSequence()
                .map { it to it.lowercase() }
                .filter { (_, key) -> key !in known && key in COURSE_LABELS }
                .mapNotNull { (original, key) ->
                    item.text(original).takeIf { it.isNotBlank() }?.let { COURSE_LABELS.getValue(key) to it }
                }
                .distinctBy { it.first }
                .toList()
            TeachingPlanCourse(
                code = item.text("kch", "KCH"),
                name = item.text("kcmc", "KCMC"),
                credit = item.text("xf", "XF"),
                nature = item.text("kcsx", "KCSX"),
                category = item.text("kclb", "KCLB"),
                department = item.text("kkbmmc", "KKBMMC", "kkbm", "KKBM"),
                // 教学年度/学期即建议修读学年/学期。
                year = item.text("jyxdxnm", "JYXDXNM"),
                term = item.text("jyxdxqm", "JYXDXQM"),
                extras = extras,
                required = item.flag("sfbx", "SFBX"),
                elective = item.flag("sfxx", "SFXX"),
                limited = item.flag("sxbj", "SXBJ"),
                degreeCourse = item.flag("sfxwkc", "SFXWKC"),
                majorCore = item.flag("sfzyhxkc", "SFZYHXKC"),
                requirementNode = item.text("xdyqjd", "XDYQJD"),
                totalHours = item.text("zxss", "ZXSS"),
                theoryHours = item.text("llss", "LLSS"),
                practiceHours = item.text("sjss", "SJSS"),
                experimentHours = item.text("syxs", "SYXS"),
                computerHours = item.text("sxss", "SXSS"),
                allowedYear = item.text("yxxdxnm", "YXXDXNM"),
                allowedTerm = item.text("yxxdxqm", "YXXDXQM"),
            )
        }
    }

    // ── 教材 ──────────────────────────────────────

    fun textbooks(json: JSONObject): TextbookPage {
        val array = json.optJSONArray("items") ?: JSONArray()
        val items = (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            TextbookItem(
                name = item.text("jcmc", "JCMC"),
                author = item.text("jczz", "JCZZ"),
                publisher = item.text("cbs", "CBS"),
                edition = item.text("bbh", "BBH"),
                isbn = item.text("isbn", "ISBN"),
                price = item.text("price", "PRICE", "zkprice", "ZKPRICE"),
                course = item.text("kcmc", "KCMC"),
                year = item.text("xnm", "XNM"),
                term = item.text("xqm", "XQM"),
                selected = item.text("xkzt", "XKZT", "ydzt", "YDZT"),
            )
        }
        return TextbookPage(items, json.optInt("total", json.optInt("totalResult", items.size)))
    }

    fun textbookOptions(html: String): TextbookOptions = TextbookOptions(
        years = selects(html, "xnm"),
        terms = selects(html, "xqm"),
    )

    /**
     * 教材预订页（xsxk/tjxkyzb_cxXkResultTjxkYzb.html）自身的学年/学期下拉是 xkxnm/xkxqm；
     * 旧页面或教材明细页仍可能是 xnm/xqm，按顺序兼容。
     */
    fun textbookOrderOptions(html: String): TextbookOptions = TextbookOptions(
        years = selects(html, "xkxnm", "xnm"),
        terms = selects(html, "xkxqm", "xqm"),
    )

    // ── 个人信息 ──────────────────────────────────

    private val PROFILE_GROUPS = listOf(
        "学籍信息" to listOf("学号", "姓名", "性别", "出生", "民族", "政治", "身份证", "籍贯", "入学", "学制", "培养层次", "学生类别"),
        "院系专业" to listOf("学院", "系", "专业", "方向", "年级", "班级", "校区", "教学点"),
        "联系方式" to listOf("电话", "手机", "邮箱", "地址", "邮编", "微信"),
    )

    private val LABEL = Regex("""<label[^>]*>\s*(.+?)\s*</label>""", RegexOption.DOT_MATCHES_ALL)
    private val STATIC_VALUE = Regex("""<p\s+class="form-control-static">\s*(.*?)\s*</p>""", RegexOption.DOT_MATCHES_ALL)
    private val FORM_CONTROL = Regex("""<(select|input)\b""", RegexOption.IGNORE_CASE)
    private val TAG = Regex("<[^>]+>")

    /** 官方学生信息页：每个 label 后面紧跟的 p.form-control-static 就是字段值。 */
    fun studentProfileFromHtml(html: String): StudentProfile {
        val fields = mutableListOf<Pair<String, String>>()
        for (match in LABEL.findAll(html)) {
            var label = TAG.replace(match.groupValues[1], "").trim().trimEnd('：', ':')
            if (label.isBlank() || label.startsWith("_")) continue
            val after = html.substring(match.range.last + 1).take(500)
            val value = STATIC_VALUE.find(after) ?: continue
            val control = FORM_CONTROL.find(after)
            if (control != null && control.range.first < value.range.first) continue
            val text = TAG.replace(value.groupValues[1], "").replace("&nbsp;", " ").trim()
            if (text.isBlank() || fields.any { it.first == label }) continue
            fields += label to text
        }
        return groupProfile(fields)
    }

    fun studentProfile(json: JSONObject): StudentProfile {
        val info = json.optJSONObject("info") ?: JSONObject()
        val fields = info.keys().asSequence().mapNotNull { key ->
            val value = info.opt(key)?.toString()?.trim().orEmpty()
            if (value.isBlank() || value == "null" || key.startsWith("_")) return@mapNotNull null
            val label = key.trim()
            // 隐藏域里的代码字段不是给学生看的。
            if (label.length <= 4 && label.all { it in 'a'..'z' || it in 'A'..'Z' || it == '_' || it in '0'..'9' }) {
                return@mapNotNull null
            }
            label to value
        }.toList()
        return groupProfile(fields)
    }

    private fun groupProfile(fields: List<Pair<String, String>>): StudentProfile {
        val profileFields = fields.map { (label, value) ->
            ProfileField(label, if (label.contains("学号")) maskId(value) else value)
        }
        val grouped = PROFILE_GROUPS.map { (title, keywords) ->
            ProfileGroup(title, profileFields.filter { field -> keywords.any { field.label.contains(it) } })
        } + ProfileGroup(
            "其它",
            profileFields.filter { field -> PROFILE_GROUPS.none { (_, k) -> k.any { field.label.contains(it) } } },
        )
        return StudentProfile(grouped.filter { it.fields.isNotEmpty() })
    }

    /** 学号只留前 4 位和后 4 位，中间用星号代替。 */
    fun maskId(value: String): String {
        val text = value.trim()
        if (text.length <= 8) return text
        return text.take(4) + "*".repeat(text.length - 8) + text.takeLast(4)
    }

    // ── 下拉框 ────────────────────────────────────

    private val OPTION = Regex("""<option\s+value="([^"]*)"([^>]*)>\s*(.*?)\s*</option>""", RegexOption.DOT_MATCHES_ALL)

    fun selects(html: String, vararg names: String): List<SelectOption> {
        for (name in names) {
            val block = Regex("""<select[^>]*name="$name"[^>]*>(.*?)</select>""", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.get(1) ?: continue
            // 空 value 的「全部」由页面自己的筛选芯片表示，不混进选项里。
            val options = OPTION.findAll(block).mapNotNull { match ->
                val value = match.groupValues[1]
                if (value.isBlank()) return@mapNotNull null
                val label = match.groupValues[3].replace(Regex("<[^>]+>"), "").trim()
                SelectOption(value, label.ifBlank { value })
            }.toList()
            if (options.isNotEmpty()) return options
        }
        return emptyList()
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

    /** 兼容 1/0、是/否、true/false；空值返回 null，表示来源没有给这个标记。 */
    private fun JSONObject.flag(vararg keys: String): Boolean? = when (text(*keys).lowercase()) {
        "1", "是", "true", "y" -> true
        "0", "否", "false", "n" -> false
        else -> null
    }
}
