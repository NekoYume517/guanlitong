package com.sdmu.guanlitong.data.zhs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 见面课刷时长主线：多视频各自 videoId、从断点续刷、失败即停、全部成功。
 * 用内存假 gateway，不走网络。
 */
class ZhsMeetBrushTest {

    private class FakeGateway(
        private val videos: List<ZhsMeetVideo>,
        private val failMinutes: Set<Int> = emptySet(),
    ) : ZhsMeetGateway {

        /** (liveId, 全局分钟, videoId) */
        val calls = mutableListOf<Triple<Long, Int, Long>>()

        override suspend fun videos(liveId: Long): List<ZhsMeetVideo> = videos

        override suspend fun report(liveId: Long, minute: Int, videoId: Long): Boolean {
            calls += Triple(liveId, minute, videoId)
            return minute !in failMinutes
        }
    }

    private fun item(
        liveId: Long = 7L,
        durationSec: Int = 0,
        videoId: Long = 0L,
        reportedMinutes: Int = 0,
    ) = ZhsMeetItem(
        liveId = liveId,
        courseId = 1L,
        recruitId = 2L,
        title = "见面课",
        durationSec = durationSec,
        videoId = videoId,
        reportedMinutes = reportedMinutes,
    )

    @Test
    fun multiVideoReportsEachVideoIdInOrder() = runBlocking {
        val v1 = ZhsMeetVideo(id = 11L, name = "上", durationSec = 120)
        val v2 = ZhsMeetVideo(id = 22L, name = "下", durationSec = 180)
        val gateway = FakeGateway(listOf(v1, v2))

        val result = ZhsMeetBrush(gateway, gapMs = 0).run(item())

        assertTrue(result.success)
        assertEquals(5, result.totalMinutes)
        assertEquals(5, result.doneMinutes)
        assertEquals(0, result.failed)
        // 前 2 分钟属于第一个视频，后 3 分钟属于第二个视频，全局分钟连续。
        assertEquals(
            listOf(
                Triple(7L, 1, 11L),
                Triple(7L, 2, 11L),
                Triple(7L, 3, 22L),
                Triple(7L, 4, 22L),
                Triple(7L, 5, 22L),
            ),
            gateway.calls,
        )
    }

    @Test
    fun resumesFromReportedMinutes() = runBlocking {
        val gateway = FakeGateway(listOf(ZhsMeetVideo(9L, "整场", 300)))

        val result = ZhsMeetBrush(gateway, gapMs = 0).run(item(reportedMinutes = 2))

        assertTrue(result.success)
        assertEquals(5, result.doneMinutes)
        assertEquals(listOf(3, 4, 5), gateway.calls.map { it.second })
    }

    @Test
    fun stopsRoundOnFirstMinuteThatKeepsFailing() = runBlocking {
        val gateway = FakeGateway(
            videos = listOf(ZhsMeetVideo(9L, "整场", 600)),
            failMinutes = setOf(3),
        )

        val result = ZhsMeetBrush(gateway, gapMs = 0, retry = 2).run(item())

        assertFalse(result.success)
        assertEquals(1, result.failed)
        // 停在第 2 分钟：第 3 分钟失败，后面不再继续。
        assertEquals(2, result.doneMinutes)
        assertEquals(10, result.totalMinutes)
        assertTrue(result.message.contains("第 3 分钟"))
        assertEquals(listOf(1, 2, 3, 3, 3), gateway.calls.map { it.second })
    }

    @Test
    fun allSuccessMarksDoneAndSuccess() = runBlocking {
        val gateway = FakeGateway(listOf(ZhsMeetVideo(9L, "整场", 240)))

        val result = ZhsMeetBrush(gateway, gapMs = 0).run(item())

        assertTrue(result.success)
        assertEquals(4, result.totalMinutes)
        assertEquals(4, result.doneMinutes)
        assertEquals(0, result.failed)
    }

    /** 数据层给出的明确原因（如「拿不到用户 id」）必须进文案，不能只剩「第 N 分钟上报失败」。 */
    @Test
    fun reportFailureCarriesGatewayReason() = runBlocking {
        val gateway = object : ZhsMeetGateway {
            override suspend fun videos(liveId: Long) = listOf(ZhsMeetVideo(9L, "整场", 120))

            override suspend fun report(liveId: Long, minute: Int, videoId: Long): Boolean =
                throw ZhsException("拿不到用户 id，无法上报观看记录", ZhsErrorKind.SERVER)
        }

        val result = ZhsMeetBrush(gateway, gapMs = 0, retry = 0).run(item())

        assertFalse(result.success)
        assertEquals(1, result.failed)
        assertTrue(result.message.contains("拿不到用户 id"))
    }

    /** 拿不到回放时长也必须走终态：进度的 finished 置位，否则界面和通知都收不到结束。 */
    @Test
    fun missingDurationFinishesWithReason() = runBlocking {
        val gateway = FakeGateway(emptyList())
        val progress = mutableListOf<ZhsMeetBrushProgress>()

        val result = ZhsMeetBrush(gateway, gapMs = 0).run(item()) { progress += it }

        assertFalse(result.success)
        assertEquals(1, result.failed)
        assertTrue(result.message.contains("拿不到回放时长"))
        assertTrue(progress.last().finished)
        assertTrue(progress.last().message.contains("拿不到回放时长"))
    }
}
