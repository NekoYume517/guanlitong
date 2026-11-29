package com.sdmu.guanlitong.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentFeatureHistoryTest {
    private val now = 10_000_000_000L
    private val cutoff = now - RecentFeatureHistory.WINDOW_MILLIS

    @Test
    fun `滚动窗口包含整七天边界且丢弃过期和未来事件`() {
        val events = listOf(
            event("expired", cutoff - 1),
            event("boundary", cutoff),
            event("current", now),
            event("future", now + 1),
        )

        val ranked = RecentFeatureHistory.top(events, now)

        assertEquals(listOf("current", "boundary"), ranked.map { it.featureId })
        assertEquals(listOf(event("boundary", cutoff), event("current", now), event("future", now + 1)),
            RecentFeatureHistory.prune(events, now))
    }

    @Test
    fun `新增事件追加一次并在记录时清理旧窗口`() {
        val initial = listOf(event("old", cutoff - 1), event("jwxt.grades", now - 10))
        val next = RecentFeatureHistory.record(initial, "jwxt.grades", now)

        assertEquals(2, next.size)
        assertEquals(2, RecentFeatureHistory.top(next, now).single().count)
        assertTrue(RecentFeatureHistory.record(next, " ", now) === next)
        assertTrue(RecentFeatureHistory.record(next, "jwxt.grades", 0) === next)
    }

    @Test
    fun `只取频次最高的八个功能`() {
        val events = (1..10).flatMap { index ->
            List(11 - index) { event("feature.$index", now - index.toLong()) }
        }

        val ranked = RecentFeatureHistory.top(events, now)

        assertEquals((1..8).map { "feature.$it" }, ranked.map { it.featureId })
        assertEquals(listOf(10, 9, 8, 7, 6, 5, 4, 3), ranked.map { it.count })
    }

    @Test
    fun `同频按最近打开降序再按功能标识升序`() {
        val events = listOf(
            event("z.last", now - 100),
            event("b.recent", now - 10),
            event("a.recent", now - 10),
            event("a.recent", now - 20),
            event("b.recent", now - 20),
            event("z.last", now - 20),
        )

        val ranked = RecentFeatureHistory.top(events, now)

        assertEquals(listOf("a.recent", "b.recent", "z.last"), ranked.map { it.featureId })
        assertEquals(now - 10, ranked.first().lastOpenedAt)
    }

    @Test
    fun `移除只清除指定功能的全部窗口事件`() {
        val events = listOf(
            event("jwxt.grades", now - 30),
            event("jwxt.timetable", cutoff),
            event("jwxt.grades", now),
            event("sdgy.app.power", now - 10),
        )

        val next = RecentFeatureHistory.remove(events, "jwxt.grades")

        assertEquals(listOf("jwxt.timetable", "sdgy.app.power"), next.map { it.featureId })
        assertEquals(listOf(event("jwxt.timetable", cutoff), event("sdgy.app.power", now - 10)), next)
        assertTrue(RecentFeatureHistory.top(next, now).none { it.featureId == "jwxt.grades" })
        assertEquals(next, RecentFeatureHistory.remove(next, "missing"))
    }

    @Test
    fun `移除后再次正常打开从一次重新开始`() {
        val original = listOf(event("jwxt.grades", now - 30), event("jwxt.grades", now - 20))
        val removed = RecentFeatureHistory.remove(original, "jwxt.grades")

        val reopened = RecentFeatureHistory.record(removed, "jwxt.grades", now)

        assertEquals(listOf(event("jwxt.grades", now)), reopened)
        assertEquals(1, RecentFeatureHistory.top(reopened, now).single().count)
    }

    @Test
    fun `持久化往返保留重复打开事件并使用规范顺序`() {
        val events = listOf(
            event("sdgy.app.办事/1", now - 20),
            event("jwxt.timetable", now - 30),
            event("jwxt.timetable", now - 30),
        )

        val encoded = RecentFeatureCodec.encode(events)
        val decoded = RecentFeatureCodec.decode(encoded)

        assertEquals(events.sortedWith(compareBy({ it.featureId }, { it.openedAt })), decoded)
        assertEquals(encoded, RecentFeatureCodec.encode(decoded))
        assertEquals(3, RecentFeatureHistory.top(decoded, now).sumOf { it.count })
    }

    @Test
    fun `解码处理空值坏 JSON 坏记录和超限输入`() {
        assertTrue(RecentFeatureCodec.decode(null).isEmpty())
        assertTrue(RecentFeatureCodec.decode("").isEmpty())
        assertTrue(RecentFeatureCodec.decode("not-json").isEmpty())
        assertTrue(RecentFeatureCodec.decode("{}").isEmpty())
        assertTrue(RecentFeatureCodec.decode(" ".repeat(1_000_001)).isEmpty())

        val raw = """[
            {"id":"valid","openedAt":123},
            {"id":"","openedAt":123},
            {"id":"negative","openedAt":-1},
            {"id":"missing"},
            {"id":"wrong-type","openedAt":{}},
            "not-an-object",
            null
        ]"""
        assertEquals(listOf(event("valid", 123)), RecentFeatureCodec.decode(raw))
    }

    @Test
    fun `零和非正数排名数量返回空列表`() {
        val events = listOf(event("feature", now))
        assertTrue(RecentFeatureHistory.top(events, now, 0).isEmpty())
        assertTrue(RecentFeatureHistory.top(events, now, -1).isEmpty())
        assertTrue(RecentFeatureHistory.top(emptyList(), now).isEmpty())
    }

    private fun event(id: String, openedAt: Long) = RecentFeatureEvent(id, openedAt)
}
