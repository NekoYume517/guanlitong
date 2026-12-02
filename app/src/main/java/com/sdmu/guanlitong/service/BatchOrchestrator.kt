package com.sdmu.guanlitong.service

import com.sdmu.guanlitong.data.cx.CxCourse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/**
 * 多课程批次的并发编排：每门课一个子协程、错峰启动、单门异常/取消不连累其它。
 *
 * 用 [supervisorScope]，任一子任务失败不会取消兄弟任务；子任务里再兜一层
 * try/catch（取消照常向上传播），把某门课的异常交给 [onError]，其余课继续跑。
 * 抽出成独立对象，便于用假执行体单测「单门取消/失败隔离」。
 */
object BatchOrchestrator {

    suspend fun run(
        courses: List<CxCourse>,
        staggerMs: (Int) -> Long,
        onLaunched: (CxCourse, Job) -> Unit = { _, _ -> },
        onError: (CxCourse, Throwable) -> Unit = { _, _ -> },
        runCourse: suspend (CxCourse) -> Unit,
    ) = supervisorScope {
        courses.forEachIndexed { index, course ->
            val job = launch {
                val wait = staggerMs(index)
                if (wait > 0) delay(wait)
                try {
                    runCourse(course)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    onError(course, e)
                }
            }
            onLaunched(course, job)
        }
    }
}
