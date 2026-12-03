package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CxCourseCacheTest {

    private fun session(cookie: String) =
        CxSession(phone = "13800000000", cookies = mapOf("UID" to cookie))

    private fun course(courseId: String = "c1", clazzId: String = "k1") =
        CxCourse(courseId, clazzId, "p1", "测试课程", "", "", "")

    private fun studyCourse(courseId: String = "c1", clazzId: String = "k1") =
        CxStudyCourse(courseId, clazzId, "p1", "测试课程", "p1", "enc")

    private fun groups(name: String) = listOf(
        CxChapterContent(name, listOf(CxChildContent("第一章", emptyList()))),
    )

    private fun card(
        chapterId: String = "ch1",
        jobid: String = "job-1",
        type: String = "video",
        isPassed: Boolean = false,
    ) = CxTaskCard(
        chapterId = chapterId,
        jobid = jobid,
        objectId = "obj_$jobid",
        mid = "",
        type = type,
        name = jobid,
        isPassed = isPassed,
        duration = 300,
        attDuration = 300,
        attDurationEnc = "enc",
        begins = 0,
        ends = 0,
        otherInfo = "",
        reportUrl = "https://mooc1-1.chaoxing.com/log",
    )

    @Test
    fun keySeparatesSessionAndCourse() {
        val a = CxCourseCache.keyOf(session("a"), course())
        val b = CxCourseCache.keyOf(session("b"), course())
        val c = CxCourseCache.keyOf(session("a"), course(courseId = "c2"))
        val d = CxCourseCache.keyOf(session("a"), course(clazzId = "k2"))
        val same = CxCourseCache.keyOf(session("a"), course())

        assertEquals(a, same)
        assertNotEquals(a, b)
        assertNotEquals(a, c)
        assertNotEquals(a, d)
    }

    @Test
    fun lruEvictsLeastRecentlyUsed() {
        val cache = CxCourseCache(maxEntries = 2)
        cache.put("a", groups("a"))
        cache.put("b", groups("b"))
        assertEquals(groups("a"), cache.get("a")) // 访问 a，b 变成最久未用
        cache.put("c", groups("c"))

        assertNull(cache.get("b"))
        assertEquals(2, cache.size())
    }

    @Test
    fun invalidateRemovesEntry() {
        val cache = CxCourseCache(maxEntries = 2)
        cache.put("a", groups("a"))
        cache.invalidate("a")
        assertNull(cache.get("a"))
    }

    @Test
    fun defaultCapacityIsEight() {
        assertEquals(8, CxCourseCache.MAX_ENTRIES)

        val cache = CxCourseCache()
        for (i in 0 until 9) cache.put("k$i", groups("g$i"))

        assertEquals(8, cache.size())
        assertNull(cache.get("k0"))
        assertNotNull(cache.get("k8"))
    }

    @Test
    fun putWithCourseRoundTripsGroupsAndCourse() {
        val cache = CxCourseCache()
        cache.put("a", groups("a"), studyCourse(), nowMs = 1_000)

        val entry = cache.getFresh("a", nowMs = 1_000)
        assertNotNull(entry)
        assertEquals(groups("a"), entry?.groups)
        assertEquals(studyCourse(), entry?.course)
        assertEquals(1_000L, entry!!.savedAtMs)
    }

    @Test
    fun expiredEntryIsMissAndRemoved() {
        val cache = CxCourseCache()
        cache.put("a", groups("a"), studyCourse(), nowMs = 1_000)

        // 超过 TTL 才过期。
        assertNotNull(
            cache.getFresh("a", nowMs = 1_000 + CxCourseCache.DEFAULT_TTL_MS),
        )
        assertEquals(1, cache.size())

        val expired = cache.getFresh(
            "a",
            nowMs = 1_000 + CxCourseCache.DEFAULT_TTL_MS + 1,
        )
        assertNull(expired)
        assertEquals(0, cache.size())
        assertNull(cache.get("a"))
    }

    @Test
    fun legacyPutIsFreshButHasNoCourse() {
        val cache = CxCourseCache()
        cache.put("a", groups("a"))

        val entry = cache.getFresh("a")
        assertNotNull(entry)
        assertEquals(groups("a"), entry?.groups)
        assertNull(entry?.course)
        // 旧签名同样记录写入时间，刚写入的条目不会立刻被当成过期。
        assertTrue(entry!!.savedAtMs > 0L)
    }

    @Test
    fun invalidateAfterReadConsumesEntry() {
        val cache = CxCourseCache()
        cache.put("a", groups("a"), studyCourse())

        assertNotNull(cache.getFresh("a"))
        cache.invalidate("a") // 刷课读取即消费
        assertNull(cache.getFresh("a"))
        assertEquals(0, cache.size())
    }

    @Test
    fun studyTasksFromGroupsKeepsChapterContextAndFilter() {
        val pendingVideo = card(jobid = "v1")
        val passedVideo = card(jobid = "v2", isPassed = true)
        val pendingWork = card(jobid = "w1", type = "workid")
        val pendingDoc = card(jobid = "d1", type = "document")
        val content = listOf(
            CxChapterContent(
                "第一章",
                listOf(
                    CxChildContent(
                        name = "1.1",
                        cards = listOf(pendingVideo, passedVideo, pendingWork, pendingDoc),
                        chapterId = "ch-1",
                    ),
                ),
            ),
            CxChapterContent(
                "第二章",
                listOf(
                    CxChildContent(
                        name = "2.1",
                        cards = listOf(card(chapterId = "ch-2", jobid = "v3")),
                        chapterId = "ch-2",
                    ),
                ),
            ),
        )

        val audioOnly = studyTasksFromGroups(content, studyCourse(), includeWork = false)
        assertEquals(listOf("v1", "v3"), audioOnly.map { it.card.jobid })
        assertEquals(listOf("ch-1", "ch-2"), audioOnly.map { it.chapterId })
        assertEquals(listOf("1.1", "2.1"), audioOnly.map { it.chapterName })
        assertEquals(studyCourse(), audioOnly.first().course)

        val withWork = studyTasksFromGroups(content, studyCourse(), includeWork = true)
        assertEquals(listOf("v1", "w1", "v3"), withWork.map { it.card.jobid })
    }

    @Test
    fun studyTasksFromGroupsFallsBackToCardChapterId() {
        val content = listOf(
            CxChapterContent(
                "第一章",
                listOf(
                    CxChildContent(
                        name = "1.1",
                        cards = listOf(card(chapterId = "card-ch", jobid = "v1")),
                    ),
                ),
            ),
        )

        val tasks = studyTasksFromGroups(content, studyCourse(), includeWork = false)
        assertEquals("card-ch", tasks.single().chapterId)
    }
}
