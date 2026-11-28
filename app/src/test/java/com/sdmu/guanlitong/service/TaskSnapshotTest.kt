package com.sdmu.guanlitong.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 断点快照的编解码、过期判定与恢复决策。 */
class TaskSnapshotTest {

    private fun sample() = TaskSnapshot(
        kind = SnapshotKind.CX_STUDY.value,
        savedAt = 1_700_000_000_000L,
        courseId = "course-1",
        clazzId = "clazz-2",
        personId = "person-3",
        courseName = "高等数学（2025级）第三章",
        teacher = "张老师",
        coverUrl = "https://example.com/a=b&c",
        link = "https://example.com/?x=1&y=2",
        itemId = "jobid-4",
        objectId = "object-5",
        itemName = "3.2 定积分的换元积分法",
        itemType = "video",
        speed = 1.5,
        targetSec = 3600,
        gainedSec = 1200,
        beat = 42,
        height = 900,
        startTs = 1_699_000_000_000L,
        currentIndex = 7,
        total = 20,
        currentName = "第 7 个任务点",
        message = "第 7/20 节 · 多行消息\n带换行",
    )

    @Test
    fun encodeDecodeRoundTripsAllFields() {
        val original = sample()
        val decoded = TaskSnapshotCodec.decode(TaskSnapshotCodec.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun decodeRejectsMissingOrBrokenPayload() {
        assertNull(TaskSnapshotCodec.decode(null))
        assertNull(TaskSnapshotCodec.decode(""))
        assertNull(TaskSnapshotCodec.decode("garbage-without-equals"))
        assertNull(TaskSnapshotCodec.decode("version=99\nkind=cx.study\nsavedAt=1"))
        assertNull(TaskSnapshotCodec.decode("version=1\nsavedAt=1"))
        assertNull(TaskSnapshotCodec.decode("version=1\nkind=cx.study"))
    }

    @Test
    fun decodeFillsDefaultsForOptionalFields() {
        val decoded = TaskSnapshotCodec.decode(
            "version=1\nkind=cx.material\nsavedAt=123\ncourseId=c1",
        )
        assertEquals("cx.material", decoded?.kind)
        assertEquals(1.0, decoded?.speed ?: 0.0, 0.0001)
        assertEquals(0, decoded?.beat)
        assertEquals(0L, decoded?.startTs)
    }

    @Test
    fun remainingTargetNeverGoesNegative() {
        assertEquals(2400, sample().remainingTargetSec)
        assertEquals(0, sample().copy(gainedSec = 3600).remainingTargetSec)
        assertEquals(0, sample().copy(gainedSec = 9999).remainingTargetSec)
        // 没有目标学时（targetSec=0）时不按剩余计算。
        assertEquals(0, sample().copy(targetSec = 0, gainedSec = 100).remainingTargetSec)
    }

    @Test
    fun saveThrottleAllowsFirstWriteAndThenInterval() {
        assertTrue(TaskSnapshotPolicy.shouldSave(0L, 1_000L))
        assertFalse(TaskSnapshotPolicy.shouldSave(10_000L, 10_001L))
        assertTrue(TaskSnapshotPolicy.shouldSave(10_000L, 10_000L + TaskSnapshotPolicy.SAVE_INTERVAL_MS))
    }

    @Test
    fun staleSnapshotIsNotResumed() {
        val snapshot = sample().copy(savedAt = 1_000L)
        assertFalse(TaskSnapshotPolicy.isStale(snapshot, 1_000L + TaskSnapshotPolicy.MAX_AGE_MS))
        assertTrue(TaskSnapshotPolicy.isStale(snapshot, 1_000L + TaskSnapshotPolicy.MAX_AGE_MS + 1))
        assertTrue(TaskSnapshotPolicy.isStale(sample().copy(savedAt = 0L), 1L))
    }

    @Test
    fun resumeDecisionHonorsSwitchAndStaleness() {
        val now = 1_700_000_000_000L
        val fresh = sample().copy(savedAt = now - 60_000L)
        assertEquals(ResumeDecision.NONE, TaskSnapshotPolicy.decide(null, true, now))
        assertEquals(ResumeDecision.DISABLED, TaskSnapshotPolicy.decide(fresh, false, now))
        assertEquals(ResumeDecision.RESUME, TaskSnapshotPolicy.decide(fresh, true, now))
        val stale = sample().copy(savedAt = now - TaskSnapshotPolicy.MAX_AGE_MS - 1)
        assertEquals(ResumeDecision.STALE, TaskSnapshotPolicy.decide(stale, true, now))
        // 开关关闭优先于过期：先提示「未开启」。
        assertEquals(ResumeDecision.DISABLED, TaskSnapshotPolicy.decide(stale, false, now))
    }

    @Test
    fun autoResumeIsOnByDefaultAndCanBeTurnedOff() {
        assertTrue(BrushRecoverySettings.DEFAULT_AUTO_RESUME)
        // 手动关闭后仍走 DISABLED 分支，并给出原因。
        assertEquals(
            ResumeDecision.DISABLED,
            TaskSnapshotPolicy.decide(
                sample().copy(savedAt = 1_700_000_000_000L),
                BrushRecoverySettings.DEFAULT_AUTO_RESUME.not(),
                1_700_000_000_000L,
            ),
        )
        assertEquals(
            ResumeDecision.RESUME,
            TaskSnapshotPolicy.decide(
                sample().copy(savedAt = 1_700_000_000_000L),
                BrushRecoverySettings.DEFAULT_AUTO_RESUME,
                1_700_000_000_000L,
            ),
        )
    }

    @Test
    fun reasonTextIsUserFacing() {
        assertEquals("自动恢复未开启", TaskSnapshotPolicy.reasonOf(ResumeDecision.DISABLED))
        assertEquals("断点已过期", TaskSnapshotPolicy.reasonOf(ResumeDecision.STALE))
        assertTrue(TaskSnapshotPolicy.reasonOf(ResumeDecision.RESUME).isEmpty())
    }
}