package com.sdmu.guanlitong.data.jwxt

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 学期筛选的纯逻辑：标签、选项、代码与显示值、刷新后保留选中项；不连网。 */
class JwxtSemestersTest {

    @Test fun labelSkipsBlankAndDuplicateParts() {
        assertEquals("2025-2026学年 第一学期", JwxtSemesters.label("2025-2026学年", "第一学期"))
        assertEquals("第一学期", JwxtSemesters.label("", "第一学期", "第一学期"))
        assertEquals("", JwxtSemesters.label("", " "))
    }

    @Test fun optionsFromKeepsFirstSeenOrder() {
        val options = JwxtSemesters.optionsFrom(listOf("第一学期", "", "第二学期", "第一学期"))
        assertEquals(listOf("第一学期", "第二学期"), options.map { it.value })
        assertTrue(options.all { it.value == it.label })
    }

    @Test fun keyAndQueryRoundTrip() {
        assertEquals("2025|12", JwxtSemesters.key("2025", "12"))
        assertEquals("" to "", JwxtSemesters.query(JwxtSemesters.key("", "")))
        assertEquals("2025" to "12", JwxtSemesters.query("2025|12"))
        assertEquals("" to "12", JwxtSemesters.query("|12"))
        assertEquals("2025" to "", JwxtSemesters.query("2025|"))
    }

    @Test fun selectedTabSurvivesARefreshWithoutThatSemester() {
        val options = listOf(SelectOption("2025|3", "2025-2026 第一学期"))
        val kept = JwxtSemesters.tabs(options, "2024|12")
        assertEquals(2, kept.size)
        assertEquals("2024|12", kept.last().value)
        // 选中项仍存在于选项里时不会重复追加。
        assertEquals(options, JwxtSemesters.tabs(options, "2025|3"))
    }

    @Test fun missingSelectionNeverShowsAnInternalCode() {
        val options = listOf(SelectOption("2025|3", "2025-2026 第一学期"))
        // 代码形式的选中值不把「2024|12」这种内部 key 露给用户。
        assertEquals("所选学期", JwxtSemesters.tabs(options, "2024|12").last().label)
        // 显示值本身可读，就原样用。
        assertEquals("2024-2025学年 第二学期", JwxtSemesters.tabs(options, "2024-2025学年 第二学期").last().label)
        // 调用方给出名字时优先用它。
        assertEquals(
            "上一学年",
            JwxtSemesters.tabs(options, "2024|12", selectedLabel = "上一学年").last().label,
        )
    }

    @Test fun emptySelectedValueMeansTheCurrentSemesterSlot() {
        // 课表用空值表示「跟随接口的当前学期」，组件把它渲染成「本学期」那颗 chip。
        assertEquals("", JwxtSemesters.ALL)
        assertEquals("2025|3", JwxtSemesters.key("2025", "3"))
    }

    @Test fun emptyNewOptionsKeepTheExistingOnesSoTheUserCanSwitchBack() {
        val existing = listOf(
            SelectOption("2025|3", "2025-2026 第一学期"),
            SelectOption("2024|12", "2024-2025 第二学期"),
        )
        // 历史学期响应没带选项：保留已有选项，不能只剩一个空壳页面。
        assertEquals(existing, JwxtSemesters.mergeOptions(existing, emptyList()))
    }

    @Test fun nonEmptyNewOptionsMergeAndKeepOldOnlyEntries() {
        val existing = listOf(
            SelectOption("2025|3", "2025-2026 第一学期"),
            SelectOption("2024|12", "2024-2025 第二学期"),
        )
        val incoming = listOf(
            SelectOption("2025|3", "2025-2026 第一学期（新）"),
            SelectOption("2023|3", "2023-2024 第一学期"),
        )
        val merged = JwxtSemesters.mergeOptions(existing, incoming)
        assertEquals(listOf("2025|3", "2023|3", "2024|12"), merged.map { it.value })
        // 同 value 以新响应的显示名为准。
        assertEquals("2025-2026 第一学期（新）", merged.first().label)
    }

    @Test fun timetableOptionsCombineYearAndTermCodes() {
        val options = JwxtSemesters.optionsOf(
            listOf(SelectOption("2025", "2025-2026"), SelectOption("2024", "2024-2025")),
            listOf(SelectOption("3", "第一学期"), SelectOption("12", "第二学期")),
        )
        assertEquals(4, options.size)
        assertEquals("2025|3", options.first().value)
        // 显示名统一补上「学年」，面板里不会出现半截名称。
        assertEquals("2025-2026学年 第一学期", options.first().label)
        // 任一份下拉为空就不提供选项，页面据此隐藏 tabs。
        assertTrue(JwxtSemesters.optionsOf(emptyList(), listOf(SelectOption("3", "第一学期"))).isEmpty())
    }

    @Test fun examItemsParseSemesterFromDisplayThenCodes() {
        val root = JSONObject(
            """{"items":[
                {"kcmc":"高等数学","kssj":"2026-01-05 09:00~11:00","xnmc":"2025-2026学年","xqmmc":"第一学期"},
                {"kcmc":"大学英语","kssj":"2026-06-20 09:00~11:00","xnm":"2025","xqm":"12"},
                {"kcmc":"没有学期信息","kssj":"2026-06-21 09:00~11:00"}]}""",
        )
        val exams = parseExamItems(root)
        assertEquals("2025-2026学年 第一学期", exams[0].semester)
        assertEquals("2025-2026学年 第二学期", exams[1].semester)
        assertEquals("", exams[2].semester)
        // 没有学期信息的条目不会被塞进某个学期。
        assertEquals(
            listOf("2025-2026学年 第一学期", "2025-2026学年 第二学期"),
            JwxtSemesters.optionsFrom(exams.map { it.semester }).map { it.value },
        )
    }

    // ── 显示名 ──────────────────────────────────────

    @Test fun codesFormatIntoReadableAcademicYearAndTerm() {
        assertEquals("2026-2027学年 第一学期", JwxtSemesters.format("2026|3"))
        assertEquals("2025-2026学年 第二学期", JwxtSemesters.format("2025|12"))
        assertEquals("2026-2027学年 第一学期", JwxtSemesters.format("2026|3", label = "2026 3"))
        // 教学计划里的学期代码 1/2 与 3/12 同义。
        assertEquals("2014-2015学年 第一学期", JwxtSemesters.format("2014|1"))
        assertEquals("2014-2015学年 第二学期", JwxtSemesters.format("2014|2"))
    }

    @Test fun alreadyReadableLabelsAreNotDoubleFormatted() {
        assertEquals(
            "2026-2027学年 第一学期",
            JwxtSemesters.format("2026|3", label = "2026-2027学年 第一学期"),
        )
        // 选中值本身就是显示文本时原样使用。
        assertEquals("2025-2026学年 第二学期", JwxtSemesters.format("2025-2026学年 第二学期"))
    }

    @Test fun unknownCodesFallBackToTheRawValueWithoutGuessing() {
        assertEquals("2026|99", JwxtSemesters.format("2026|99"))
        assertEquals("2026", JwxtSemesters.format("2026"))
        assertEquals("abc|3", JwxtSemesters.format("abc|3"))
    }

    @Test fun selectedDisplayShowsFullNameAndTheAllLabel() {
        val options = listOf(
            SelectOption("2026|3", "2026 3"),
            SelectOption("2025|12", "2025-2026学年 第二学期"),
        )
        assertEquals("全部学期", JwxtSemesters.selectedDisplay("", options, "全部学期"))
        assertEquals("本学期", JwxtSemesters.selectedDisplay("", options, "本学期"))
        assertEquals("2026-2027学年 第一学期", JwxtSemesters.selectedDisplay("2026|3", options, "全部学期"))
        assertEquals("2025-2026学年 第二学期", JwxtSemesters.selectedDisplay("2025|12", options, "全部学期"))
        // 选项里没有的选中值也按规则格式化，不退化成内部 key。
        assertEquals("2024-2025学年 第一学期", JwxtSemesters.selectedDisplay("2024|3", options, "全部学期"))
    }

    @Test fun optionsGroupByAcademicYearWithFormattedNames() {
        val groups = JwxtSemesters.groupByYear(
            listOf(
                SelectOption("2026|3", "2026 3"),
                SelectOption("2026|12", "2026 12"),
                SelectOption("2025|12", "2025-2026学年 第二学期"),
                SelectOption("奇怪的学期", "奇怪的学期"),
            ),
        )
        assertEquals(listOf("2026-2027学年", "2025-2026学年", "其他"), groups.map { it.first })
        assertEquals(
            listOf("2026-2027学年 第一学期", "2026-2027学年 第二学期"),
            groups[0].second.map { it.label },
        )
        assertEquals("2025-2026学年 第二学期", groups[1].second.single().label)
    }

    // ── 当前学期 ────────────────────────────────────

    @Test fun currentSemesterFollowsTheAugustBoundary() {
        assertEquals("2026|3", JwxtSemesters.currentKey(LocalDate.of(2026, 11, 29)))
        assertEquals("2026|3", JwxtSemesters.currentKey(LocalDate.of(2026, 8, 1)))
        // 1 月仍属上一学年的第一学期。
        assertEquals("2026|3", JwxtSemesters.currentKey(LocalDate.of(2027, 1, 15)))
        // 2 至 7 月是上一学年第二学期。
        assertEquals("2026|12", JwxtSemesters.currentKey(LocalDate.of(2027, 2, 1)))
        assertEquals("2026|12", JwxtSemesters.currentKey(LocalDate.of(2027, 3, 1)))
        assertEquals("2026|12", JwxtSemesters.currentKey(LocalDate.of(2027, 7, 31)))
    }

    @Test fun currentSemesterFormatsLikeAnyOtherSemester() {
        assertEquals("2026-2027学年 第一学期", JwxtSemesters.format(JwxtSemesters.currentKey(LocalDate.of(2026, 11, 1))))
        assertEquals("2026-2027学年 第二学期", JwxtSemesters.format(JwxtSemesters.currentKey(LocalDate.of(2027, 3, 1))))
    }

    @Test fun currentSemesterMatchesBothCodeAndDisplayValue() {
        val current = "2026|3"
        assertTrue(JwxtSemesters.matchesCurrent("2026|3", "", current))
        assertTrue(JwxtSemesters.matchesCurrent("2026|3", "2026 3", current))
        assertTrue(JwxtSemesters.matchesCurrent("2026-2027学年 第一学期", "", current))
        // 未知值不乱标记。
        assertFalse(JwxtSemesters.matchesCurrent("2025|12", "", current))
        assertFalse(JwxtSemesters.matchesCurrent("奇怪的学期", "", current))
        assertFalse(JwxtSemesters.matchesCurrent("2026|3", "", ""))
    }

    @Test fun timetableSheetReplacesTheBlankRowWithTheCurrentSemester() {
        val options = listOf(
            SelectOption("2025|12", "2025-2026学年 第二学期"),
            SelectOption("2025|3", "2025-2026学年 第一学期"),
        )
        val current = "2026|3"
        // 课表：不补空白「本学期」行，而是在选项没有当前学期时补一条带圆点的真实行。
        val sheet = JwxtSemesters.sheetOptions(options, current, allIsCurrent = true)
        assertEquals(listOf("2025|12", "2025|3", "2026|3"), sheet.map { it.value })
        assertEquals("2026-2027学年 第一学期", sheet.last().label)
        // 选项已有当前学期（显示值也算）时不重复补。
        val withCurrent = options + SelectOption("2026|3", "2026-2027学年 第一学期")
        assertEquals(withCurrent, JwxtSemesters.sheetOptions(withCurrent, current, allIsCurrent = true))
        // 其它页面保留自己的「全部学期」行，这里不动选项。
        assertEquals(options, JwxtSemesters.sheetOptions(options, current, allIsCurrent = false))
    }

    @Test fun textbookSemesterControlCombinesYearAndTermCodes() {
        val options = listOf(
            SelectOption("2025", "2025-2026"),
            SelectOption("2026", "2026-2027"),
        )
        val terms = listOf(SelectOption("3", "第一学期"), SelectOption("12", "第二学期"))
        val combined = JwxtSemesters.optionsOf(options, terms)
        assertEquals(listOf("2025|3", "2025|12", "2026|3", "2026|12"), combined.map { it.value })
        assertEquals("2026-2027学年 第二学期", JwxtSemesters.selectedDisplay("2026|12", combined, "全部学期"))
        // 选「全部学期」清空学年学期。
        assertEquals("" to "", JwxtSemesters.query(JwxtSemesters.ALL))
    }

    @Test fun controlVisibilityDependsOnOptionsOrShowAll() {
        assertFalse(JwxtSemesters.shouldShow(emptyList(), showAllWhenEmpty = false))
        assertTrue(JwxtSemesters.shouldShow(emptyList(), showAllWhenEmpty = true))
        assertTrue(JwxtSemesters.shouldShow(listOf(SelectOption("2026|3", "2026 3")), false))
    }

    // ── 教材预订的学期选项 ──────────────────────────

    private fun order(
        classId: String,
        yearCode: String = "",
        termCode: String = "",
        yearLabel: String = "",
        termLabel: String = "",
    ) = TextbookOrderItem(
        classId = classId, course = classId, nature = "", teacher = "", place = "", time = "",
        orderTime = "", status = "", books = emptyList(), ordered = false,
        yearCode = yearCode, termCode = termCode, yearLabel = yearLabel, termLabel = termLabel,
    )

    @Test fun ordersPreferServerOptionsAsCodes() {
        val tabs = JwxtTextbookOrders.semesterTabs(
            items = listOf(order("J1")),
            options = TextbookOptions(
                years = listOf(SelectOption("2025", "2025-2026")),
                terms = listOf(SelectOption("3", "第一学期"), SelectOption("12", "第二学期")),
            ),
        )
        assertTrue(tabs.coded)
        assertEquals(listOf("2025|3", "2025|12"), tabs.options.map { it.value })
        assertEquals("2025-2026 第二学期", tabs.options.last().label)
    }

    @Test fun ordersFallBackToCodesInTheDataThenToDisplayValuesOnly() {
        val coded = JwxtTextbookOrders.semesterTabs(
            items = listOf(order("J1", yearCode = "2025", termCode = "12", yearLabel = "2025-2026", termLabel = "第二学期")),
            options = TextbookOptions(),
        )
        assertTrue(coded.coded)
        assertEquals(listOf("2025|12"), coded.options.map { it.value })

        val display = JwxtTextbookOrders.semesterTabs(
            items = listOf(order("J2", yearLabel = "2025-2026", termLabel = "第二学期")),
            options = TextbookOptions(),
        )
        assertFalse(display.coded)
        assertEquals(listOf("2025-2026 第二学期"), display.options.map { it.value })
    }

    @Test fun onlyCodedSelectionsBecomeServerParameters() {
        assertEquals("2025" to "12", JwxtTextbookOrders.query("2025|12", coded = true))
        // 显示值选项绝不作为 xnm/xqm 发出去。
        assertEquals("" to "", JwxtTextbookOrders.query("2025-2026 第二学期", coded = false))
        assertEquals("" to "", JwxtTextbookOrders.query("", coded = true))
    }

    @Test fun codedSelectionReliesOnTheServerFilterButDisplaySelectionFiltersLocally() {
        val item = order("J1", yearCode = "2025", termCode = "12", yearLabel = "2025-2026", termLabel = "第二学期")
        // 代码选项：服务端已经筛过，本地不再按显示值二次过滤。
        assertTrue(JwxtTextbookOrders.matches(item, status = "", semester = "2024|3", coded = true))
        // 显示值选项：按 semester 显示值本地筛。
        assertTrue(JwxtTextbookOrders.matches(item, status = "", semester = "2025-2026 第二学期", coded = false))
        assertFalse(JwxtTextbookOrders.matches(item, status = "", semester = "2025-2026 第一学期", coded = false))
    }
}
