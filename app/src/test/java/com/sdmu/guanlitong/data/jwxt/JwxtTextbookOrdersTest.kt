package com.sdmu.guanlitong.data.jwxt

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 教材预订的请求表单、响应解析与本地筛选；虚构夹具，不连网、不发起任何真实写操作。 */
class JwxtTextbookOrdersTest {

    @Test fun queryFormMatchesTheOfficialContract() {
        val form = JwxtTextbookOrders.queryForm("2025", "12", page = 2, pageSize = 1500)
        assertEquals("2025", form["xkxnm"])
        assertEquals("12", form["xkxqm"])
        assertEquals("false", form["_search"])
        assertEquals("1500", form["queryModel.showCount"])
        assertEquals("2", form["queryModel.currentPage"])
        assertEquals(" ", form["queryModel.sortName"])
        assertEquals("asc", form["queryModel.sortOrder"])
        assertEquals("0", form["time"])
        assertTrue(form.getValue("nd").toLongOrNull() != null)
    }

    @Test fun orderFormUsesOneForOrderAndZeroForCancel() {
        assertEquals("1", JwxtTextbookOrders.orderForm("class-1", ordered = true)["jcytbj"])
        assertEquals("class-1", JwxtTextbookOrders.orderForm("class-1", ordered = true)["jxb_id"])
        assertEquals("0", JwxtTextbookOrders.orderForm("class-2", ordered = false)["jcytbj"])
    }

    @Test fun parsesOrderRowsAndSplitsBookInfo() {
        val json = JSONObject(
            """{"items":[
                {"jxb_id":"J1","kcmc":"数据结构","kcxzmc":"必修","jsxx":"王老师","jxdd":"A101",
                 "xksj":"周一 1-2 节","jcydsj":"2026-11-20 10:00","zdzt":"已订",
                 "jcxx":"数据结构/严蔚敏/清华大学出版社"},
                {"jxb_id":"J2","kcmc":"操作系统","zdzt":"未订"}],
               "total":2}""",
        )
        val page = JwxtTextbookOrders.page(json)
        assertEquals(2, page.total)
        val first = page.items[0]
        assertEquals("J1", first.classId)
        assertEquals("数据结构", first.course)
        assertEquals("王老师", first.teacher)
        assertEquals("A101", first.place)
        assertTrue(first.ordered)
        assertEquals(listOf("数据结构", "严蔚敏", "清华大学出版社"), first.books)
        val second = page.items[1]
        assertFalse(second.ordered)
        assertTrue(second.books.isEmpty())
        assertEquals("", second.teacher)
    }

    @Test fun parsesJqGridRowsAndUppercaseKeys() {
        val json = JSONObject(
            """{"rows":[{"JXB_ID":"J3","KCMC":"线性代数","ZDZT":"已订","JCXX":"线性代数／同济大学"}],"totalResult":1}""",
        )
        val page = JwxtTextbookOrders.page(json)
        assertEquals(1, page.total)
        val item = page.items.single()
        assertEquals("J3", item.classId)
        assertEquals(listOf("线性代数", "同济大学"), item.books)
        assertTrue(item.ordered)
    }

    @Test fun officialTotalResultWinsOverJqGridPageCount() {
        // 官方 jqGrid 的 total 是总页数，真实记录数在 totalResult。
        val json = JSONObject(
            """{"page":1,"total":1,"records":2,"totalResult":2,"items":[{"jxb_id":"J1"},{"jxb_id":"J2"}]}""",
        )
        val page = JwxtTextbookOrders.page(json)
        assertEquals(2, page.total)
        assertEquals(2, page.items.size)
    }

    @Test fun missingFieldsDoNotBreakParsing() {
        val page = JwxtTextbookOrders.page(JSONObject("""{"items":[{"kcmc":"无 ID 课程"}]}"""))
        val item = page.items.single()
        assertEquals("", item.classId)
        assertEquals("", item.status)
        assertFalse(item.ordered)
        assertTrue(item.books.isEmpty())
    }

    @Test fun officialSuccessIsOnlyWhenTheTextSaysSo() {
        assertTrue(JwxtTextbookOrders.resultFromText("\"教材预订成功\"").success)
        assertTrue(JwxtTextbookOrders.resultFromText("操作成功").success)
        val failed = JwxtTextbookOrders.resultFromText("不在选课时间范围内")
        assertFalse(failed.success)
        assertEquals("不在选课时间范围内", failed.message)
        assertFalse(JwxtTextbookOrders.resultFromText("").success)
    }

    @Test fun grabResultNeedsExplicitSuccess() {
        val ok = JwxtTextbookOrders.resultFromJson(JSONObject("""{"success":true,"message":"预订成功"}"""))
        assertTrue(ok.success)
        assertEquals("预订成功", ok.message)
        val failed = JwxtTextbookOrders.resultFromJson(JSONObject("""{"success":false,"message":"已过预订时间"}"""))
        assertFalse(failed.success)
        assertEquals("已过预订时间", failed.message)
        // 缺 success 字段按失败处理，不能当成成功。
        assertFalse(JwxtTextbookOrders.resultFromJson(JSONObject("""{"message":"未知"}""")).success)
    }

    @Test fun confirmMessageAlwaysWarnsAboutChangingRealData() {
        val order = JwxtTextbookOrders.confirmMessage("数据结构", ordering = true)
        val cancel = JwxtTextbookOrders.confirmMessage("数据结构", ordering = false)
        assertTrue(order.contains("「数据结构」"))
        assertTrue(order.contains("预订教材"))
        assertTrue(order.contains("会直接修改教务系统数据"))
        assertTrue(cancel.contains("退订教材"))
        assertTrue(cancel.contains("会直接修改教务系统数据"))
        // 课程名为空也要读得通。
        assertTrue(JwxtTextbookOrders.confirmMessage("", ordering = true).contains("「这门课」"))
    }

    @Test fun operableItemsDropBlankIdsAndDuplicateClasses() {
        val json = JSONObject(
            """{"items":[
                {"jxb_id":"J1","kcmc":"A"},
                {"kcmc":"没有 ID 的行"},
                {"jxb_id":"J1","kcmc":"重复的教学班"},
                {"jxb_id":"J2","kcmc":"B"}]}""",
        )
        val items = JwxtTextbookOrders.page(json).items
        assertEquals(4, items.size)
        val operable = JwxtTextbookOrders.operableItems(items)
        assertEquals(listOf("J1", "J2"), operable.map { it.classId })
        assertEquals("A", operable.first().course)
        // 没有 ID 的行仍然解析出来，只是不进入可操作列表。
        assertTrue(operable.none { it.classId.isBlank() })
    }

    @Test fun operationIsBlockedWhileRunningOrWaitingForRefresh() {
        assertFalse(JwxtTextbookOrders.operationEnabled("", emptySet(), emptySet()))
        assertFalse(JwxtTextbookOrders.operationEnabled("J1", setOf("J1"), emptySet()))
        // 写成功后到刷新完成之间保持禁用，防止连点重复提交。
        assertFalse(JwxtTextbookOrders.operationEnabled("J1", emptySet(), setOf("J1")))
        assertTrue(JwxtTextbookOrders.operationEnabled("J1", setOf("J2"), setOf("J3")))
        val awaiting = JwxtTextbookOrders.afterWriteSucceeded(emptySet(), "J1")
        assertEquals(setOf("J1"), awaiting)
        assertFalse(JwxtTextbookOrders.operationEnabled("J1", emptySet(), awaiting))
        // 别的行不受影响。
        assertTrue(JwxtTextbookOrders.operationEnabled("J2", emptySet(), awaiting))
    }

    @Test fun failedWriteReleasesTheRowForAnotherAttempt() {
        // 回归：第一次失败后只把值设 false、留下 key，同一行再也点不动。
        val runningAfterFailure = JwxtTextbookOrders.runningAfterFinish(setOf("J1"), "J1")
        assertEquals(emptySet<String>(), runningAfterFailure)
        assertTrue(JwxtTextbookOrders.operationEnabled("J1", runningAfterFailure, emptySet()))
        // 第一次失败、同一行第二次提交能继续。
        val runningAgain = runningAfterFailure + "J1"
        assertFalse(JwxtTextbookOrders.operationEnabled("J1", runningAgain, emptySet()))
        assertTrue(JwxtTextbookOrders.operationEnabled("J1", JwxtTextbookOrders.runningAfterFinish(runningAgain, "J1"), emptySet()))
    }

    @Test fun staleListBlocksOperationsAndPaging() {
        val spring = "2025|12" to true
        val autumn = "2025|3" to true
        assertFalse(JwxtTextbookOrders.isStaleList(autumn, autumn))
        assertTrue(JwxtTextbookOrders.isStaleList(autumn, spring))
        // 显示值选项没有代码，切到另一个显示值时同样算旧列表。
        assertTrue(JwxtTextbookOrders.isStaleList("2025-2026-2" to false, "2025-2026-1" to false))
    }

    @Test fun statusFilterUsesTheOrderedFlag() {
        val json = JSONObject(
            """{"items":[{"jxb_id":"1","kcmc":"A","zdzt":"已订"},{"jxb_id":"2","kcmc":"B","zdzt":"未订"}]}""",
        )
        val items = JwxtTextbookOrders.page(json).items
        assertEquals(listOf("A"), items.filter { JwxtTextbookOrders.matches(it, "1") }.map { it.course })
        assertEquals(listOf("B"), items.filter { JwxtTextbookOrders.matches(it, "0") }.map { it.course })
        assertEquals(2, items.count { JwxtTextbookOrders.matches(it, "") })
    }
}
