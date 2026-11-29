package com.sdmu.guanlitong.data.jwxt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 重修与教材筛选的纯逻辑测试：服务端选项优先，没有选项时只在本地筛，不把显示值当参数发出去。 */
class JwxtFiltersTest {

    private fun retake(
        name: String,
        year: String = "2025-2026学年",
        term: String = "第一学期",
        department: String = "理学院",
        category: String = "必修",
    ) = RetakeCourse(
        code = name, name = name, department = department, category = category,
        credit = "4", teacher = "", time = "", place = "", year = year, term = term, status = "",
    )

    private fun book(
        name: String,
        year: String = "2025",
        term: String = "1",
        selected: String = "已选",
    ) = TextbookItem(
        name = name, author = "", publisher = "", edition = "", isbn = "", price = "",
        course = "", year = year, term = term, selected = selected,
    )

    @Test fun retakeFallbacksUseSeparateYearAndTermFields() {
        val items = listOf(
            retake("A", year = "2025-2026学年", term = "第一学期"),
            retake("B", year = "2025-2026学年", term = "第二学期"),
            retake("C", year = "2024-2025学年", term = "第一学期", department = "文学院"),
        )
        val options = RetakeOptions()
        assertEquals(
            listOf("2025-2026学年", "2024-2025学年"),
            JwxtFilters.retakeYears(options, items).map { it.value },
        )
        assertEquals(
            listOf("第一学期", "第二学期"),
            JwxtFilters.retakeTerms(options, items).map { it.value },
        )
        assertEquals(listOf("理学院", "文学院"), JwxtFilters.retakeDepartments(options, items).map { it.value })
        assertEquals(listOf("必修"), JwxtFilters.retakeCategories(options, items).map { it.value })
    }

    @Test fun serverOptionsWinOverDataDerivedOnes() {
        val options = RetakeOptions(
            years = listOf(SelectOption("2025", "2025-2026")),
            terms = listOf(SelectOption("12", "第二学期")),
        )
        val items = listOf(retake("A"))
        assertEquals(listOf("2025"), JwxtFilters.retakeYears(options, items).map { it.value })
        assertEquals(listOf("12"), JwxtFilters.retakeTerms(options, items).map { it.value })
    }

    @Test fun withoutServerOptionsFiltersStayLocal() {
        val options = RetakeOptions()
        val a = retake("A", year = "2025-2026学年", term = "第一学期")
        val b = retake("B", year = "2024-2025学年", term = "第二学期")
        assertTrue(JwxtFilters.retakeMatches(a, "2025-2026学年", "", "", "", options))
        assertFalse(JwxtFilters.retakeMatches(b, "2025-2026学年", "", "", "", options))
        assertTrue(JwxtFilters.retakeMatches(b, "", "第二学期", "", "", options))
        assertFalse(JwxtFilters.retakeMatches(a, "", "第二学期", "", "", options))
    }

    @Test fun withServerOptionsTheLocalYearFilterDoesNotDoubleApply() {
        val options = RetakeOptions(years = listOf(SelectOption("2025", "2025-2026")))
        // 选项存在时服务端已经按 ID 筛过，页面不能再拿显示值把结果筛空。
        val course = retake("A", year = "2025-2026学年")
        assertTrue(JwxtFilters.retakeMatches(course, "2025", "", "", "", options))
    }

    @Test fun querySendsNothingWhenTheSourceHasNoServerOptions() {
        // 抢课助手没有下拉选项：页面上的「2025-2026学年」「第一学期」「理学院」只是显示值，
        // 首次查询和加载更多都不能把它们当成 xnm/xqm/kkbm_id/kclbdm 发出去。
        val options = RetakeOptions()
        val query = JwxtFilters.retakeQuery(
            "2025-2026学年", "第一学期", "理学院", "必修", options,
        )
        assertEquals("", query.year)
        assertEquals("", query.term)
        assertEquals("", query.department)
        assertEquals("", query.category)
        // 本地筛选仍然按显示值生效。
        val course = retake("A", year = "2025-2026学年", term = "第一学期")
        assertTrue(JwxtFilters.retakeMatches(course, "2025-2026学年", "第一学期", "理学院", "必修", options))
    }

    @Test fun querySendsSelectedCodesWhenServerOptionsExist() {
        val options = RetakeOptions(
            years = listOf(SelectOption("2025", "2025-2026")),
            terms = listOf(SelectOption("12", "第二学期")),
            departments = listOf(SelectOption("D1", "理学院")),
            categories = listOf(SelectOption("01", "必修")),
        )
        val query = JwxtFilters.retakeQuery("2025", "12", "D1", "01", options)
        assertEquals("2025", query.year)
        assertEquals("12", query.term)
        assertEquals("D1", query.department)
        assertEquals("01", query.category)
    }

    @Test fun queryOnlyIncludesDimensionsThatHaveServerOptions() {
        val options = RetakeOptions(years = listOf(SelectOption("2025", "2025-2026")))
        val query = JwxtFilters.retakeQuery("2025", "第一学期", "理学院", "必修", options)
        assertEquals("2025", query.year)
        assertEquals("", query.term)
        assertEquals("", query.department)
        assertEquals("", query.category)
    }

    @Test fun textbookStatusAcceptsBothLabelsAndCodes() {
        val options = TextbookOptions()
        assertTrue(JwxtFilters.textbookMatches(book("A", selected = "已选"), "", "", "1", options))
        assertTrue(JwxtFilters.textbookMatches(book("B", selected = "未选"), "", "", "0", options))
        assertTrue(JwxtFilters.textbookMatches(book("C", selected = "1"), "", "", "1", options))
        assertTrue(JwxtFilters.textbookMatches(book("D", selected = "0"), "", "", "0", options))
        assertFalse(JwxtFilters.textbookMatches(book("E", selected = "未选"), "", "", "1", options))
        assertTrue(JwxtFilters.textbookMatches(book("F", selected = "未选"), "", "", "", options))
    }

    @Test fun textbookFallbacksUseReturnedFields() {
        val items = listOf(book("A", year = "2025", term = "1"), book("B", year = "2026", term = "12"))
        val options = TextbookOptions()
        assertEquals(listOf("2025", "2026"), JwxtFilters.textbookYears(options, items).map { it.value })
        assertEquals(listOf("1", "12"), JwxtFilters.textbookTerms(options, items).map { it.value })
    }

    @Test fun canLoadMoreDoesNotDependOnTheVisibleResult() {
        // 本地筛选把当前页筛空，但服务端还有数据时依然要能加载下一页。
        assertTrue(JwxtFilters.canLoadMore(loaded = 100, total = 240))
        assertFalse(JwxtFilters.canLoadMore(loaded = 240, total = 240))
        assertFalse(JwxtFilters.canLoadMore(loaded = 240, total = 0))
    }
}
