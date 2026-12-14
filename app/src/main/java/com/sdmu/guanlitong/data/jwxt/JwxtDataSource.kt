package com.sdmu.guanlitong.data.jwxt

/**
 * 教务原生页使用的数据源。
 *
 * 官方和教务助手两套实现暴露同一组方法，页面只依赖这个接口。
 */
interface JwxtDataSource {
    /** [xnm]/[xqm] 为空表示当前学期；来源不支持历史学期时会忽略这两个参数。 */
    suspend fun fetchTimetable(xnm: String = "", xqm: String = ""): Timetable

    suspend fun fetchGrades(): List<GradeItem>

    suspend fun fetchExams(): List<ExamItem>

    // ── 学业、重修、教学计划、教材、个人信息 ─────────────────

    /** [studentId] 是教务学号；教务助手由后端代查，会忽略这个参数。 */
    suspend fun fetchAcademicStatus(studentId: String): AcademicStatus

    suspend fun fetchAcademicCourses(studentId: String, nodeId: String): AcademicCourseList

    suspend fun fetchAcademicWarning(studentId: String): List<WarningCategory>

    /** 重修筛选的可选值；来源没有提供时返回空，页面从已加载数据里归纳。 */
    suspend fun fetchRetakeOptions(): RetakeOptions = RetakeOptions()

    suspend fun fetchRetakeCourses(
        year: String,
        term: String,
        departmentId: String,
        categoryId: String,
        page: Int,
    ): RetakePage

    suspend fun fetchTeachingPlans(page: Int = 1): List<TeachingPlanItem>

    suspend fun fetchTeachingPlanDetail(planId: String): TeachingPlanDetail

    suspend fun fetchTextbooks(year: String, term: String, status: String, page: Int): TextbookPage

    suspend fun fetchTextbookOrders(year: String, term: String, page: Int): TextbookOrderPage

    /** 预订/退订单个教学班；写请求由 Relogin 包装最多自动重试一次。 */
    suspend fun setTextbookOrdered(jxbId: String, ordered: Boolean): TextbookOrderResult

    suspend fun fetchTextbookOptions(): TextbookOptions = TextbookOptions()

    suspend fun fetchStudentProfile(): StudentProfile

    suspend fun queryCourses(keyword: String): SelectionStatus

    suspend fun selectionTabs(): List<SelectionTab> = emptyList()
    suspend fun selectionLines(): SelectionLines = SelectionLines()
    suspend fun selectLine(line: String): OperationResult = OperationResult(false, "当前来源不支持线路切换")

    /** 下拉刷新时丢弃入口页与 Display 的旧上下文，重新读取当前选课批次开关。 */
    fun refreshSelectionContext() {}
    suspend fun queryCourses(keyword: String, tab: SelectionTab?, page: Int): SelectionStatus =
        queryCourses(keyword)
    suspend fun choose(course: SelectionCourse, klass: TeachingClass): OperationResult =
        choose(course.kchId, klass.doJxbId.ifBlank { klass.jxbId }, course.name)
    suspend fun drop(course: ChosenCourse): OperationResult =
        drop(course.kchId, course.doJxbId.ifBlank { course.jxbId })

    suspend fun classes(course: SelectionCourse): List<TeachingClass>

    suspend fun fetchChosen(): List<ChosenCourse>

    suspend fun choose(
        kchId: String,
        doJxbId: String,
        courseName: String,
    ): OperationResult

    suspend fun drop(kchId: String, doJxbId: String): OperationResult

    // ── 抢课任务（仅教务助手支持） ──────────────────────────

    suspend fun fetchTasks(): List<GrabTaskInfo> =
        throw JwxtException("当前数据来源不支持抢课任务，请切换到教务助手")

    suspend fun createTask(
        course: SelectionCourse,
        klass: TeachingClass,
    ): OperationResult = throw JwxtException("当前数据来源不支持抢课任务，请切换到教务助手")

    suspend fun cancelTask(taskId: Int): OperationResult =
        throw JwxtException("当前数据来源不支持抢课任务，请切换到教务助手")

    suspend fun fetchTask(taskId: Int): GrabTaskInfo =
        throw JwxtException("当前数据来源不支持抢课任务，请切换到教务助手")

    /** 任务日志；[afterId] > 0 时只取该条之后的增量。 */
    suspend fun fetchLogs(taskId: Int, afterId: Int = 0): List<GrabLogInfo> =
        throw JwxtException("当前数据来源不支持抢课任务，请切换到教务助手")
}

private class OfficialJwxtDataSource(
    private val baseUrl: String,
    private val cookie: String,
) : JwxtDataSource {

    private val api: JwxtApiClient by lazy { JwxtApiClient(baseUrl, cookie) }

    override suspend fun fetchTimetable(xnm: String, xqm: String): Timetable =
        JwxtClient(baseUrl, cookie).fetch(xnm, xqm)

    override suspend fun fetchGrades(): List<GradeItem> = api.fetchGrades()

    override suspend fun fetchExams(): List<ExamItem> = api.fetchExams()

    override suspend fun fetchAcademicStatus(studentId: String): AcademicStatus =
        api.fetchAcademicStatus(studentId)

    override suspend fun fetchAcademicCourses(studentId: String, nodeId: String): AcademicCourseList =
        api.fetchAcademicCourses(studentId, nodeId)

    override suspend fun fetchAcademicWarning(studentId: String): List<WarningCategory> =
        api.fetchAcademicWarning(studentId)

    override suspend fun fetchRetakeOptions(): RetakeOptions = api.fetchRetakeOptions()

    override suspend fun fetchRetakeCourses(
        year: String,
        term: String,
        departmentId: String,
        categoryId: String,
        page: Int,
    ): RetakePage = api.fetchRetakeCourses(year, term, departmentId, categoryId, page)

    override suspend fun fetchTeachingPlans(page: Int): List<TeachingPlanItem> =
        api.fetchTeachingPlans(page)

    override suspend fun fetchTeachingPlanDetail(planId: String): TeachingPlanDetail =
        TeachingPlanDetail(
            requirements = api.fetchTeachingPlanRequirements(planId),
            courses = api.fetchTeachingPlanCourses(planId),
        )

    override suspend fun fetchTextbooks(
        year: String,
        term: String,
        status: String,
        page: Int,
    ): TextbookPage = api.fetchTextbooks(year, term, status, page)

    override suspend fun fetchTextbookOrders(year: String, term: String, page: Int): TextbookOrderPage =
        api.fetchTextbookOrders(year, term, page)

    override suspend fun setTextbookOrdered(jxbId: String, ordered: Boolean): TextbookOrderResult =
        api.setTextbookOrdered(jxbId, ordered)

    override suspend fun fetchTextbookOptions(): TextbookOptions = api.fetchTextbookOptions()

    override suspend fun fetchStudentProfile(): StudentProfile = api.fetchStudentProfile()

    override suspend fun queryCourses(keyword: String): SelectionStatus = api.queryCourses(keyword)

    override suspend fun selectionTabs(): List<SelectionTab> = api.selectionTabs()

    override fun refreshSelectionContext() = api.invalidateSelectionContext()

    override suspend fun queryCourses(keyword: String, tab: SelectionTab?, page: Int): SelectionStatus =
        api.queryCourses(keyword, tab, page)

    override suspend fun choose(course: SelectionCourse, klass: TeachingClass): OperationResult =
        api.choose(course, klass)

    override suspend fun classes(course: SelectionCourse): List<TeachingClass> = api.classes(course)

    override suspend fun fetchChosen(): List<ChosenCourse> = api.fetchChosen()

    override suspend fun choose(
        kchId: String,
        doJxbId: String,
        courseName: String,
    ): OperationResult = api.choose(kchId, doJxbId, courseName)

    override suspend fun drop(kchId: String, doJxbId: String): OperationResult =
        api.drop(kchId, doJxbId)
}

private class GrabJwxtDataSource(baseUrl: String, cookie: String) : JwxtDataSource {

    private val api = GrabApiClient(baseUrl, cookie)

    override suspend fun selectionTabs() = api.selectionTabs()
    override suspend fun selectionLines() = api.selectionLines()
    override suspend fun selectLine(line: String) = api.selectLine(line)
    override suspend fun queryCourses(keyword: String, tab: SelectionTab?, page: Int) =
        api.queryCourses(keyword, tab, page)
    override suspend fun choose(course: SelectionCourse, klass: TeachingClass) = api.choose(course, klass)
    override suspend fun drop(course: ChosenCourse) = api.drop(course)

    override suspend fun fetchTimetable(xnm: String, xqm: String): Timetable =
        api.fetchTimetable(xnm, xqm)

    override suspend fun fetchGrades(): List<GradeItem> = api.fetchGrades()

    override suspend fun fetchExams(): List<ExamItem> = api.fetchExams()

    override suspend fun fetchAcademicStatus(studentId: String): AcademicStatus =
        api.fetchAcademicStatus()

    override suspend fun fetchAcademicCourses(studentId: String, nodeId: String): AcademicCourseList =
        api.fetchAcademicCourses(nodeId)

    override suspend fun fetchAcademicWarning(studentId: String): List<WarningCategory> =
        api.fetchAcademicWarning()

    override suspend fun fetchRetakeCourses(
        year: String,
        term: String,
        departmentId: String,
        categoryId: String,
        page: Int,
    ): RetakePage = api.fetchRetakeCourses(year, term, departmentId, categoryId, page)

    override suspend fun fetchTeachingPlans(page: Int): List<TeachingPlanItem> =
        api.fetchTeachingPlans(page)

    override suspend fun fetchTeachingPlanDetail(planId: String): TeachingPlanDetail =
        TeachingPlanDetail(
            requirements = api.fetchTeachingPlanRequirements(planId),
            courses = api.fetchTeachingPlanCourses(planId),
        )

    override suspend fun fetchTextbooks(
        year: String,
        term: String,
        status: String,
        page: Int,
    ): TextbookPage = api.fetchTextbooks(year, term, status, page)

    override suspend fun fetchTextbookOrders(year: String, term: String, page: Int): TextbookOrderPage =
        api.fetchTextbookOrders(year, term, page)

    override suspend fun setTextbookOrdered(jxbId: String, ordered: Boolean): TextbookOrderResult =
        api.setTextbookOrdered(jxbId, ordered)

    override suspend fun fetchStudentProfile(): StudentProfile = api.fetchStudentProfile()

    override suspend fun queryCourses(keyword: String): SelectionStatus = api.queryCourses(keyword)

    override suspend fun classes(course: SelectionCourse): List<TeachingClass> = api.classes(course)

    override suspend fun fetchChosen(): List<ChosenCourse> = api.fetchChosen()

    override suspend fun choose(
        kchId: String,
        doJxbId: String,
        courseName: String,
    ): OperationResult = api.choose(kchId, doJxbId, courseName)

    override suspend fun drop(kchId: String, doJxbId: String): OperationResult =
        api.drop(kchId, doJxbId)

    override suspend fun fetchTasks(): List<GrabTaskInfo> = api.fetchTasks()

    override suspend fun createTask(
        course: SelectionCourse,
        klass: TeachingClass,
    ): OperationResult = api.createTask(course, klass)

    override suspend fun cancelTask(taskId: Int): OperationResult = api.cancelTask(taskId)

    override suspend fun fetchTask(taskId: Int): GrabTaskInfo = api.fetchTask(taskId)

    override suspend fun fetchLogs(taskId: Int, afterId: Int): List<GrabLogInfo> =
        api.fetchLogs(taskId, afterId)
}

/**
 * 会话失效时自动重登再重试一次的数据源包装。
 *
 * 页面只拿到 [JwxtAccess.client]，所有请求都会经过这里：
 * 遇到 `JwxtSessionExpiredException` 时交给 [relogin]（带重试与指数退避），
 * 拿到新 Cookie 后重建客户端并重放这次请求；重登失败则把原异常抛给页面。
 */
private class ReloginJwxtDataSource(
    private var delegate: JwxtDataSource,
    private val relogin: suspend () -> String?,
    private val recreate: (String) -> JwxtDataSource?,
) : JwxtDataSource {

    override suspend fun selectionTabs() = guard { it.selectionTabs() }
    override suspend fun selectionLines() = guard { it.selectionLines() }
    override fun refreshSelectionContext() = delegate.refreshSelectionContext()
    override suspend fun selectLine(line: String) = delegate.selectLine(line)
    override suspend fun queryCourses(keyword: String, tab: SelectionTab?, page: Int) =
        guard { it.queryCourses(keyword, tab, page) }
    override suspend fun choose(course: SelectionCourse, klass: TeachingClass) = delegate.choose(course, klass)
    override suspend fun drop(course: ChosenCourse) = delegate.drop(course)

    private suspend fun <T> guard(block: suspend (JwxtDataSource) -> T): T = try {
        block(delegate)
    } catch (e: JwxtSessionExpiredException) {
        val cookie = relogin() ?: throw e
        val next = recreate(cookie) ?: throw e
        delegate = next
        block(next)
    }

    override suspend fun fetchTimetable(xnm: String, xqm: String): Timetable =
        guard { it.fetchTimetable(xnm, xqm) }

    override suspend fun fetchGrades(): List<GradeItem> = guard { it.fetchGrades() }

    override suspend fun fetchExams(): List<ExamItem> = guard { it.fetchExams() }

    override suspend fun fetchAcademicStatus(studentId: String): AcademicStatus =
        guard { it.fetchAcademicStatus(studentId) }

    override suspend fun fetchAcademicCourses(studentId: String, nodeId: String): AcademicCourseList =
        guard { it.fetchAcademicCourses(studentId, nodeId) }

    override suspend fun fetchAcademicWarning(studentId: String): List<WarningCategory> =
        guard { it.fetchAcademicWarning(studentId) }

    override suspend fun fetchRetakeOptions(): RetakeOptions = guard { it.fetchRetakeOptions() }

    override suspend fun fetchRetakeCourses(
        year: String,
        term: String,
        departmentId: String,
        categoryId: String,
        page: Int,
    ): RetakePage = guard { it.fetchRetakeCourses(year, term, departmentId, categoryId, page) }

    override suspend fun fetchTeachingPlans(page: Int): List<TeachingPlanItem> =
        guard { it.fetchTeachingPlans(page) }

    override suspend fun fetchTeachingPlanDetail(planId: String): TeachingPlanDetail =
        guard { it.fetchTeachingPlanDetail(planId) }

    override suspend fun fetchTextbooks(
        year: String,
        term: String,
        status: String,
        page: Int,
    ): TextbookPage = guard { it.fetchTextbooks(year, term, status, page) }

    // 写请求与其它请求一样只在会话失效时重登并重试一次；重复执行同一方向的预订/退订是幂等的。
    override suspend fun fetchTextbookOrders(year: String, term: String, page: Int): TextbookOrderPage =
        guard { it.fetchTextbookOrders(year, term, page) }

    override suspend fun setTextbookOrdered(jxbId: String, ordered: Boolean): TextbookOrderResult =
        guard { it.setTextbookOrdered(jxbId, ordered) }

    override suspend fun fetchTextbookOptions(): TextbookOptions = guard { it.fetchTextbookOptions() }

    override suspend fun fetchStudentProfile(): StudentProfile = guard { it.fetchStudentProfile() }

    override suspend fun queryCourses(keyword: String): SelectionStatus =
        guard { it.queryCourses(keyword) }

    override suspend fun classes(course: SelectionCourse): List<TeachingClass> =
        guard { it.classes(course) }

    override suspend fun fetchChosen(): List<ChosenCourse> = guard { it.fetchChosen() }

    override suspend fun choose(
        kchId: String,
        doJxbId: String,
        courseName: String,
    ): OperationResult = guard { it.choose(kchId, doJxbId, courseName) }

    override suspend fun drop(kchId: String, doJxbId: String): OperationResult =
        guard { it.drop(kchId, doJxbId) }

    override suspend fun fetchTasks(): List<GrabTaskInfo> = guard { it.fetchTasks() }

    override suspend fun createTask(
        course: SelectionCourse,
        klass: TeachingClass,
    ): OperationResult = delegate.createTask(course, klass)

    override suspend fun cancelTask(taskId: Int): OperationResult = guard { it.cancelTask(taskId) }

    override suspend fun fetchTask(taskId: Int): GrabTaskInfo = guard { it.fetchTask(taskId) }

    override suspend fun fetchLogs(taskId: Int, afterId: Int): List<GrabLogInfo> =
        guard { it.fetchLogs(taskId, afterId) }
}

object JwxtDataSourceFactory {

    /** 地址缺失或未登录时返回 null，由页面给出登录引导。 */
    fun create(
        source: JwxtSource,
        officialUrl: String,
        grabUrl: String,
        cookie: String,
    ): JwxtDataSource? {
        if (cookie.isBlank()) return null
        return when (source) {
            JwxtSource.Official -> JwxtClient.baseOf(officialUrl)
                .takeIf { it.isNotBlank() }
                ?.let { OfficialJwxtDataSource(it, cookie) }

            JwxtSource.Grab -> GrabApiClient.baseOf(grabUrl)
                .takeIf { it.isNotBlank() }
                ?.let { GrabJwxtDataSource(it, cookie) }
        }
    }

    internal fun withRelogin(
        inner: JwxtDataSource,
        relogin: suspend () -> String?,
        recreate: (String) -> JwxtDataSource?,
    ): JwxtDataSource = ReloginJwxtDataSource(inner, relogin, recreate)
}