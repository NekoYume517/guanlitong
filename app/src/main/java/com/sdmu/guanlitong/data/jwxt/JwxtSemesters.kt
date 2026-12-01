package com.sdmu.guanlitong.data.jwxt

/**
 * 学期筛选的公共规则。
 *
 * 两类页面共用：
 * - 数据里带显示名（考试、成绩、重修）的，按显示值本地筛；
 * - 接口支持学年/学期参数的（课表、教材预订），选中值由 [key] 编成「学年|学期」，
 *   只有真实代码才作为接口参数，显示文本绝不发出去。
 */
object JwxtSemesters {

    const val ALL = ""

    /** 拼接显示名：去掉空项和重复项，例如「2025-2026学年 第一学期」。 */
    fun label(vararg parts: String): String = parts.map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString(" ")

    /** 从若干条数据的学期显示值生成选项，保持首次出现的顺序。 */
    fun optionsFrom(values: List<String>): List<SelectOption> = values
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .map { SelectOption(it, it) }

    /**
     * 课表这类需要学年、学期两个代码的页面：把两份下拉选项组合成「学年|学期」。
     * 任意一份为空就不给选项，交由页面隐藏 tabs。
     */
    fun optionsOf(years: List<SelectOption>, terms: List<SelectOption>): List<SelectOption> {
        if (years.isEmpty() || terms.isEmpty()) return emptyList()
        return years.flatMap { year ->
            terms.map { term ->
                val value = key(year.value, term.value)
                // 显示名统一按代码格式化，避免「2026-2027 第二学期」缺「学年」或重复拼接。
                SelectOption(value, format(value))
            }
        }.distinctBy { it.value }
    }

    /** 由学年、学期代码编成选中值；两者皆空表示「全部」。 */
    fun key(year: String, term: String): String =
        if (year.isBlank() && term.isBlank()) ALL else "$year|$term"

    /** 选中值拆回学年、学期代码。 */
    fun query(selected: String): Pair<String, String> {
        if (selected.isBlank()) return "" to ""
        val parts = selected.split("|", limit = 2)
        return parts.getOrElse(0) { "" } to parts.getOrElse(1) { "" }
    }

    /**
     * 刷新后保留选中项：新数据不再包含该学期时仍补一个 chip，
     * 不让用户的选择在刷新后凭空消失。
     *
     * [selectedLabel] 用于没有对应选项时显示的名字；不传时，显示值原样用，
     * 「学年|学期」这类内部 key 一律显示成「所选学期」，不把 key 露给用户。
     */
    fun tabs(
        options: List<SelectOption>,
        selected: String,
        selectedLabel: String = "",
    ): List<SelectOption> {
        if (selected.isBlank() || options.any { it.value == selected }) return options
        val label = selectedLabel.ifBlank {
            if (selected.contains("|")) "所选学期" else selected
        }
        return options + SelectOption(selected, label)
    }

    /**
     * 课表这类会按学期重新请求的页面：新响应的选项非空就以新选项为准并保留旧选项里新响应没有的项，
     * 新响应为空时保留已有选项，避免切到历史学期后 tabs 消失、回不到其他学期。
     */
    fun mergeOptions(old: List<SelectOption>, new: List<SelectOption>): List<SelectOption> =
        if (new.isEmpty()) old else (new + old).distinctBy { it.value }

    // ── 显示名 ──────────────────────────────────────

    /** 学期代码：3/12 已在 jwxt_api.py 核实；教学计划里的 1/2 是同样的含义。 */
    private val TERM_NAMES = mapOf(
        "1" to "第一学期",
        "2" to "第二学期",
        "3" to "第一学期",
        "12" to "第二学期",
    )
    private val ACADEMIC_YEAR = Regex("""^(\d{4})$""")
    private val YEAR_RANGE = Regex("""^(\d{4})-(\d{4})$""")
    private val READABLE = Regex("""(学年|学期)""")
    private val DISPLAY_YEAR = Regex("""\d{4}-\d{4}学年""")

    /**
     * 学期显示名：
     * - 传入的 label 已是「2026-2027学年 第一学期」这类可读名称时原样使用，不重复拼接；
     * - 只有代码时按学年区间和学期代码格式化；
     * - 未知代码不猜，回退原始值。
     */
    fun format(value: String, label: String = ""): String {
        val key = value.trim()
        val given = label.trim()
        if (given.isNotBlank() && given != key && READABLE.containsMatchIn(given)) return given
        if (key.isBlank()) return given
        if (READABLE.containsMatchIn(key)) return key
        val parts = key.split("|", limit = 2)
        if (parts.size != 2) return key
        val year = formatYear(parts[0].trim()) ?: return key
        val term = formatTerm(parts[1].trim()) ?: return key
        return listOf(year, term).filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun formatYear(code: String): String? = when {
        ACADEMIC_YEAR.matches(code) -> "${code}-${code.toInt() + 1}学年"
        YEAR_RANGE.matches(code) -> "${code}学年"
        code.isBlank() -> ""
        else -> null
    }

    /** 单个学期的显示名，课程条目里只显示「第一学期」而不带学年。 */
    fun termLabel(code: String): String = formatTerm(code.trim()).orEmpty().ifBlank { code.trim() }

    private fun formatTerm(code: String): String? = when {
        TERM_NAMES[code] != null -> TERM_NAMES[code]
        code.isBlank() -> ""
        READABLE.containsMatchIn(code) -> code
        else -> null
    }

    /** 控件上显示的当前选择：空值用 [allLabel]，能匹配选项就用选项的显示名，否则格式化选中值。 */
    fun selectedDisplay(selected: String, options: List<SelectOption>, allLabel: String): String {
        if (selected.isBlank()) return allLabel
        val option = options.firstOrNull { it.value == selected }
        return if (option != null) format(option.value, option.label) else format(selected)
    }

    /** 选项按学年分组，保持出现顺序；无法识别学年的归到「其他」。 */
    fun groupByYear(options: List<SelectOption>): List<Pair<String, List<SelectOption>>> {
        val grouped = LinkedHashMap<String, MutableList<SelectOption>>()
        options.forEach { option ->
            val display = format(option.value, option.label)
            val year = DISPLAY_YEAR.find(display)?.value ?: "其他"
            grouped.getOrPut(year) { mutableListOf() } += SelectOption(option.value, display)
        }
        return grouped.map { it.key to it.value.toList() }
    }

    /** 选项为空时，只有课表这种「跟随当前学期」的页面仍显示控件。 */
    fun shouldShow(options: List<SelectOption>, showAllWhenEmpty: Boolean): Boolean =
        options.isNotEmpty() || showAllWhenEmpty

    // ── 当前学期 ────────────────────────────────────

    /**
     * 当前学期的代码：8 月至次年 1 月是当年秋季学期（第一学期），
     * 2 至 7 月是上一学年第二学期。1 月仍算上一学年的第一学期。
     */
    fun currentKey(
        today: java.time.LocalDate = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")),
    ): String {
        val month = today.monthValue
        return when {
            month >= 8 -> key(today.year.toString(), "3")
            month == 1 -> key((today.year - 1).toString(), "3")
            else -> key((today.year - 1).toString(), "12")
        }
    }

    /** 当前学期同时接受代码 key（2026|3）和显示值（2026-2027学年 第一学期），未知值不乱标。 */
    fun matchesCurrent(value: String, label: String, currentKey: String): Boolean {
        if (currentKey.isBlank()) return false
        if (value.trim() == currentKey) return true
        return format(value, label) == format(currentKey)
    }

    /**
     * 底部面板的选项：课表这种「空值=当前学期」的页面不 show 空白行，
     * 改为把当前学期作为真实行呈现；选项里没有当前学期时补一行。
     * 其它页面保留自己的「全部学期」行（由界面单独渲染），这里只返回原选项。
     */
    fun sheetOptions(
        options: List<SelectOption>,
        currentKey: String,
        allIsCurrent: Boolean,
    ): List<SelectOption> {
        if (!allIsCurrent) return options
        if (currentKey.isBlank()) return options
        if (options.any { matchesCurrent(it.value, it.label, currentKey) }) return options
        return options + SelectOption(currentKey, format(currentKey))
    }
}
