package com.sdmu.guanlitong.data

import com.sdmu.guanlitong.data.cx.CxSignHistoryResult
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 完成事件的窗口、去重、合并与各接入点成功判定。 */
class RecentFeatureCompletionTest {
    private val now = 10_000_000_000L
    private val cutoff = now - RecentFeatureCompletions.WINDOW_MILLIS

    @Test
    fun `七天窗口丢弃过期事件且未来事件暂存但不计入排名`() {
        val events = listOf(
            completion(RecentCompletionSummary.PAY_PAID, cutoff - 1),
            completion(RecentCompletionSummary.CX_CHECKIN, cutoff),
            completion(RecentCompletionSummary.PU_JOINED, now),
            completion(RecentCompletionSummary.ZHS_STUDY_DONE, now + 1),
        )

        val ranked = RecentFeatureCompletions.top(emptyList(), events, now)
        val pruned = RecentFeatureCompletions.prune(events, now)

        assertEquals(listOf("pu.activities", "cx.sign"), ranked.map { it.featureId })
        assertEquals(3, pruned.size)
        assertEquals(
            listOf(cutoff, now, now + 1),
            pruned.map { it.completedAt },
        )
    }

    @Test
    fun `同功能同摘要两秒内只记一次但连续真实操作都保留`() {
        var events = RecentFeatureCompletions.record(
            emptyList(),
            completion(RecentCompletionSummary.PAY_PAID, now),
        )
        events = RecentFeatureCompletions.record(
            events,
            completion(RecentCompletionSummary.PAY_PAID, now + 1_500),
        )
        assertEquals("同一回调的重复压掉", 1, events.size)

        events = RecentFeatureCompletions.record(
            events,
            completion(RecentCompletionSummary.PAY_PAID, now + 2_001),
        )
        events = RecentFeatureCompletions.record(
            events,
            completion(RecentCompletionSummary.PAY_PAID, now + 30_000),
        )
        assertEquals("两笔真实付款各记一次", 3, events.size)
    }

    @Test
    fun `不同摘要不互相压制`() {
        val events = listOf(completion(RecentCompletionSummary.PU_JOINED, now))

        val next = RecentFeatureCompletions.record(
            events,
            completion(RecentCompletionSummary.JWXT_COURSE_DROPPED, now + 1_000),
        )

        assertEquals(
            listOf(RecentCompletionSummary.PU_JOINED, RecentCompletionSummary.JWXT_COURSE_DROPPED),
            next.map { it.summary },
        )
    }

    @Test
    fun `无效完成事件直接丢弃`() {
        val initial = listOf(completion(RecentCompletionSummary.CX_CHECKIN, now))

        assertTrue(RecentFeatureCompletions.record(initial, completion(RecentCompletionSummary.PAY_PAID, 0)) === initial)
        assertTrue(
            RecentFeatureCompletions.record(
                initial,
                RecentCompletionEvent(RecentCompletionSummary.PAY_PAID, now, featureId = "other.feature"),
            ) === initial,
        )
        assertTrue(
            RecentFeatureCompletions.record(
                initial,
                completion(RecentCompletionSummary.PAY_PAID, now, metric = -1),
            ) === initial,
        )
    }

    @Test
    fun `移除功能同时清掉该功能的完成事件`() {
        val events = listOf(
            completion(RecentCompletionSummary.CX_CHECKIN, now),
            completion(RecentCompletionSummary.CX_STUDY_DONE, now - 1),
        )

        assertEquals(
            listOf(RecentCompletionSummary.CX_STUDY_DONE),
            RecentFeatureCompletions.remove(events, "cx.sign").map { it.summary },
        )
        assertTrue(RecentFeatureCompletions.remove(events, "missing") == events)
    }

    @Test
    fun `最近使用次数合并打开与完成且最近时间取最大值`() {
        val opens = listOf(RecentFeatureEvent("sdgy.pay", now - 50_000))
        val completions = listOf(completion(RecentCompletionSummary.PAY_PAID, now - 10_000))

        val ranked = RecentFeatureCompletions.top(opens, completions, now)

        assertEquals(1, ranked.size)
        assertEquals("sdgy.pay", ranked.single().featureId)
        assertEquals(2, ranked.single().count)
        assertEquals(now - 10_000, ranked.single().lastOpenedAt)
    }

    @Test
    fun `完成次数单独也能进入最近使用`() {
        val ranked = RecentFeatureCompletions.top(
            emptyList(),
            listOf(completion(RecentCompletionSummary.PU_JOINED, now)),
            now,
        )

        assertEquals(listOf("pu.activities"), ranked.map { it.featureId })
        assertEquals(1, ranked.single().count)
    }

    @Test
    fun `完成事件编码只含固定字段且可往返`() {
        val events = listOf(
            RecentCompletionEvent(
                RecentCompletionSummary.CX_CHECKIN,
                now - 5,
                source = RecentCompletionSource.AUTO,
            ),
            completion(RecentCompletionSummary.CX_STUDY_DONE, now, metric = 12),
        )

        val encoded = RecentCompletionCodec.encode(events)
        val decoded = RecentCompletionCodec.decode(encoded)

        assertEquals(events, decoded)
        val item = JSONArray(encoded).getJSONObject(1)
        assertEquals(
            setOf("id", "summary", "at", "metric", "source"),
            item.keys().asSequence().toSet(),
        )
        assertFalse(encoded.contains("amount", ignoreCase = true))
        assertFalse(encoded.contains("dealer", ignoreCase = true))
        assertFalse(encoded.contains("accName", ignoreCase = true))
        assertFalse(encoded.contains("token", ignoreCase = true))
        assertFalse(encoded.contains("cookie", ignoreCase = true))
    }

    @Test
    fun `损坏的完成事件 JSON 安全丢弃`() {
        assertTrue(RecentCompletionCodec.decode(null).isEmpty())
        assertTrue(RecentCompletionCodec.decode("").isEmpty())
        assertTrue(RecentCompletionCodec.decode("not-json").isEmpty())
        assertTrue(RecentCompletionCodec.decode(" ".repeat(1_000_001)).isEmpty())

        val raw = """[
            {"id":"sdgy.pay","summary":"PAY_PAID","at":$now,"source":"USER"},
            {"id":"sdgy.pay","summary":"UNKNOWN","at":$now},
            {"id":"cx.sign","summary":"CX_CHECKIN","at":0},
            {"id":"cx.courses","summary":"CX_CHECKIN","at":$now},
            {"id":"cx.sign","summary":"CX_CHECKIN","at":$now,"metric":-3,"source":"OTHER"},
            "not-an-object",
            null
        ]"""

        val decoded = RecentCompletionCodec.decode(raw)

        assertEquals(
            listOf(RecentCompletionSummary.PAY_PAID, RecentCompletionSummary.CX_CHECKIN),
            decoded.map { it.summary },
        )
        assertEquals(2, decoded.size)
        assertEquals(null, decoded[1].metric)
        assertEquals(RecentCompletionSource.USER, decoded[1].source)
    }

    @Test
    fun `所有完成摘要的功能标识都是目录顶层功能`() {
        RecentCompletionSummary.entries.forEach { summary ->
            assertNotNull(summary.name, FeatureCatalog.byId(summary.featureId))
            assertTrue(summary.name, summary.featureId.isNotBlank())
        }
    }

    @Test
    fun `付款每张码只记一次`() {
        val recorded = mutableSetOf<String>()

        assertTrue(CompletionRules.payPaid(true, "qr-1", recorded))
        recorded += "qr-1"
        assertFalse(CompletionRules.payPaid(true, "qr-1", recorded))
        assertTrue(CompletionRules.payPaid(true, "qr-2", recorded))
        assertFalse(CompletionRules.payPaid(false, "qr-3", recorded))
        assertFalse(CompletionRules.payPaid(true, " ", recorded))
    }

    @Test
    fun `签到只有成功的新记录才记完成`() {
        assertTrue(CompletionRules.cxSignSucceeded(CxSignHistoryResult.SUCCESS, appended = true))
        assertFalse(CompletionRules.cxSignSucceeded(CxSignHistoryResult.SUCCESS, appended = false))
        CxSignHistoryResult.entries
            .filter { it != CxSignHistoryResult.SUCCESS }
            .forEach {
                assertFalse(it.name, CompletionRules.cxSignSucceeded(it, appended = true))
            }
    }

    @Test
    fun `刷课部分成功中止取消都不算完成`() {
        assertTrue(CompletionRules.cxStudyCompleted(10, 10, true, null, 0, false))

        assertFalse("无任务点", CompletionRules.cxStudyCompleted(0, 0, true, null, 0, false))
        assertFalse("零通过", CompletionRules.cxStudyCompleted(10, 0, true, null, 0, false))
        assertFalse("未全通过", CompletionRules.cxStudyCompleted(10, 9, false, null, 1, false))
        assertFalse("致命错误", CompletionRules.cxStudyCompleted(10, 10, true, "重扫中止", 0, false))
        assertFalse("章节未取到", CompletionRules.cxStudyCompleted(10, 10, true, null, 2, false))
        assertFalse("已取消", CompletionRules.cxStudyCompleted(10, 10, true, null, 0, true))
    }

    @Test
    fun `知到滑块停止取消与假完成都不记`() {
        assertTrue("目标 60 新增 60", CompletionRules.zhsStudyCompleted(false, false, 60, 60))
        assertTrue("目标 60 新增 90", CompletionRules.zhsStudyCompleted(false, false, 60, 90))
        assertTrue("不设目标确有新增", CompletionRules.zhsStudyCompleted(false, false, 0, 5))

        assertFalse("目标 60 只新增 5", CompletionRules.zhsStudyCompleted(false, false, 60, 5))
        assertFalse("滑块验证", CompletionRules.zhsStudyCompleted(true, false, 60, 60))
        assertFalse("用户停止", CompletionRules.zhsStudyCompleted(false, true, 60, 60))
        assertFalse("目标与新增都为 0", CompletionRules.zhsStudyCompleted(false, false, 0, 0))
    }

    @Test
    fun `二课报名只在明确成功时记完成`() {
        assertTrue(CompletionRules.actionSucceeded(true))
        assertFalse(CompletionRules.actionSucceeded(false))
    }

    @Test
    fun `教务选退课与教材预订只认明确成功`() {
        assertTrue(CompletionRules.actionSucceeded(true))
        assertFalse("超时或结果不确定", CompletionRules.actionSucceeded(false))

        assertTrue(CompletionRules.textbookOrdered(success = true, ordered = true))
        assertFalse("取消预订不记", CompletionRules.textbookOrdered(success = true, ordered = false))
        assertFalse("失败不记", CompletionRules.textbookOrdered(success = false, ordered = true))
    }

    @Test
    fun `完成事件编码只有固定字段不含金额商户卡号`() {
        val raw = RecentCompletionCodec.encode(listOf(completion(RecentCompletionSummary.PAY_PAID, now)))

        val item = JSONArray(raw).getJSONObject(0)
        assertEquals(setOf("id", "summary", "at", "source"), item.keys().asSequence().toSet())
        listOf("amount", "merchant", "card", "account", "course").forEach { field ->
            assertFalse("不应持久化 $field", raw.contains(field, ignoreCase = true))
        }
    }

    private fun completion(
        summary: RecentCompletionSummary,
        at: Long,
        metric: Int? = null,
    ) = RecentCompletionEvent(summary = summary, completedAt = at, metric = metric)
}
