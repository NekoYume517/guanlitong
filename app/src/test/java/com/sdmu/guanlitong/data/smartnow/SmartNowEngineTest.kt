package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.jwxt.CachedTimetable
import com.sdmu.guanlitong.data.jwxt.Course
import com.sdmu.guanlitong.data.jwxt.ExamItem
import com.sdmu.guanlitong.data.jwxt.JcTime
import com.sdmu.guanlitong.data.jwxt.Timetable
import com.sdmu.guanlitong.data.jwxt.WeekInfo
import com.sdmu.guanlitong.widget.CampusZone
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartNowEngineTest {

    private val freeClassroomId = "sdgy.app.common_freeclassroom"

    private val catalog = SmartNowCatalog(
        titles = mapOf(
            "jwxt.timetable" to "课表",
            "jwxt.exams" to "考试安排",
            "sdgy.pay" to "一卡通付款码",
            freeClassroomId to "空闲教室",
            "cx.sign" to "签到",
            "cx.notices" to "收件箱",
            "cx.courses" to "我的课程",
            "pu.activities" to "活动列表",
            "srun.login" to "校园网认证",
        ),
        freeClassroomId = freeClassroomId,
    )

    private fun at(hour: Int, minute: Int = 0, day: Int = 1) =
        LocalDateTime.of(2026, 12, day, hour, minute)

    private fun cachedAt(n: LocalDateTime): Long =
        n.withHour(8).withMinute(0).atZone(CampusZone).toInstant().toEpochMilli()

    private fun course(
        name: String = "羽毛球俱乐部1",
        day: Int = 2,
        startPeriod: Int = 7,
        endPeriod: Int = 8,
        room: String = "体育馆",
    ) = Course(
        name = name,
        teacher = "王强",
        className = "计算机 2401",
        room = room,
        campus = "长清校区",
        dayOfWeek = day,
        startPeriod = startPeriod,
        endPeriod = endPeriod,
        weeks = emptySet(),
        weeksDesc = "",
        rawWeeks = "",
    )

    private fun timetable(
        courses: List<Course>,
        jcTimes: Map<Int, JcTime>,
        week: Int = 10,
        totalWeeks: Int? = null,
    ) = CachedTimetable(
        timetable = Timetable(
            xnm = "2026",
            xqm = "1",
            weeks = totalWeeks?.let { total -> (1..total).map { WeekInfo(it.toString(), "") } }.orEmpty(),
            currentWeek = week,
            courses = courses,
            jcTimes = jcTimes,
            headerDates = emptyMap(),
            studentName = "测试",
            studentId = "1",
        ),
        savedAt = 0L,
    )

    private fun jc(vararg pairs: Pair<Int, Pair<String, String>>) =
        pairs.associate { (period, range) ->
            period to JcTime(period, range.first, range.second, "")
        }

    private fun input(
        at: LocalDateTime,
        cached: CachedTimetable? = null,
        exams: List<ExamItem> = emptyList(),
        sign: SmartNowSign? = null,
        study: SmartNowStudy? = null,
        unread: SmartNowUnread? = null,
        activities: List<SmartNowActivity> = emptyList(),
        activitiesFresh: Boolean = false,
        network: SmartNowNetwork? = null,
    ) = SmartNowInput(
        now = at,
        cached = cached,
        exams = exams,
        sign = sign,
        study = study,
        unread = unread,
        activities = activities,
        activitiesFresh = activitiesFresh,
        network = network,
    )

    private fun ms(at: LocalDateTime): Long =
        at.atZone(CampusZone).toInstant().toEpochMilli()

    private fun signAt(
        at: LocalDateTime,
        course: String = "高等数学",
        mode: String = "手势签到",
        endsInMinutes: Long = 8,
        ageMinutes: Long = 1,
    ) = SmartNowSign(
        updatedAtMs = ms(at) - ageMinutes * 60_000L,
        items = listOf(
            SmartNowSignItem(
                courseName = course,
                modeLabel = mode,
                endsAtMs = ms(at) + endsInMinutes * 60_000L,
            ),
        ),
    )

    private fun examAt(
        name: String = "大学物理",
        date: String = "2026-12-01",
        start: String = "14:00",
        end: String = "15:40",
        location: String = "A101",
    ) = ExamItem(
        name = name,
        timeText = "$start-$end",
        date = date,
        start = start,
        end = end,
        location = location,
        type = "考试",
        teacher = "李敏",
        campus = "长清校区",
    )

    @Test
    fun `凌晨后显示今天第一节的时间和课名`() {
        val now = at(1, 24)
        val cache = timetable(
            listOf(course()),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:35")),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(input(now, cached = cache), catalog)

        assertEquals(1, result.size)
        assertEquals("jwxt.timetable", result.single().featureId)
        assertEquals("课表 · 今天第一节 16:00", result.single().title)
        assertEquals("羽毛球俱乐部1 · @体育馆", result.single().reason)
    }

    @Test
    fun `二十一分钟内上课显示即将上课`() {
        val now = at(10, 0)
        val cache = timetable(
            listOf(course(name = "高等数学")),
            jc(7 to ("10:15" to "11:00"), 8 to ("11:05" to "11:50")),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(input(now, cached = cache), catalog)

        assertEquals("课表 · 即将上课 10:15", result.first().title)
        assertEquals("高等数学 · @体育馆", result.first().reason)
    }

    @Test
    fun `临近上课时首课摘要跳过今天改给明天第一节`() {
        val now = at(10, 0)
        val cache = timetable(
            listOf(
                course(name = "高等数学"),
                course(name = "大学英语", day = 3, startPeriod = 1, endPeriod = 2),
            ),
            jc(
                7 to ("10:15" to "11:00"),
                8 to ("11:05" to "11:50"),
                1 to ("08:00" to "08:45"),
                2 to ("08:50" to "09:35"),
            ),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(input(now, cached = cache), catalog)
        val classTitles = result
            .filter { it.featureId == "jwxt.timetable" }
            .map { it.title }

        assertEquals(
            listOf("课表 · 即将上课 10:15", "课表 · 明天第一节 08:00"),
            classTitles,
        )
    }

    @Test
    fun `明天没有课时跳过今天后取后天第一节`() {
        val now = at(10, 0)
        val cache = timetable(
            listOf(
                course(name = "高等数学"),
                course(name = "大学物理", day = 4, startPeriod = 1, endPeriod = 2),
            ),
            jc(
                7 to ("10:15" to "11:00"),
                8 to ("11:05" to "11:50"),
                1 to ("08:00" to "08:45"),
                2 to ("08:50" to "09:35"),
            ),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(input(now, cached = cache), catalog)
        val classTitles = result
            .filter { it.featureId == "jwxt.timetable" }
            .map { it.title }

        assertEquals(
            listOf("课表 · 即将上课 10:15", "课表 · 后天第一节 08:00"),
            classTitles,
        )
    }

    @Test
    fun `晚上显示明天第一节`() {
        val now = at(20, 30)
        val cache = timetable(
            listOf(course(name = "大学英语", day = 3, startPeriod = 1, endPeriod = 2)),
            jc(1 to ("08:00" to "08:45"), 2 to ("08:50" to "09:35")),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(input(now, cached = cache), catalog)

        assertEquals("课表 · 明天第一节 08:00", result.first().title)
        assertEquals("大学英语 · @体育馆", result.first().reason)
    }

    @Test
    fun `当天课程已过完时不会把明天的课写成今天`() {
        val now = at(12, 0)
        val cache = timetable(
            listOf(
                course(name = "上午课", startPeriod = 1, endPeriod = 2),
                course(name = "明天早课", day = 3, startPeriod = 1, endPeriod = 2),
            ),
            jc(1 to ("08:00" to "08:45"), 2 to ("08:50" to "09:35")),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(input(now, cached = cache), catalog)

        assertEquals("课表 · 明天第一节 08:00", result.first().title)
        assertTrue(result.first().reason.startsWith("明天早课"))
    }

    @Test
    fun `没有课表缓存时不显示任何条目`() {
        val result = SmartNowEngine.suggest(input(at(12, 30)), catalog)

        assertTrue(result.isEmpty())
    }

    @Test
    fun `饭点也不展示付款码`() {
        val now = at(12, 30)

        val result = SmartNowEngine.suggest(input(now), catalog)

        assertTrue(result.none { it.featureId == "sdgy.pay" })
    }

    @Test
    fun `十二小时内考试给出时间地点`() {
        val now = at(10, 0)

        val result = SmartNowEngine.suggest(
            input(now, exams = listOf(examAt())),
            catalog,
        )

        val exam = result.single { it.featureId == "jwxt.exams" }
        assertEquals("考试 · 今天下午 14:00", exam.title)
        assertEquals("大学物理 · @A101", exam.reason)
    }

    @Test
    fun `跨天考试标题写明天`() {
        val now = at(23, 30)

        val result = SmartNowEngine.suggest(
            input(now, exams = listOf(examAt(date = "2026-12-02", start = "08:00", end = "09:40"))),
            catalog,
        )

        assertEquals("考试 · 明天上午 08:00", result.single().title)
    }

    @Test
    fun `缺结束时间且已开考不当进行中`() {
        val now = at(10, 10)

        val result = SmartNowEngine.suggest(
            input(now, exams = listOf(examAt(start = "10:00", end = ""))),
            catalog,
        )

        assertTrue(result.none { it.featureId == "jwxt.exams" })
    }

    @Test
    fun `课表确认有空档才给查空闲教室`() {
        val now = at(10, 0)
        val cache = timetable(
            listOf(course(name = "高等数学", startPeriod = 5, endPeriod = 6)),
            jc(5 to ("11:00" to "11:45"), 6 to ("11:50" to "12:35")),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(input(now, cached = cache), catalog)

        val free = result.first { it.featureId == freeClassroomId }
        assertEquals("查空闲教室", free.title)
        assertEquals("离下节课还有 60 分钟", free.reason)
        assertTrue(result.none { it.title.contains("已查到") })
    }

    @Test
    fun `同一条不因多规则重复`() {
        val now = at(10, 0)
        val cache = timetable(
            listOf(course(name = "高等数学")),
            jc(7 to ("10:15" to "11:00"), 8 to ("11:05" to "11:50")),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(input(now, cached = cache), catalog)

        assertEquals(result.map { it.featureId }.distinct(), result.map { it.featureId })
    }

    // ── 学习通签到 / 刷课 / 未读 / 第二课堂 ─────────────────

    @Test
    fun `进行中签到排在最前并给剩余分钟`() {
        val now = at(10, 0)
        val cache = timetable(
            listOf(course(name = "高等数学")),
            jc(7 to ("10:15" to "11:00"), 8 to ("11:05" to "11:50")),
        ).copy(savedAt = cachedAt(now))

        val result = SmartNowEngine.suggest(
            input(now, cached = cache, exams = listOf(examAt()), sign = signAt(now)),
            catalog,
        )

        assertEquals("cx.sign", result.first().featureId)
        assertEquals("签到 · 剩 8 分钟", result.first().title)
        assertEquals("高等数学 · 手势签到", result.first().reason)
        assertEquals(listOf("cx.sign", "jwxt.exams", "jwxt.timetable"), result.map { it.featureId })
    }

    @Test
    fun `已结束的签到不再展示`() {
        val now = at(10, 0)

        val result = SmartNowEngine.suggest(
            input(now, sign = signAt(now, endsInMinutes = -1)),
            catalog,
        )

        assertTrue(result.none { it.featureId == "cx.sign" })
    }

    @Test
    fun `陈旧签到快照不当作进行中`() {
        val now = at(10, 0)

        val result = SmartNowEngine.suggest(
            input(now, sign = signAt(now, ageMinutes = 16)),
            catalog,
        )

        assertTrue(result.none { it.featureId == "cx.sign" })
    }

    @Test
    fun `签到没有结束时间不编倒计时`() {
        val now = at(10, 0)
        val sign = SmartNowSign(
            updatedAtMs = ms(now) - 60_000L,
            items = listOf(SmartNowSignItem("大学物理", "密码签到", endsAtMs = 0L)),
        )

        val result = SmartNowEngine.suggest(input(now, sign = sign), catalog)

        assertEquals("签到 · 进行中", result.single().title)
        assertEquals("大学物理 · 密码签到", result.single().reason)
    }

    @Test
    fun `刷课运行中显示课程名和真实百分比`() {
        val now = at(10, 0)
        val study = SmartNowStudy(
            updatedAtMs = ms(now) - 60_000L,
            running = true,
            courseName = "线性代数",
            percent = 42,
        )

        val result = SmartNowEngine.suggest(input(now, study = study), catalog)

        assertEquals("刷课 · 42%", result.single().title)
        assertEquals("线性代数", result.single().reason)
    }

    @Test
    fun `刷课停止或快照陈旧不再推荐`() {
        val now = at(10, 0)
        val stopped = SmartNowStudy(
            updatedAtMs = ms(now) - 60_000L,
            running = false,
            courseName = "线性代数",
            percent = 42,
        )
        val stale = stopped.copy(running = true, updatedAtMs = ms(now) - 16 * 60_000L)

        val result = SmartNowEngine.suggest(input(now, study = stopped, unread = null), catalog)
        val staleResult = SmartNowEngine.suggest(input(now, study = stale), catalog)

        assertTrue(result.none { it.featureId == "cx.courses" })
        assertTrue(staleResult.none { it.featureId == "cx.courses" })
    }

    @Test
    fun `本地未读给出条数和最新标题`() {
        val now = at(10, 0)

        val result = SmartNowEngine.suggest(
            input(now, unread = SmartNowUnread(3, "作业将于今晚截止")),
            catalog,
        )

        assertEquals("学习通 · 3 条未读", result.single().title)
        assertEquals("作业将于今晚截止", result.single().reason)
    }

    @Test
    fun `有进行中签到时不再重复推荐签到类未读`() {
        val now = at(10, 0)

        val result = SmartNowEngine.suggest(
            input(
                now,
                sign = signAt(now),
                unread = SmartNowUnread(2, "签到提醒", latestIsCheckin = true),
            ),
            catalog,
        )

        assertEquals(listOf("cx.sign"), result.map { it.featureId })
    }

    @Test
    fun `二课活动缓存只在协调器TTL内有效`() {
        val nowMs = ms(at(10, 0))
        val ttl = com.sdmu.guanlitong.data.refresh.RefreshGatePolicy.DEFAULT_TTL_MS

        assertTrue(SmartNowEngine.isActivityCacheFresh(nowMs, nowMs))
        assertTrue(SmartNowEngine.isActivityCacheFresh(nowMs - ttl + 1, nowMs))
        assertTrue(!SmartNowEngine.isActivityCacheFresh(null, nowMs))
        assertTrue(!SmartNowEngine.isActivityCacheFresh(0L, nowMs))
        assertTrue(!SmartNowEngine.isActivityCacheFresh(nowMs - ttl, nowMs))
        assertTrue(!SmartNowEngine.isActivityCacheFresh(nowMs + 1, nowMs))
    }

    @Test
    fun `第二课堂只给24小时内的活动名和地点`() {
        val now = at(10, 0)
        val activities = listOf(
            SmartNowActivity(
                name = "志愿服务",
                startMs = ms(now) + 2 * 60 * 60_000L,
                endMs = ms(now) + 4 * 60 * 60_000L,
                place = "图书馆",
            ),
            SmartNowActivity(
                name = "校园马拉松",
                startMs = ms(now) + 30 * 60 * 60_000L,
                endMs = ms(now) + 34 * 60 * 60_000L,
                place = "操场",
            ),
        )

        val result = SmartNowEngine.suggest(
            input(now, activities = activities, activitiesFresh = true),
            catalog,
        )

        val activity = result.single { it.featureId == "pu.activities" }
        assertEquals("第二课堂 · 近期活动", activity.title)
        assertEquals("志愿服务 · @图书馆", activity.reason)
        assertTrue(!activity.reason.contains("报名") && !activity.reason.contains("参加"))
        assertTrue(result.none { it.reason.contains("校园马拉松") })
    }

    @Test
    fun `第二课堂缓存未知或超过30分钟时不推荐活动`() {
        val now = at(10, 0)
        val activity = SmartNowActivity(
            name = "志愿服务",
            startMs = ms(now) + 2 * 60 * 60_000L,
            endMs = ms(now) + 4 * 60 * 60_000L,
            place = "图书馆",
        )

        val unknown = SmartNowEngine.suggest(input(now, activities = listOf(activity)), catalog)
        val stale = SmartNowEngine.suggest(
            input(now, activities = listOf(activity), activitiesFresh = false),
            catalog,
        )

        assertTrue(unknown.none { it.featureId == "pu.activities" })
        assertTrue(stale.none { it.featureId == "pu.activities" })
    }

    @Test
    fun `普通活动低于更重要的事项且不改变重要事项顺序`() {
        val now = at(10, 0)
        val activity = SmartNowActivity(
            name = "志愿服务",
            startMs = ms(now) + 2 * 60 * 60_000L,
            endMs = ms(now) + 4 * 60 * 60_000L,
            place = "图书馆",
        )
        val important = SmartNowEngine.suggest(
            input(
                now,
                exams = listOf(examAt()),
                sign = signAt(now),
                study = SmartNowStudy(ms(now), true, "线性代数", 42),
                activities = listOf(activity),
                activitiesFresh = true,
            ),
            catalog,
        )

        assertEquals(listOf("cx.sign", "jwxt.exams", "cx.courses"), important.map { it.featureId })
        val lowerPriority = SmartNowEngine.suggest(
            input(
                now,
                unread = SmartNowUnread(1, "作业提醒"),
                activities = listOf(activity),
                activitiesFresh = true,
            ),
            catalog,
            limit = 2,
        )
        assertEquals(listOf("cx.notices", "pu.activities"), lowerPriority.map { it.featureId })
    }

    @Test
    fun `校园网只报半小时内的明确失败`() {
        val now = at(10, 0)
        val recent = SmartNowNetwork(
            attemptedAtMs = ms(now) - 5 * 60_000L,
            failed = true,
            message = "密码错误",
        )
        val stale = recent.copy(attemptedAtMs = ms(now) - 31 * 60_000L)
        val ok = recent.copy(failed = false)

        val recentResult = SmartNowEngine.suggest(input(now, network = recent), catalog)
        val staleResult = SmartNowEngine.suggest(input(now, network = stale), catalog)
        val okResult = SmartNowEngine.suggest(input(now, network = ok), catalog)

        assertEquals("校园网 · 自动认证失败", recentResult.single().title)
        assertEquals("密码错误", recentResult.single().reason)
        assertTrue(staleResult.none { it.featureId == "srun.login" })
        assertTrue(okResult.none { it.featureId == "srun.login" })
    }

    @Test
    fun `最多三条且不硬凑到三条`() {
        val now = at(10, 0)
        val cache = timetable(
            listOf(course(name = "高等数学")),
            jc(7 to ("10:15" to "11:00"), 8 to ("11:05" to "11:50")),
        ).copy(savedAt = cachedAt(now))
        val study = SmartNowStudy(
            updatedAtMs = ms(now) - 60_000L,
            running = true,
            courseName = "线性代数",
            percent = 42,
        )
        val activities = listOf(
            SmartNowActivity("志愿服务", ms(now) + 2 * 60 * 60_000L, ms(now) + 4 * 60 * 60_000L, "图书馆"),
        )

        val full = SmartNowEngine.suggest(
            input(
                now,
                cached = cache,
                exams = listOf(examAt()),
                sign = signAt(now),
                study = study,
                unread = SmartNowUnread(3, "作业提醒"),
                activities = activities,
            ),
            catalog,
        )
        val single = SmartNowEngine.suggest(
            input(now, unread = SmartNowUnread(1, "作业提醒")),
            catalog,
        )

        assertEquals(3, full.size)
        assertEquals(listOf("cx.sign", "jwxt.exams", "jwxt.timetable"), full.map { it.featureId })
        assertEquals(1, single.size)
    }
}
