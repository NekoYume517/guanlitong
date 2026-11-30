package com.sdmu.guanlitong.data.jwxt

/** 从个人信息里提取出的专业信息，只用于定位执行计划，不写入磁盘。 */
data class StudentMajor(
    val code: String,
    val name: String,
    val grade: String,
)

/**
 * 教学计划页的纯逻辑：从个人信息找「我的专业」计划、按学期和关键词筛课程。
 * 不联网、不读偏好，全部可以用虚构数据做 JVM 测试。
 */
object JwxtTeachingPlanTools {

    /** 与两个数据源客户端的默认每页条数一致。 */
    const val PLAN_PAGE_SIZE = 100

    /** 最多扫 20 页（2000 条），避免接口异常时分页死循环。 */
    const val MAX_PLAN_PAGES = 20

    /** 全量扫描结果；[complete] 为 false 表示还有页没扫到，不能据此判定「没有」。 */
    data class PlanScan(
        val plans: List<TeachingPlanItem>,
        val complete: Boolean,
    )

    /**
     * 逐页取完执行计划：按 id 去重、短页即认为到底、整页没有新条目视为重复页并停止。
     * 达到页数上界仍未到底时返回 complete=false，调用方不能无条件报「未找到」。
     */
    suspend fun scanAllPlans(fetch: suspend (page: Int) -> List<TeachingPlanItem>): PlanScan {
        val seen = LinkedHashMap<String, TeachingPlanItem>()
        var complete = false
        for (page in 1..MAX_PLAN_PAGES) {
            val pageItems = fetch(page)
            val before = seen.size
            pageItems.forEach { seen.putIfAbsent(it.id, it) }
            if (pageItems.size < PLAN_PAGE_SIZE) {
                complete = true
                break
            }
            // 整页都是重复条目：接口没有翻页能力或返回了同一页，继续扫没有意义。
            if (seen.size == before) break
        }
        return PlanScan(seen.values.toList(), complete)
    }

    /** 个人信息里可能出现的标签：优先精确匹配，其次包含。 */
    fun majorFrom(profile: StudentProfile): StudentMajor {
        val fields = profile.groups.flatMap { it.fields }
        fun valueOf(exact: String, contains: String? = null): String {
            fields.firstOrNull { it.label.trim() == exact }?.let { return it.value.trim() }
            if (contains != null) {
                fields.firstOrNull { it.label.contains(contains) }?.let { return it.value.trim() }
            }
            return ""
        }
        val code = valueOf("专业代码").ifBlank {
            fields.firstOrNull { it.label.contains("专业") && it.label.contains("代码") }
                ?.value?.trim().orEmpty()
        }
        val name = valueOf("专业").ifBlank {
            fields.firstOrNull {
                it.label.contains("专业") &&
                    !it.label.contains("代码") && !it.label.contains("方向")
            }?.value?.trim().orEmpty()
        }
        val grade = valueOf("年级").ifBlank {
            fields.firstOrNull { it.label.contains("年级") }?.value?.trim().orEmpty()
        }
        return StudentMajor(code, name, grade)
    }

    /**
     * 找当前学生的执行计划：
     * 1. 专业代码完全一致；
     * 2. 专业名（去括号、去空白后）完全一致且年级一致；
     * 3. 专业名互相包含（同样去括号后比较）。
     * 多个候选时优先年级一致的，否则取第一个；都不符合返回 null。
     */
    fun findOwnPlan(plans: List<TeachingPlanItem>, profile: StudentProfile): TeachingPlanItem? {
        if (plans.isEmpty()) return null
        val major = majorFrom(profile)
        val code = major.code.trim()
        val name = normalizeMajor(major.name)
        val grade = major.grade.trim()
        fun pick(candidates: List<TeachingPlanItem>): TeachingPlanItem? =
            candidates.firstOrNull { grade.isNotBlank() && it.grade.trim() == grade }
                ?: candidates.firstOrNull()

        if (code.isNotBlank()) {
            pick(plans.filter { it.majorNo.trim() == code })?.let { return it }
        }
        if (name.isNotBlank()) {
            pick(
                plans.filter {
                    normalizeMajor(it.major) == name &&
                        (grade.isBlank() || it.grade.trim() == grade)
                },
            )?.let { return it }
            pick(
                plans.filter { plan ->
                    val planName = normalizeMajor(plan.major)
                    planName.isNotBlank() && (planName.contains(name) || name.contains(planName))
                },
            )?.let { return it }
        }
        return null
    }

    /** 计划列表搜索：专业名、专业代码、年级、课程数、类别任一包含关键词。 */
    fun matchesPlanQuery(plan: TeachingPlanItem, query: String): Boolean {
        val keyword = query.trim()
        if (keyword.isEmpty()) return true
        return listOf(plan.major, plan.majorNo, plan.grade, plan.courseCount, plan.category)
            .any { it.contains(keyword, ignoreCase = true) }
    }

    /** 按「学年|学期」键筛课程；空值表示全部学期。 */
    fun coursesInSemester(
        courses: List<TeachingPlanCourse>,
        selected: String,
    ): List<TeachingPlanCourse> = if (selected.isBlank()) courses else courses.filter {
        JwxtSemesters.key(it.year, it.term) == selected
    }

    /** 课程搜索：课程名、课程号、开课部门任一包含关键词。 */
    fun matchesCourseQuery(course: TeachingPlanCourse, query: String): Boolean {
        val keyword = query.trim()
        if (keyword.isEmpty()) return true
        return course.name.contains(keyword, ignoreCase = true) ||
            course.code.contains(keyword, ignoreCase = true) ||
            course.department.contains(keyword, ignoreCase = true)
    }

    /** 去掉括号内容与空白，处理「信息管理与信息系统（本科）」这类写法。 */
    internal fun normalizeMajor(value: String): String {
        var text = value.trim()
        text = text.replace(Regex("""[（(【\[].*?[）)】\]]"""), "")
        return text.replace(Regex("""\s+"""), "")
    }
}
