package com.sdmu.guanlitong.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 多课程断点 key：逐课 key 与旧单 key 不冲突，前缀只匹配逐课 key。 */
class TaskSnapshotKeysTest {

    private val kind = SnapshotKind.CX_STUDY.value

    @Test
    fun singleKeyUnchanged() {
        assertEquals("snapshot.cx.study", TaskSnapshotKeys.single(kind))
    }

    @Test
    fun courseKeyCarriesCourseId() {
        assertEquals("snapshot.cx.study.1001", TaskSnapshotKeys.course(kind, "1001"))
        assertTrue(
            TaskSnapshotKeys.course(kind, "1001") != TaskSnapshotKeys.course(kind, "1002"),
        )
    }

    @Test
    fun coursePrefixMatchesCourseKeysButNotSingleKey() {
        val prefix = TaskSnapshotKeys.coursePrefix(kind)
        assertTrue(TaskSnapshotKeys.course(kind, "1001").startsWith(prefix))
        assertFalse(TaskSnapshotKeys.single(kind).startsWith(prefix))
    }
}
