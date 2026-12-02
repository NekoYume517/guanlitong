package com.sdmu.guanlitong.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 悬浮窗聚合文案：单任务、多任务、空列表与百分比。 */
class BrushOverlaySummaryTest {

    private fun task(
        id: String,
        source: BrushTaskSource = BrushTaskSource.CX_STUDY,
        title: String = "学习通刷课",
        subtitle: String = "第3节 极限",
        statusText: String = "3/10",
        progress: Float = 0.3f,
    ) = BrushTaskSnapshot(
        id = id,
        source = source,
        title = title,
        subtitle = subtitle,
        progress = progress,
        statusText = statusText,
        running = true,
        startedAt = 0L,
        route = BrushTaskRoutes.CX_STUDY,
    )

    @Test
    fun singleTaskShowsSourceAndPercent() {
        val state = BrushOverlaySummary.from(listOf(task("cx.study", progress = 0.42f)))
        assertTrue(state.title.contains("学习通刷课"))
        assertTrue(state.title.contains("42%"))
        assertTrue(state.detail.contains("第3节 极限"))
        assertEquals(42, state.percent)
    }

    @Test
    fun sourceTitleFollowsTaskSource() {
        assertEquals("学习通刷课", BrushOverlaySummary.sourceTitle(BrushTaskSource.CX_STUDY))
        assertEquals("学习通资料", BrushOverlaySummary.sourceTitle(BrushTaskSource.CX_MATERIAL))
        assertEquals("知到刷课", BrushOverlaySummary.sourceTitle(BrushTaskSource.ZHS_STUDY))
    }

    @Test
    fun multipleTasksAreAggregatedIntoOneWindow() {
        val state = BrushOverlaySummary.from(
            listOf(
                task("cx.study", progress = 0.20f, statusText = "2/10"),
                task(
                    "zhs.study",
                    source = BrushTaskSource.ZHS_STUDY,
                    title = "知到刷课",
                    subtitle = "第2章",
                    statusText = "1/5",
                    progress = 0.60f,
                ),
            ),
        )
        assertTrue(state.title.contains("2 个任务"))
        assertTrue(state.title.contains("40%"))
        assertTrue(state.detail.contains("知到刷课"))
    }

    @Test
    fun emptyTasksGiveZeroState() {
        val state = BrushOverlaySummary.from(emptyList())
        assertEquals(0, state.percent)
        assertEquals("刷课", state.title)
    }

    @Test
    fun progressIsClamped() {
        val state = BrushOverlaySummary.from(
            listOf(task("a", progress = 3f), task("b", progress = -1f)),
        )
        assertEquals(50, state.percent)
    }
}
