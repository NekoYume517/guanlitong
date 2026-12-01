package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.RecentFeatureEvent
import com.sdmu.guanlitong.data.jwxt.CachedTimetable
import com.sdmu.guanlitong.data.jwxt.Course
import com.sdmu.guanlitong.data.jwxt.ExamItem
import com.sdmu.guanlitong.data.jwxt.JcTime
import com.sdmu.guanlitong.data.jwxt.Timetable
import com.sdmu.guanlitong.data.jwxt.WeekInfo
import com.sdmu.guanlitong.widget.CampusZone
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartNowEngineTest {

    private val freeClassroomId = "sdgy.app.common_freeclassroom"

    private val catalog = SmartNowCatalog(
        titles = mapOf(
            "jwxt.timetable" to "课表",
            "jwxt.exams" to "考试安排",
            "jwxt.grades" to "成绩查询",
            "sdgy.pay" to "一卡通",
            "sdgy.power" to "宿舍用电",
            freeClassroomId to "空闲教室",
            "cx.sign" to "签到",
            "cx.notices" to "收件箱",
            "cx.courses" to "我的课程",
            "zhs.courses" to "知到课程",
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
        activitiesFresh: Boolean = true,
        network: SmartNowNetwork? = null,
        recentEvents: List<RecentFeatureEvent> = emptyList(),
        examState: SmartNowExamState? = null,
        termProgress: TermProgressResult? = null,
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
        recentEvents = recentEvents,
        examState = examState,
        termProgress = termProgress,
    )

    private fun ms(at: LocalDateTime): Long =
        at.atZone(CampusZone).toInstant().toEpochMilli()

    private fun opened(featureId: String, at: LocalDateTime) =
        RecentFeatureEvent(featureId = featureId, openedAt = ms(at))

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
    fun `没有课表缓存且无预设时段时不显示任何条目`() {
        val result = SmartNowEngine.suggest(input(at(15, 0)), catalog)

        assertTrue(result.isEmpty())
    }

    @Test
    fun `预设付款入口不展示金额商户或码`() {
        val now = at(12, 30)

        val result = SmartNowEngine.suggest(input(now), catalog)

        val pay = result.single { it.featureId == "sdgy.pay" }
        assertFalse(pay.title.contains("码"))
        assertFalse(pay.reason.contains("元") || pay.reason.contains("商户"))
        assertEquals("预设 · 这个时段常见", pay.reason)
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
    fun `四十八小时内的后天考试也显示日期和时间`() {
        val now = at(17, 34)

        val result = SmartNowEngine.suggest(
            input(now, exams = listOf(examAt(date = "2026-12-03", start = "09:00", end = "10:40"))),
            catalog,
        )

        val exam = result.single { it.featureId == "jwxt.exams" }
        assertEquals("考试 · 后天上午 09:00", exam.title)
        assertEquals("大学物理 · @A101", exam.reason)
    }

    @Test
    fun `超过四十八小时的考试不显示`() {
        val now = at(17, 34)

        val result = SmartNowEngine.suggest(
            input(now, exams = listOf(examAt(date = "2026-12-04", start = "09:00", end = "10:40"))),
            catalog,
        )

        assertTrue(result.none { it.featureId == "jwxt.exams" })
    }

    @Test
    fun `零打开记录时明早考试排第一`() {
        val now = at(17, 34)

        val result = SmartNowEngine.suggest(
            input(now, exams = listOf(examAt(date = "2026-12-02", start = "09:00", end = "10:40"))),
            catalog,
        )

        assertEquals("jwxt.exams", result.first().featureId)
        assertEquals("考试 · 明天上午 09:00", result.first().title)
    }

    @Test
    fun `考试未同步时提示刷新而不是当作没有考试`() {
        val now = at(15, 0)
        val state = SmartNowExamState(loggedIn = true, configured = true, cachePresent = false)

        val result = SmartNowEngine.suggest(
            input(now, exams = emptyList(), examState = state),
            catalog,
        )

        val exam = result.single()
        assertEquals("jwxt.exams", exam.featureId)
        assertEquals("考试安排未同步", exam.title)
        assertEquals("打开考试页刷新", exam.reason)
    }

    @Test
    fun `考试缓存为空时不显示考试`() {
        val now = at(15, 0)
        val state = SmartNowExamState(loggedIn = true, configured = true, cachePresent = true)

        val result = SmartNowEngine.suggest(
            input(now, exams = emptyList(), examState = state),
            catalog,
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `未登录或未配置时不伪造未同步提示`() {
        val now = at(15, 0)

        val notLoggedIn = SmartNowEngine.suggest(
            input(now, examState = SmartNowExamState(false, true, false)),
            catalog,
        )
        val notConfigured = SmartNowEngine.suggest(
            input(now, examState = SmartNowExamState(true, false, false)),
            catalog,
        )

        assertTrue(notLoggedIn.none { it.featureId == "jwxt.exams" })
        assertTrue(notConfigured.none { it.featureId == "jwxt.exams" })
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
        val now = at(15, 0)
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
        val now = at(15, 0)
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

        assertTrue(result.none { it.title.startsWith("刷课") })
        assertTrue(staleResult.none { it.title.startsWith("刷课") })
    }

    @Test
    fun `重要未读给出条数标题和时间`() {
        val now = at(15, 0)

        val result = SmartNowEngine.suggest(
            input(
                now,
                unread = SmartNowUnread(
                    importantCount = 3,
                    latestTitle = "作业将于今晚截止",
                    latestAtMs = ms(LocalDateTime.of(2026, 12, 1, 9, 20)),
                ),
            ),
            catalog,
        )

        assertEquals("学习通 · 3 条未读", result.single().title)
        assertEquals("作业将于今晚截止 · 9:20", result.single().reason)
    }

    @Test
    fun `没有重要未读时不出现未读项`() {
        val result = SmartNowEngine.suggest(
            input(at(15, 0), unread = SmartNowUnread(0, "作业提醒", latestAtMs = 0L)),
            catalog,
        )

        assertTrue(result.isEmpty())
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

        val result = SmartNowEngine.suggest(input(now, activities = activities), catalog)

        val activity = result.single { it.featureId == "pu.activities" }
        assertEquals("第二课堂 · 近期活动", activity.title)
        assertEquals("志愿服务 · @图书馆", activity.reason)
        assertTrue(!activity.reason.contains("报名") && !activity.reason.contains("参加"))
        assertTrue(result.none { it.reason.contains("校园马拉松") })
    }

    @Test
    fun `校园网只报半小时内的明确失败`() {
        val now = at(15, 0)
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

    // ── 24 小时使用概率补充 ─────────────────────────────────

    @Test
    fun `连续两天相近时段打开同一功能后出现通用入口`() {
        val now = at(15, 30)
        val events = listOf(
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 30, 15, 10)),
            opened("jwxt.grades", LocalDateTime.of(2026, 12, 1, 15, 20)),
        )

        val result = SmartNowEngine.suggest(input(now, recentEvents = events), catalog)

        val routine = result.single()
        assertEquals("jwxt.grades", routine.featureId)
        assertEquals("成绩查询", routine.title)
        assertEquals("近 7 天 2 天这个时段常用", routine.reason)
        assertEquals(63, routine.score)
    }

    @Test
    fun `单日一次打开不出现通用入口`() {
        val now = at(15, 30)
        val events = listOf(opened("jwxt.grades", LocalDateTime.of(2026, 12, 1, 15, 20)))

        val result = SmartNowEngine.suggest(input(now, recentEvents = events), catalog)

        assertTrue(result.isEmpty())
    }

    @Test
    fun `不同时段打开不误推`() {
        val now = at(15, 0)
        val events = listOf(
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 30, 10, 10)),
            opened("jwxt.grades", LocalDateTime.of(2026, 12, 1, 10, 20)),
        )

        val result = SmartNowEngine.suggest(input(now, recentEvents = events), catalog)

        assertTrue(result.isEmpty())
    }

    @Test
    fun `通用使用概率不改写正在上课`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(course(name = "羽毛球俱乐部1")),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:40")),
        ).copy(savedAt = cachedAt(now))
        val events = listOf(
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 30, 17, 20)),
            opened("jwxt.grades", LocalDateTime.of(2026, 12, 1, 17, 30)),
        )

        val result = SmartNowEngine.suggest(input(now, cached = cache, recentEvents = events), catalog)

        val cls = result.first { it.featureId == "jwxt.timetable" }
        assertEquals("课表 · 正在上课 16:00–17:40", cls.title)
        assertEquals(110, cls.score)
        assertTrue(result.any { it.featureId == "jwxt.grades" })
    }

    @Test
    fun `好用功能同样走通用模型`() {
        val now = at(15, 30)
        val events = listOf(
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 30, 15, 10)),
            opened("jwxt.grades", LocalDateTime.of(2026, 12, 1, 15, 5)),
            opened("sdgy.power", LocalDateTime.of(2026, 11, 30, 15, 15)),
            opened("sdgy.power", LocalDateTime.of(2026, 12, 1, 15, 25)),
        )

        val result = SmartNowEngine.suggest(input(now, recentEvents = events), catalog)

        assertEquals(
            listOf("sdgy.power", "jwxt.grades"),
            result.map { it.featureId },
        )
        assertTrue(result.all { it.title.isNotBlank() })
        assertTrue(result.all { it.reason.startsWith("近 7 天 2 天") })
    }

    @Test
    fun `通用入口不压过签到上课刷课`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(course(name = "羽毛球俱乐部1")),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:40")),
        ).copy(savedAt = cachedAt(now))
        val events = listOf(
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 30, 17, 20)),
            opened("jwxt.grades", LocalDateTime.of(2026, 12, 1, 17, 30)),
        )
        val study = SmartNowStudy(
            updatedAtMs = ms(now) - 60_000L,
            running = true,
            courseName = "线性代数",
            percent = 42,
        )

        val result = SmartNowEngine.suggest(
            input(now, cached = cache, sign = signAt(now), study = study, recentEvents = events),
            catalog,
        )

        assertEquals(3, result.size)
        assertTrue(result.none { it.featureId == "jwxt.grades" })
        assertEquals(listOf("cx.sign", "jwxt.timetable", "cx.courses"), result.map { it.featureId })
    }

    @Test
    fun `两条事项时补一条习惯`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(course(name = "羽毛球俱乐部1")),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:40")),
        ).copy(savedAt = cachedAt(now))
        val activities = listOf(
            SmartNowActivity("志愿服务", ms(now) + 2 * 60 * 60_000L, ms(now) + 4 * 60 * 60_000L, "图书馆"),
        )
        val events = listOf(
            opened("sdgy.pay", LocalDateTime.of(2026, 11, 30, 17, 20)),
            opened("sdgy.pay", LocalDateTime.of(2026, 12, 1, 17, 30)),
        )

        val result = SmartNowEngine.suggest(
            input(now, cached = cache, activities = activities, recentEvents = events),
            catalog,
        )

        assertEquals(
            listOf("jwxt.timetable", "pu.activities", "sdgy.pay"),
            result.map { it.featureId },
        )
        assertEquals(SmartNowKind.PRIMARY, result[0].kind)
        assertEquals(SmartNowKind.PRIMARY, result[1].kind)
        assertEquals(SmartNowKind.HABIT, result[2].kind)
    }

    @Test
    fun `三条事项时不补习惯`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(course(name = "羽毛球俱乐部1")),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:40")),
        ).copy(savedAt = cachedAt(now))
        val study = SmartNowStudy(
            updatedAtMs = ms(now) - 60_000L,
            running = true,
            courseName = "线性代数",
            percent = 42,
        )
        val events = listOf(
            opened("sdgy.pay", LocalDateTime.of(2026, 11, 30, 17, 20)),
            opened("sdgy.pay", LocalDateTime.of(2026, 12, 1, 17, 30)),
        )

        val result = SmartNowEngine.suggest(
            input(now, cached = cache, sign = signAt(now), study = study, recentEvents = events),
            catalog,
        )

        assertEquals(3, result.size)
        assertTrue(result.all { it.kind == SmartNowKind.PRIMARY })
        assertTrue(result.none { it.featureId == "sdgy.pay" })
    }

    @Test
    fun `事项超过三条时显示查看全部待办`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(course(name = "羽毛球俱乐部1")),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:40")),
        ).copy(savedAt = cachedAt(now))
        val study = SmartNowStudy(
            updatedAtMs = ms(now) - 60_000L,
            running = true,
            courseName = "线性代数",
            percent = 42,
        )

        val result = SmartNowEngine.suggest(
            input(
                now,
                cached = cache,
                sign = signAt(now),
                study = study,
                unread = SmartNowUnread(1, "考试通知", latestAtMs = 0L),
            ),
            catalog,
        )

        assertEquals(3, result.size)
        assertEquals(listOf("cx.sign", "jwxt.timetable"), result.take(2).map { it.featureId })
        val more = result.last()
        assertEquals(SmartNowKind.MORE, more.kind)
        assertEquals("查看全部待办", more.title)
        assertEquals(4, more.overflow.size)
        assertTrue(more.overflow.any { it.featureId == "cx.notices" })
    }

    @Test
    fun `低概率通用入口不替代明天首课`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(
                course(name = "羽毛球俱乐部1"),
                course(name = "大学英语", day = 3, startPeriod = 1, endPeriod = 2),
            ),
            jc(
                7 to ("16:00" to "16:45"),
                8 to ("16:50" to "17:40"),
                1 to ("08:00" to "08:45"),
                2 to ("08:50" to "09:35"),
            ),
        ).copy(savedAt = cachedAt(now))
        val activities = listOf(
            SmartNowActivity("志愿服务", ms(now) + 2 * 60 * 60_000L, ms(now) + 4 * 60 * 60_000L, "图书馆"),
        )
        // 时段内有 3 个活跃日，功能只在其中 2 天出现：概率 2/3 → 分数 62，低于明天首课 65。
        val events = listOf(
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 30, 17, 20)),
            opened("jwxt.grades", LocalDateTime.of(2026, 12, 1, 17, 30)),
            opened("cx.notices", LocalDateTime.of(2026, 11, 27, 17, 10)),
        )

        val result = SmartNowEngine.suggest(
            input(now, cached = cache, activities = activities, recentEvents = events),
            catalog,
        )

        assertEquals(
            listOf("jwxt.timetable", "jwxt.timetable", "pu.activities"),
            result.map { it.featureId },
        )
        assertEquals("课表 · 明天第一节 08:00", result[1].title)
    }

    @Test
    fun `通用入口不重复已有功能`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(course(name = "羽毛球俱乐部1")),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:40")),
        ).copy(savedAt = cachedAt(now))
        val events = listOf(
            opened("jwxt.timetable", LocalDateTime.of(2026, 11, 30, 17, 20)),
            opened("jwxt.timetable", LocalDateTime.of(2026, 12, 1, 17, 30)),
        )

        val result = SmartNowEngine.suggest(input(now, cached = cache, recentEvents = events), catalog)

        assertTrue(result.none { it.key == "routine-jwxt.timetable" })
        assertEquals("课表 · 正在上课 16:00–17:40", result.first().title)
    }

    @Test
    fun `无历史时预设入口作为低优先级补充`() {
        val now = at(12, 30)

        val result = SmartNowEngine.suggest(input(now), catalog)

        assertEquals(listOf("sdgy.pay", "pu.activities"), result.map { it.featureId })
        assertTrue(result.all { it.reason == "预设 · 这个时段常见" })
        assertTrue(result.all { it.score in 52..68 })
    }

    @Test
    fun `通用补充最多两条`() {
        val now = at(15, 30)
        val events = listOf(
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 30, 15, 10)),
            opened("jwxt.grades", LocalDateTime.of(2026, 12, 1, 15, 5)),
            opened("sdgy.power", LocalDateTime.of(2026, 11, 30, 15, 15)),
            opened("sdgy.power", LocalDateTime.of(2026, 12, 1, 15, 25)),
            opened("cx.notices", LocalDateTime.of(2026, 11, 30, 15, 20)),
            opened("cx.notices", LocalDateTime.of(2026, 12, 1, 15, 29)),
        )

        val result = SmartNowEngine.suggest(input(now, recentEvents = events), catalog)

        assertEquals(2, result.size)
        assertTrue(result.all { it.key.startsWith("routine-") })
    }

    @Test
    fun `换类日子的历史不改变原结果`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(course(name = "羽毛球俱乐部1")),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:40")),
        ).copy(savedAt = cachedAt(now))
        val weekendEvents = listOf(
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 28, 17, 20)),
            opened("jwxt.grades", LocalDateTime.of(2026, 11, 29, 17, 30)),
        )

        val baseline = SmartNowEngine.suggest(input(now, cached = cache), catalog)
        val withWeekend = SmartNowEngine.suggest(
            input(now, cached = cache, recentEvents = weekendEvents),
            catalog,
        )

        assertEquals(baseline, withWeekend)
        assertEquals("课表 · 正在上课 16:00–17:40", baseline.first().title)
    }

    @Test
    fun `没有打开历史时结果与原来一致`() {
        val now = at(17, 34)
        val cache = timetable(
            listOf(course(name = "羽毛球俱乐部1")),
            jc(7 to ("16:00" to "16:45"), 8 to ("16:50" to "17:40")),
        ).copy(savedAt = cachedAt(now))

        val baseline = SmartNowEngine.suggest(input(now, cached = cache), catalog)
        val withEmpty = SmartNowEngine.suggest(input(now, cached = cache, recentEvents = emptyList()), catalog)

        assertEquals(baseline, withEmpty)
        assertEquals("课表 · 正在上课 16:00–17:40", baseline.first().title)
    }

    @Test
    fun `通用入口标题带服务来源`() {
        val withServices = catalog.copy(
            services = mapOf("zhs.courses" to "知到", "cx.courses" to "学习通"),
        )

        assertEquals("知到 · 知到课程", SmartNowEngine.routineTitle(withServices, "zhs.courses"))
        assertEquals("学习通 · 我的课程", SmartNowEngine.routineTitle(withServices, "cx.courses"))
    }

    // ── 学期进度落后 ────────────────────────────────────────

    @Test
    fun `学期进度落后给出知到和学习通提醒`() {
        val term = TermProgressResult(
            week = 16,
            totalWeeks = 18,
            remaining = 2,
            termEnding = true,
            zhs = TermSourceLag(
                lagCount = 2,
                syncedCount = 5,
                unknownCount = 1,
                mayHaveMore = true,
                top = listOf(
                    TermCourseBrief("A", 40, passed = 40, total = 100),
                    TermCourseBrief("B", 55, passed = 55, total = 100),
                ),
                ageDays = 4,
            ),
            cx = TermSourceLag(
                lagCount = 1,
                syncedCount = 3,
                unknownCount = 2,
                mayHaveMore = false,
                top = listOf(TermCourseBrief("C", 12, passed = 12, total = 30)),
                ageDays = 3,
            ),
        )

        val result = SmartNowEngine.suggest(
            input(at(15, 0), termProgress = term),
            catalog,
        )

        val zhs = result.single { it.featureId == "zhs.courses" }
        assertEquals("知到 · 距学期结束 2 周，2 门课落后", zhs.title)
        assertEquals("《A》40% · 《B》55% · 最近 10 门 · 可能还有更多（4 天前）", zhs.reason)
        assertEquals(86, zhs.score)

        val cx = result.single { it.featureId == "cx.courses" }
        assertEquals("学习通 · 距学期结束 2 周，1 门课未完成", cx.title)
        assertEquals("《C》12/30 · 另 2 门进度未知（3 天前）", cx.reason)
        assertEquals(86, cx.score)
    }

    @Test
    fun `学期中段即使进度落后也不提醒`() {
        val mid = TermProgressResult(
            week = 10,
            totalWeeks = 18,
            remaining = 8,
            termEnding = false,
            zhs = TermSourceLag(
                lagCount = 1,
                syncedCount = 2,
                unknownCount = 0,
                mayHaveMore = false,
                top = listOf(TermCourseBrief("A", 10, passed = 10, total = 100)),
                ageDays = 0,
            ),
            cx = null,
        )

        val result = SmartNowEngine.suggest(input(at(15, 0), termProgress = mid), catalog)

        assertTrue(result.none { it.featureId == "zhs.courses" })
    }

    @Test
    fun `最多三条且不硬凑到三条`() {
        val now = at(10, 0)
        val cache = timetable(
            listOf(course(name = "高等数学")),
            jc(7 to ("10:15" to "11:00"), 8 to ("11:05" to "11:50")),
        ).copy(savedAt = cachedAt(now))
        val full = SmartNowEngine.suggest(
            input(
                now,
                cached = cache,
                exams = listOf(examAt()),
                sign = signAt(now),
            ),
            catalog,
        )
        val single = SmartNowEngine.suggest(
            input(at(15, 0), unread = SmartNowUnread(1, "作业提醒", latestAtMs = 0L)),
            catalog,
        )

        assertEquals(3, full.size)
        assertEquals(listOf("cx.sign", "jwxt.exams", "jwxt.timetable"), full.map { it.featureId })
        assertEquals(1, single.size)
    }
}
