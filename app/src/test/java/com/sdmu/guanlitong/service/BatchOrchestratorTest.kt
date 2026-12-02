package com.sdmu.guanlitong.service

import com.sdmu.guanlitong.data.cx.CxCourse
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 批次编排：单门失败不连累其它、单门取消不影响其它。 */
class BatchOrchestratorTest {

    private fun course(id: String) = CxCourse(
        courseId = id,
        clazzId = "clazz-$id",
        personId = "",
        name = "课程$id",
        teacher = "",
        coverUrl = "",
        link = "",
    )

    @Test
    fun failingCourseDoesNotStopOthers() = runBlocking {
        val done = ConcurrentLinkedQueue<String>()
        val errors = ConcurrentLinkedQueue<String>()

        BatchOrchestrator.run(
            courses = listOf(course("a"), course("b"), course("c")),
            staggerMs = { 0L },
            onError = { c, _ -> errors += c.courseId },
            runCourse = { c ->
                if (c.courseId == "b") error("boom") else done += c.courseId
            },
        )

        assertEquals(setOf("a", "c"), done.toSet())
        assertEquals(listOf("b"), errors.toList())
    }

    @Test
    fun cancellingOneCourseLeavesOthersRunning() = runBlocking {
        val done = ConcurrentLinkedQueue<String>()
        val jobs = mutableMapOf<String, Job>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val batch = scope.launch {
            BatchOrchestrator.run(
                courses = listOf(course("a"), course("b"), course("c")),
                staggerMs = { 0L },
                onLaunched = { c, job -> jobs[c.courseId] = job },
                runCourse = { c ->
                    if (c.courseId == "b") delay(10_000) else done += c.courseId
                },
            )
        }
        // 让 a、c 跑完，b 还挂着；再单独取消 b。
        delay(300)
        jobs["b"]?.cancel()
        batch.join()

        assertEquals(setOf("a", "c"), done.toSet())
        assertTrue("b" !in done)
    }
}
