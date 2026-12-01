package com.sdmu.guanlitong.data.smartnow

import com.sdmu.guanlitong.data.RecentFeatureEvent
import com.sdmu.guanlitong.data.cx.cxSignRemainingLabel
import com.sdmu.guanlitong.data.jwxt.CachedTimetable
import com.sdmu.guanlitong.data.jwxt.Course
import com.sdmu.guanlitong.data.jwxt.ExamItem
import com.sdmu.guanlitong.widget.CampusZone
import com.sdmu.guanlitong.widget.UpcomingClass
import com.sdmu.guanlitong.widget.formatClock
import com.sdmu.guanlitong.widget.teachingWeek
import com.sdmu.guanlitong.widget.upcomingClasses
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import java.util.Locale

/** 建议的层级；只用于引擎内部分流，不进入界面文案。 */
enum class SmartNowKind {
    /** 事项层：考试、上课、签到、刷课、重要通知等「现在必须知道」的内容。 */
    PRIMARY,

    /** 习惯层：DailyRoutine 的时段概率补充，只在事项层不足 3 条时填剩余位置。 */
    HABIT,

    /** 事项超过 3 条时的「查看全部待办」入口，[SmartNowSuggestion.overflow] 带全部事项。 */
    MORE,
}

/**
 * 「现在可以做」里的一条内容。
 *
 * [title] 是卡片上直接能读到的结论（如「课表 · 今天第一节 16:00」），[reason] 是具体对象
 * （课名/教室、考试地点），点整行进入 [featureId] 对应页面。不展示任何付款码或凭据。
 * [kind] 区分事项层/习惯层/更多入口；[overflow] 只在 [SmartNowKind.MORE] 时有值。
 */
data class SmartNowSuggestion(
    val featureId: String,
    val title: String,
    val reason: String,
    val score: Int,
    val key: String,
    val kind: SmartNowKind = SmartNowKind.PRIMARY,
    val overflow: List<SmartNowSuggestion> = emptyList(),
)

/** 考试缓存可用性；null 表示调用方未提供，按已同步处理。 */
data class SmartNowExamState(
    val loggedIn: Boolean,
    val configured: Boolean,
    val cachePresent: Boolean,
)

/** 进行中的签到快照；账号匹配在读取端完成，时效与过期条目由引擎再校验。 */
data class SmartNowSign(
    val updatedAtMs: Long,
    val items: List<SmartNowSignItem>,
)

/** 一条进行中的签到；[endsAtMs] 为 0 表示上游没给结束时间。 */
data class SmartNowSignItem(
    val courseName: String,
    val modeLabel: String,
    val endsAtMs: Long,
)

/** 刷课任务快照；[percent] 为 null 表示总任务点未知，不编百分比。 */
data class SmartNowStudy(
    val updatedAtMs: Long,
    val running: Boolean,
    val courseName: String,
    val percent: Int? = null,
)

/**
 * 本地收件箱里可可靠判断的重要未读。
 *
 * 只统计 NOTICE/EXAM 类型、本地未读的条目；没有结构化截止时间，所以不解析正文、
 * 不猜截止、不写「适用学生」，只展示真实条数、标题和时间。
 */
data class SmartNowUnread(
    val importantCount: Int,
    val latestTitle: String,
    val latestAtMs: Long = 0,
)

/** 第二课堂活动；时间已解析成 epoch 毫秒，解析失败的活动不传进来。 */
data class SmartNowActivity(
    val name: String,
    val startMs: Long,
    val endMs: Long,
    val place: String = "",
)

/** 校园网自动认证的本地结果；只有 [failed] 才提示，开关本身不代表离线。 */
data class SmartNowNetwork(
    val attemptedAtMs: Long,
    val failed: Boolean,
    val message: String = "",
)

/** 本地情境快照；只读缓存，不联网、不生成凭据。 */
data class SmartNowInput(
    val now: LocalDateTime,
    val cached: CachedTimetable?,
    val exams: List<ExamItem>,
    /** 近 7 天打开事件：用于同分排序，也喂给 DailyRoutine 补充通用入口。 */
    val recentEvents: List<RecentFeatureEvent> = emptyList(),
    val sign: SmartNowSign? = null,
    val study: SmartNowStudy? = null,
    val unread: SmartNowUnread? = null,
    val activities: List<SmartNowActivity> = emptyList(),
    /** 第二课堂首页缓存是否仍处于协调器的默认有效期内；未知/过期时活动不参与推荐。 */
    val activitiesFresh: Boolean = false,
    val network: SmartNowNetwork? = null,
    val examState: SmartNowExamState? = null,
    /** 学期进度落后判定结果；null 表示没有课表或数据不足，不产出提醒。 */
    val termProgress: TermProgressResult? = null,
)

/** 可用功能目录：空闲教室取运行时真实 ID，找不到就不给行动项。 */
data class SmartNowCatalog(
    val titles: Map<String, String>,
    val freeClassroomId: String?,
    /** 功能所属服务名；通用入口用它区分学习通/知到的同名“我的课程”。 */
    val services: Map<String, String> = emptyMap(),
)

/**
 * 概览「现在可以做」的纯规则引擎。
 *
 * 严格两层，互不混分：
 * - 事项层：签到、考试、正在/即将上课、刷课、校园网失败、活动/未读、首课/空档等按紧急度
 *   排序，完全不看打开历史。事项 ≥3 条时占满卡片，不能被习惯挤掉；超过 3 条时显示
 *   前 2 条 + 「查看全部待办」，由界面弹层展示全部事项。
 * - 习惯层：[DailyRoutine] 的「弱校园先验 + 24 小时使用概率」只在事项不足 3 条时填剩余
 *   位置（事项 2 条补 1 条，事项 1 条补 2 条），所有功能共用同一套模型，最多 2 条。
 *   真实打开达到 2 个不同日期时用「近 7 天 N 天这个时段常用」，否则标注「预设 · 这个时段常见」。
 *
 * 每条都只来自本地缓存，不联网、不生成凭据；来源过期、账号不匹配或已结束的条目直接丢弃。
 * 没有值得展示的内容就返回空，不硬凑。
 */
object SmartNowEngine {

    const val TIMETABLE_ID = "jwxt.timetable"
    const val EXAMS_ID = "jwxt.exams"
    const val CX_SIGN_ID = "cx.sign"
    const val CX_NOTICES_ID = "cx.notices"
    const val CX_STUDY_ID = "cx.courses"
    const val ZHS_COURSES_ID = "zhs.courses"
    const val PU_ACTIVITIES_ID = "pu.activities"
    const val SRUN_LOGIN_ID = "srun.login"
    const val MORE_ID = "smartnow.more"

    /** 签到每 5 分钟（有活动时 90 秒）扫一轮，超过三轮没更新就当作陈旧快照。 */
    private const val SIGN_MAX_AGE_MS = 15L * 60 * 1000
    /** 刷课运行中状态更新远快于此；超过说明任务多半已中断，不再当作进行中。 */
    private const val STUDY_MAX_AGE_MS = 15L * 60 * 1000
    /** 第二课堂只提前看 24 小时内开始或正在进行的活动。 */
    private const val ACTIVITY_WINDOW_MS = 24L * 60 * 60 * 1000
    /** 校园网失败只提示半小时内最近一次，避免很久以前的结果一直挂着。 */
    private const val NETWORK_MAX_AGE_MS = 30L * 60 * 1000
    /** 考试提前看 48 小时，覆盖「今晚看明早/后早」的场景。 */
    private const val EXAM_WINDOW_MS = 48L * 60 * 60 * 1000

    /** 缓存有效期与统一刷新协调器一致；未知、未来时间戳或已过期都不可信。 */
    fun isActivityCacheFresh(
        savedAt: Long?,
        nowMs: Long,
        ttlMs: Long = com.sdmu.guanlitong.data.refresh.RefreshGatePolicy.DEFAULT_TTL_MS,
    ): Boolean {
        if (savedAt == null || savedAt <= 0L || ttlMs <= 0L) return false
        val age = nowMs - savedAt
        return age in 0 until ttlMs
    }

    private const val SCORE_SIGN = 120
    private const val SCORE_EXAM_ONGOING = 116
    private const val SCORE_CLASS_ONGOING = 110
    private const val SCORE_EXAM_SOON = 108
    private const val SCORE_CLASS_SOON = 100
    private const val SCORE_EXAM_UNSYNCED = 90
    private const val SCORE_STUDY = 85
    private const val SCORE_TERM_PROGRESS = 86
    private const val SCORE_NETWORK = 80
    /** 普通活动仅作低优先级补充，不挤占签到、考试、课程等更重要事项。 */
    private const val SCORE_ACTIVITY = 45
    private const val SCORE_UNREAD = 72
    private const val SCORE_CLASS_FIRST = 65
    private const val SCORE_FREE_ROOM = 55

    /** 通用习惯入口最多补 2 条；分数映射到 52–68，低于第二课堂/未读，高于空档。 */
    private const val ROUTINE_MAX = 2
    private const val ROUTINE_SCAN = 6
    private const val ROUTINE_SCORE_BASE = 52
    private const val ROUTINE_SCORE_SPAN = 16

    fun suggest(
        input: SmartNowInput,
        catalog: SmartNowCatalog,
        limit: Int = 3,
    ): List<SmartNowSuggestion> {
        if (limit <= 0) return emptyList()
        val now = input.now
        val nowMs = now.atZone(CampusZone).toInstant().toEpochMilli()
        val upcoming = input.cached
            ?.let { upcomingClasses(it.timetable, it.savedAt, now, limit = 12) }
            .orEmpty()
        val candidates = mutableListOf<SmartNowSuggestion>()

        signSummary(input.sign, nowMs, catalog, candidates)
        examStatusSummary(input.examState, catalog, candidates)
        val examUnsynced = input.examState?.let { it.loggedIn && it.configured && !it.cachePresent } == true
        if (!examUnsynced) examSummary(input.exams, now, catalog, candidates)
        classSummary(input, upcoming, catalog, candidates)
        termProgressSummary(input.termProgress, catalog, candidates)
        studySummary(input.study, nowMs, catalog, candidates)
        networkSummary(input.network, nowMs, catalog, candidates)
        activitySummary(input.activities, input.activitiesFresh, nowMs, catalog, candidates)
        unreadSummary(input.unread, now, catalog, candidates)
        freeClassroomAction(upcoming, catalog, candidates)

        // 事项层：只看紧急度，不读打开历史，也不叠加习惯分数。
        val primary = candidates
            .filter { it.featureId in catalog.titles }
            // 按来源 key 去重：课表的「即将上课」和「明天第一节」是两条不同内容，
            // 按 featureId 去重会把后一条吞掉，等于白少一条推荐。
            .groupBy { it.key }
            .map { (_, group) -> group.maxByOrNull { it.score }!! }
            // 事项层完全不看打开历史：只按紧急度/截止时间，同分按功能 id 稳定排序。
            .sortedWith(
                compareByDescending<SmartNowSuggestion> { it.score }
                    .thenBy { it.featureId },
            )

        val taken = primary.map { it.featureId }.toSet()
        val habits = DailyRoutine.candidates(input.recentEvents, now, limit = ROUTINE_SCAN)
            .filter { it.featureId in catalog.titles && it.featureId !in taken }
            .take(ROUTINE_MAX)
            .map { candidate ->
                SmartNowSuggestion(
                    featureId = candidate.featureId,
                    title = routineTitle(catalog, candidate.featureId),
                    reason = if (candidate.featureDays >= DailyRoutine.MIN_DISTINCT_DAYS) {
                        "近 7 天 ${candidate.featureDays} 天这个时段常用"
                    } else {
                        "预设 · 这个时段常见"
                    },
                    score = routineScore(candidate.probability),
                    key = "routine-${candidate.featureId}",
                    kind = SmartNowKind.HABIT,
                )
            }

        return when {
            primary.size > limit -> {
                // 事项超过上限时不静默裁掉：前两条 + 查看全部（overflow 带完整事项列表）。
                primary.take((limit - 1).coerceAtLeast(0)) + moreSuggestion(primary)
            }
            else -> primary + habits.take((limit - primary.size).coerceAtLeast(0))
        }.take(limit)
    }

    private fun moreSuggestion(primary: List<SmartNowSuggestion>): SmartNowSuggestion =
        SmartNowSuggestion(
            featureId = MORE_ID,
            title = "查看全部待办",
            reason = "还有 ${primary.size - 2} 条重要事项",
            score = 0,
            key = "more",
            kind = SmartNowKind.MORE,
            overflow = primary,
        )

    /** 概率 0→52、1→68：只影响习惯层内部排序。 */
    private fun routineScore(probability: Double): Int =
        (ROUTINE_SCORE_BASE + probability.coerceIn(0.0, 1.0) * ROUTINE_SCORE_SPAN).roundToInt()

    /** 通用入口带服务来源，避免学习通/知到都叫“我的课程”时分不清。 */
    internal fun routineTitle(catalog: SmartNowCatalog, featureId: String): String =
        listOfNotNull(catalog.services[featureId], catalog.titles[featureId]).joinToString(" · ")

    // ── 课表摘要 ─────────────────────────────────────────────

    private fun classSummary(
        input: SmartNowInput,
        upcoming: List<UpcomingClass>,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        if (TIMETABLE_ID !in catalog.titles) return
        val now = input.now
        val today = now.toLocalDate()

        val ongoing = upcoming.firstOrNull { it.isOngoing }
        val soon = if (ongoing == null) {
            upcoming.firstOrNull { !it.isOngoing && (it.minutesUntil ?: Long.MAX_VALUE) in 0..20 }
        } else {
            null
        }
        when {
            ongoing != null -> {
                // 课表只按真实时间显示；付款等完成事件不会降权或改写正在上课。
                out += classItem(
                    ongoing,
                    "课表 · 正在上课 ${ongoing.timeLabel}",
                    SCORE_CLASS_ONGOING,
                    "class-ongoing",
                )
            }
            soon != null -> {
                val clock = soon.start?.let(::formatClock).orEmpty()
                out += classItem(soon, "课表 · 即将上课 $clock".trim(), SCORE_CLASS_SOON, "class-soon")
            }
        }

        // 今天最近的一节已被「正在/即将上课」占用：首课摘要跳过今天，改给明天（或后天）的第一节。
        // 否则同一节课会生成两条，feature 去重后另一条内容就白占了名额。
        val target: UpcomingClass
        val word: String
        if (ongoing != null || soon != null) {
            val tomorrow = today.plusDays(1)
            val next = upcoming.firstOrNull { it.date == tomorrow }
                ?: upcoming.firstOrNull { it.date == tomorrow.plusDays(1) }
                ?: return
            target = next
            word = if (next.date == tomorrow) "明天第一节" else "后天第一节"
        } else {
            val firstToday = upcoming.firstOrNull { it.date == today }
            val firstTomorrow = upcoming.firstOrNull { it.date == today.plusDays(1) }
            // 晚上先给明天的首课；午夜后 today 已经是新的一天，只按今天算，不会写错日期。
            when {
                now.hour >= 20 && firstTomorrow != null -> {
                    target = firstTomorrow
                    word = "明天第一节"
                }
                firstToday != null -> {
                    target = firstToday
                    word = if (isDayFirst(input.cached, today, firstToday)) "今天第一节" else "今天"
                }
                firstTomorrow != null -> {
                    target = firstTomorrow
                    word = "明天第一节"
                }
                else -> return
            }
        }
        val clock = target.start?.let(::formatClock) ?: target.timeLabel
        out += classItem(target, "课表 · $word $clock".trim(), SCORE_CLASS_FIRST, "class-first")
    }

    /** 选中的课是不是当天最早的一节；课表缓存缺失时按「今天」保守表述。 */
    private fun isDayFirst(cached: CachedTimetable?, today: LocalDate, chosen: UpcomingClass): Boolean {
        val timetable = cached?.timetable ?: return true
        val week = teachingWeek(timetable, cached.savedAt, today) ?: return true
        val todays = timetable.coursesInWeek(week)
            .filter { it.dayOfWeek == today.dayOfWeek.value }
            .sortedWith(compareBy<Course> { it.startPeriod }.thenBy { it.name })
        val first = todays.firstOrNull() ?: return true
        return first.name == chosen.course.name &&
            first.startPeriod == chosen.course.startPeriod &&
            first.endPeriod == chosen.course.endPeriod
    }

    private fun classItem(
        item: UpcomingClass,
        title: String,
        score: Int,
        key: String,
    ): SmartNowSuggestion {
        val detail = buildString {
            append(item.course.name)
            item.course.room.takeIf { it.isNotBlank() }?.let { append(" · @$it") }
        }
        return SmartNowSuggestion(TIMETABLE_ID, title, detail, score, key)
    }

    // ── 有真实空档才给行动项 ─────────────────────────────────

    private fun freeClassroomAction(
        upcoming: List<UpcomingClass>,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        val freeId = catalog.freeClassroomId ?: return
        if (freeId !in catalog.titles) return
        val next = upcoming.firstOrNull { !it.isOngoing } ?: return
        val minutes = next.minutesUntil ?: return
        if (minutes !in 45..120) return
        out += SmartNowSuggestion(
            featureId = freeId,
            title = "查空闲教室",
            reason = "离下节课还有 $minutes 分钟",
            score = SCORE_FREE_ROOM,
            key = "free-classroom",
        )
    }

    // ── 考试摘要 ─────────────────────────────────────────────

    /**
     * 已登录且配置了教务地址、但考试缓存不存在时，提示「未同步」而不是当作没考试。
     * 未登录或未配置地址时什么都不加，避免伪造「没有考试」。
     */
    private fun examStatusSummary(
        state: SmartNowExamState?,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        if (EXAMS_ID !in catalog.titles) return
        state ?: return
        if (!state.loggedIn || !state.configured || state.cachePresent) return
        out += SmartNowSuggestion(
            featureId = EXAMS_ID,
            title = "考试安排未同步",
            reason = "打开考试页刷新",
            score = SCORE_EXAM_UNSYNCED,
            key = "exam-unsynced",
        )
    }

    private fun examSummary(
        exams: List<ExamItem>,
        now: LocalDateTime,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        if (EXAMS_ID !in catalog.titles) return
        val nowMs = now.atZone(CampusZone).toInstant().toEpochMilli()
        val today = now.toLocalDate()
        val parsed = exams.mapNotNull { exam ->
            val window = examWindow(exam) ?: return@mapNotNull null
            exam to window
        }
        val ongoing = parsed
            .filter { (_, window) -> window.startMs <= nowMs && (window.endMs ?: 0L) > nowMs }
            .minByOrNull { it.second.startMs }
        val upcoming = parsed
            .filter { (_, window) -> window.startMs > nowMs }
            .minByOrNull { it.second.startMs }
        val chosen = ongoing ?: upcoming
        val withinWindow = chosen?.takeIf { (_, window) ->
            window.startMs <= nowMs || window.startMs - nowMs <= EXAM_WINDOW_MS
        } ?: return

        val (exam, window) = withinWindow
        val isOngoing = window.startMs <= nowMs
        val detail = buildString {
            append(exam.name)
            exam.location.takeIf { it.isNotBlank() }?.let { append(" · @$it") }
        }
        val title = if (isOngoing) {
            "考试 · 正在考试"
        } else {
            val dayWord = when (examDate(exam)) {
                today -> "今天"
                today.plusDays(1) -> "明天"
                today.plusDays(2) -> "后天"
                null -> ""
                else -> examDate(exam)!!.let { "${it.monthValue}/${it.dayOfMonth}" }
            }
            val period = when {
                examStartHour(exam) < 6 -> "凌晨"
                examStartHour(exam) < 12 -> "上午"
                examStartHour(exam) < 18 -> "下午"
                else -> "晚上"
            }
            val clock = exam.start.takeIf { it.isNotBlank() }.orEmpty()
            val dayPeriod = if (dayWord.length > 2) "$dayWord $period" else "$dayWord$period"
            "考试 · $dayPeriod $clock".trim()
        }
        out += SmartNowSuggestion(
            EXAMS_ID,
            title,
            detail,
            if (isOngoing) SCORE_EXAM_ONGOING else SCORE_EXAM_SOON,
            "exam",
        )
    }

    // ── 学期进度落后 ────────────────────────────────────────

    private fun termProgressSummary(
        term: TermProgressResult?,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        term ?: return
        // 只有临近学期末才提醒；学期中段的落后不进入下一步该做什么。
        if (!term.termEnding) return
        term.zhs?.takeIf { it.lagCount > 0 && ZHS_COURSES_ID in catalog.titles }?.let { lag ->
            out += SmartNowSuggestion(
                featureId = ZHS_COURSES_ID,
                title = "知到 · 距学期结束 ${term.remaining} 周，${lag.lagCount} 门课落后",
                reason = zhsTermReason(lag),
                score = SCORE_TERM_PROGRESS,
                key = "term-zhs",
            )
        }
        term.cx?.takeIf { it.lagCount > 0 && CX_STUDY_ID in catalog.titles }?.let { lag ->
            out += SmartNowSuggestion(
                featureId = CX_STUDY_ID,
                title = "学习通 · 距学期结束 ${term.remaining} 周，${lag.lagCount} 门课未完成",
                reason = cxTermReason(lag),
                score = SCORE_TERM_PROGRESS,
                key = "term-cx",
            )
        }
    }

    private fun zhsTermReason(lag: TermSourceLag): String = buildString {
        append(lag.top.joinToString(" · ") { "《${it.name}》${it.percent}%" })
        append(" · 最近 10 门")
        if (lag.mayHaveMore) append(" · 可能还有更多")
        if (lag.ageDays >= 3) append("（${lag.ageDays} 天前）")
    }

    private fun cxTermReason(lag: TermSourceLag): String = buildString {
        append(lag.top.joinToString(" · ") { "《${it.name}》${it.passed}/${it.total}" })
        if (lag.unknownCount > 0) append(" · 另 ${lag.unknownCount} 门进度未知")
        if (lag.ageDays >= 3) append("（${lag.ageDays} 天前）")
    }

    // ── 学习通签到 / 刷课 / 未读 ─────────────────────────────

    private fun signSummary(
        sign: SmartNowSign?,
        nowMs: Long,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        if (CX_SIGN_ID !in catalog.titles) return
        sign ?: return
        if (sign.updatedAtMs <= 0L || nowMs - sign.updatedAtMs > SIGN_MAX_AGE_MS) return
        val current = sign.items
            .filter { it.endsAtMs <= 0L || it.endsAtMs > nowMs }
            .sortedBy { it.endsAtMs.takeIf { ms -> ms > 0L } ?: Long.MAX_VALUE }
        val first = current.firstOrNull() ?: return
        val remaining = cxSignRemainingLabel(first.endsAtMs, nowMs)
        val title = if (remaining.isBlank()) "签到 · 进行中" else "签到 · $remaining"
        val detail = buildString {
            append(first.courseName.ifBlank { "学习通签到" })
            first.modeLabel.takeIf { it.isNotBlank() }?.let { append(" · $it") }
            if (current.size > 1) append(" · 等 ${current.size} 个")
        }
        out += SmartNowSuggestion(CX_SIGN_ID, title, detail, SCORE_SIGN, "cx-sign")
    }

    private fun studySummary(
        study: SmartNowStudy?,
        nowMs: Long,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        if (CX_STUDY_ID !in catalog.titles) return
        study ?: return
        if (!study.running) return
        if (study.updatedAtMs <= 0L || nowMs - study.updatedAtMs > STUDY_MAX_AGE_MS) return
        val course = study.courseName.trim()
        if (course.isEmpty()) return
        val percent = study.percent?.coerceIn(0, 100)
        val title = if (percent != null) "刷课 · $percent%" else "刷课 · 进行中"
        out += SmartNowSuggestion(CX_STUDY_ID, title, course, SCORE_STUDY, "cx-study")
    }

    private fun unreadSummary(
        unread: SmartNowUnread?,
        now: LocalDateTime,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        if (CX_NOTICES_ID !in catalog.titles) return
        unread ?: return
        if (unread.importantCount <= 0) return
        val reason = buildString {
            append(unread.latestTitle.ifBlank { "通知" })
            unread.latestAtMs.takeIf { it > 0L }?.let { append(" · ${noticeTimeLabel(it, now)}") }
        }
        out += SmartNowSuggestion(
            featureId = CX_NOTICES_ID,
            title = "学习通 · ${unread.importantCount} 条未读",
            reason = reason,
            score = SCORE_UNREAD,
            key = "cx-unread",
        )
    }

    /** 通知时间只展示真实收到时间：当天写钟点，跨天带日期。 */
    private fun noticeTimeLabel(atMs: Long, now: LocalDateTime): String {
        val at = Instant.ofEpochMilli(atMs).atZone(CampusZone)
        val clock = at.toLocalTime().format(TIME_FMT)
        return if (at.toLocalDate() == now.toLocalDate()) {
            clock
        } else {
            "${at.monthValue}/${at.dayOfMonth} $clock"
        }
    }

    // ── 校园网：只报明确失败 ────────────────────────────────

    private fun networkSummary(
        network: SmartNowNetwork?,
        nowMs: Long,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        if (SRUN_LOGIN_ID !in catalog.titles) return
        network ?: return
        if (!network.failed) return
        if (network.attemptedAtMs <= 0L || nowMs - network.attemptedAtMs > NETWORK_MAX_AGE_MS) return
        out += SmartNowSuggestion(
            featureId = SRUN_LOGIN_ID,
            title = "校园网 · 自动认证失败",
            reason = network.message.ifBlank { "打开校园网页面重试" },
            score = SCORE_NETWORK,
            key = "srun",
        )
    }

    // ── 第二课堂近期活动 ─────────────────────────────────────

    private fun activitySummary(
        activities: List<SmartNowActivity>,
        cacheFresh: Boolean,
        nowMs: Long,
        catalog: SmartNowCatalog,
        out: MutableList<SmartNowSuggestion>,
    ) {
        if (PU_ACTIVITIES_ID !in catalog.titles || !cacheFresh) return
        val named = activities.filter { it.name.isNotBlank() }
        val ongoing = named
            .filter { it.startMs in 1..nowMs && it.endMs > nowMs }
            .minByOrNull { it.endMs }
        val upcoming = named
            .filter { it.startMs > nowMs && it.startMs - nowMs <= ACTIVITY_WINDOW_MS }
            .minByOrNull { it.startMs }
        val chosen = ongoing ?: upcoming ?: return
        val detail = buildString {
            append(chosen.name)
            chosen.place.takeIf { it.isNotBlank() }?.let { append(" · @$it") }
        }
        out += SmartNowSuggestion(
            featureId = PU_ACTIVITIES_ID,
            title = "第二课堂 · 近期活动",
            reason = detail,
            score = SCORE_ACTIVITY,
            key = "pu-activity",
        )
    }

    private fun examStartHour(exam: ExamItem): Int =
        exam.start.substringBefore(':').toIntOrNull() ?: 0

    private fun examDate(exam: ExamItem): LocalDate? =
        runCatching { LocalDate.parse(exam.date, DATE_FMT) }.getOrNull()

    private data class ExamWindow(val startMs: Long, val endMs: Long?)

    /**
     * 考试时间窗；结束时间缺失时 [ExamWindow.endMs] 为 null，不推断考到 23:59，
     * 开考后无法判断是否还在进行就不当作进行中。
     */
    private fun examWindow(exam: ExamItem): ExamWindow? {
        if (exam.date.isBlank()) return null
        val date = runCatching { LocalDate.parse(exam.date, DATE_FMT) }.getOrNull() ?: return null
        val start = parseTime(exam.start) ?: return null
        val startMs = date.atTime(start).atZone(CampusZone).toInstant().toEpochMilli()
        val endMs = parseTime(exam.end)?.let { end ->
            date.atTime(end).atZone(CampusZone).toInstant().toEpochMilli()
        }
        return ExamWindow(startMs, endMs)
    }

    private fun parseTime(raw: String): LocalTime? {
        val text = raw.trim()
        if (text.isBlank()) return null
        return runCatching { LocalTime.parse(text, TIME_FMT) }.getOrNull()
    }

    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.CHINA)
}
