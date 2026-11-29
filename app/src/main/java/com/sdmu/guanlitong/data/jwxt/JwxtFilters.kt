package com.sdmu.guanlitong.data.jwxt

/**
 * 重修与教材两页的筛选规则。
 *
 * 来源提供了服务端下拉选项时，选中值直接作为接口参数，列表以服务端结果为准；
 * 没有选项时（抢课助手）用已加载数据的显示值做本地筛选，绝不把显示值当代码发给服务端。
 */
object JwxtFilters {

    /** 一次重修查询真正要发给服务端的四个参数。 */
    data class RetakeQuery(
        val year: String,
        val term: String,
        val department: String,
        val category: String,
    )

    /**
     * 页面筛选值到服务端参数的映射：某个维度没有服务端选项时一律传空，
     * 该维度只在本地按显示值过滤。首次查询和加载更多都必须走这里。
     */
    fun retakeQuery(
        year: String,
        term: String,
        department: String,
        category: String,
        options: RetakeOptions,
    ): RetakeQuery = RetakeQuery(
        year = if (options.years.isNotEmpty()) year else "",
        term = if (options.terms.isNotEmpty()) term else "",
        department = if (options.departments.isNotEmpty()) department else "",
        category = if (options.categories.isNotEmpty()) category else "",
    )


    fun retakeYears(options: RetakeOptions, items: List<RetakeCourse>): List<SelectOption> =
        options.years.ifEmpty {
            items.map { it.year }.distinct().filter { it.isNotBlank() }.map { SelectOption(it, it) }
        }

    fun retakeTerms(options: RetakeOptions, items: List<RetakeCourse>): List<SelectOption> =
        options.terms.ifEmpty {
            items.map { it.term }.distinct().filter { it.isNotBlank() }.map { SelectOption(it, it) }
        }

    fun retakeDepartments(options: RetakeOptions, items: List<RetakeCourse>): List<SelectOption> =
        options.departments.ifEmpty {
            items.map { it.department }.distinct().filter { it.isNotBlank() }.map { SelectOption(it, it) }
        }

    fun retakeCategories(options: RetakeOptions, items: List<RetakeCourse>): List<SelectOption> =
        options.categories.ifEmpty {
            items.map { it.category }.distinct().filter { it.isNotBlank() }.map { SelectOption(it, it) }
        }

    fun retakeMatches(
        course: RetakeCourse,
        year: String,
        term: String,
        department: String,
        category: String,
        options: RetakeOptions,
    ): Boolean =
        (year.isBlank() || options.years.isNotEmpty() || course.year == year) &&
            (term.isBlank() || options.terms.isNotEmpty() || course.term == term) &&
            (department.isBlank() || options.departments.isNotEmpty() || course.department == department) &&
            (category.isBlank() || options.categories.isNotEmpty() || course.category == category)

    fun textbookYears(options: TextbookOptions, items: List<TextbookItem>): List<SelectOption> =
        options.years.ifEmpty {
            items.map { it.year }.distinct().filter { it.isNotBlank() }.map { SelectOption(it, it) }
        }

    fun textbookTerms(options: TextbookOptions, items: List<TextbookItem>): List<SelectOption> =
        options.terms.ifEmpty {
            items.map { it.term }.distinct().filter { it.isNotBlank() }.map { SelectOption(it, it) }
        }

    fun textbookMatches(
        item: TextbookItem,
        year: String,
        term: String,
        status: String,
        options: TextbookOptions,
    ): Boolean =
        (year.isBlank() || options.years.isNotEmpty() || item.year == year) &&
            (term.isBlank() || options.terms.isNotEmpty() || item.term == term) &&
            when (status) {
                "1" -> item.selected.contains("已选") || item.selected == "1"
                "0" -> item.selected.contains("未选") || item.selected == "0"
                else -> true
            }

    /** 加载更多只看服务端是否还有数据，和本地筛选后是否为空无关。 */
    fun canLoadMore(loaded: Int, total: Int): Boolean = loaded < total
}
