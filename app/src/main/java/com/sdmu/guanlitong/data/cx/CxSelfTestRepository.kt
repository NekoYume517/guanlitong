package com.sdmu.guanlitong.data.cx

/**
 * 自测功能的入口：复用 [CxRepository] 的会话与单飞重登，页面只拿业务结果。
 *
 * cpi 是课程级参数，取一次后按 courseId+clazzId 缓存；新版课程页可能没有 cpi，
 * 回退到 personId（与老考试的 `get_course_detail` 一致）。
 */
class CxSelfTestRepository(private val repo: CxRepository) : CxSelfTestAnswerSink {

    private val cpiCache = mutableMapOf<String, String>()

    suspend fun cpi(course: CxCourse): String {
        val key = "${course.courseId}:${course.clazzId}"
        cpiCache[key]?.let { return it }
        val value = repo.withSession { session ->
            CxApi(session.cookies)
                .courseDetail(course.courseId, course.clazzId, course.personId)
                .cpi
                .ifBlank { course.personId }
        }
        cpiCache[key] = value
        return value
    }

    suspend fun list(course: CxCourse, cpi: String): List<CxSelfTestItem> =
        repo.withSession { session ->
            CxSelfTestApi(CxApi(session.cookies))
                .list(course.courseId, course.clazzId, cpi)
        }

    suspend fun count(
        course: CxCourse,
        cpi: String,
        source: CxSelfTestSource,
        doNoRepeat: Boolean,
    ): CxSelfTestCount = repo.withSession { session ->
        CxSelfTestApi(CxApi(session.cookies))
            .count(course.courseId, course.clazzId, cpi, source, doNoRepeat)
    }

    suspend fun options(
        course: CxCourse,
        cpi: String,
        source: CxSelfTestSource,
        method: CxSelfTestMethod,
    ): List<CxSelfTestChoice> = repo.withSession { session ->
        CxSelfTestApi(CxApi(session.cookies))
            .options(course.courseId, course.clazzId, cpi, source, method)
    }

    suspend fun create(
        course: CxCourse,
        cpi: String,
        draft: CxSelfTestDraft,
    ): CxSelfTestCreateResult = repo.withSession { session ->
        CxSelfTestApi(CxApi(session.cookies))
            .create(course.courseId, course.clazzId, cpi, draft)
    }

    suspend fun taskStatus(
        course: CxCourse,
        cpi: String,
        taskId: String,
    ): CxSelfTestTask = repo.withSession { session ->
        CxSelfTestApi(CxApi(session.cookies))
            .taskStatus(course.courseId, course.clazzId, cpi, taskId)
    }

    suspend fun delete(course: CxCourse, paperId: String): CxSelfTestDeleteResult =
        repo.withSession { session ->
            CxSelfTestApi(CxApi(session.cookies)).delete(paperId, course.clazzId)
        }

    suspend fun entry(course: CxCourse, cpi: String, examId: String): CxSelfTestEntry =
        repo.withSession { session ->
            CxSelfTestApi(CxApi(session.cookies))
                .entry(course.courseId, course.clazzId, cpi, examId)
        }

    suspend fun start(
        course: CxCourse,
        cpi: String,
        examId: String,
        answerId: String,
        captchaValidate: String,
    ): CxSelfTestAnswerPage = repo.withSession { session ->
        CxSelfTestApi(CxApi(session.cookies))
            .start(course.courseId, course.clazzId, cpi, examId, answerId, captchaValidate)
    }

    override suspend fun saveAnswer(
        page: CxSelfTestAnswerPage,
        questionId: String,
        answer: String,
    ): CxSelfTestSubmitResult = repo.withSession { session ->
        CxSelfTestApi(CxApi(session.cookies))
            .saveAnswer(page, questionId, answer, uid = session.uid)
    }

    override suspend fun wholePaper(page: CxSelfTestAnswerPage): CxSelfTestAnswerPage =
        repo.withSession { session ->
            CxSelfTestApi(CxApi(session.cookies)).previewWholePaper(page)
        }

    suspend fun previewFromUrl(previewUrl: String): CxSelfTestAnswerPage =
        repo.withSession { session ->
            CxSelfTestApi(CxApi(session.cookies)).previewFromUrl(previewUrl, session.uid)
        }

    override suspend fun nextQuestion(page: CxSelfTestAnswerPage): CxSelfTestAnswerPage =
        repo.withSession { session ->
            CxSelfTestApi(CxApi(session.cookies)).nextQuestion(page)
        }

    override suspend fun submit(page: CxSelfTestAnswerPage): CxSelfTestSubmitResult =
        repo.withSession { session ->
            CxSelfTestApi(CxApi(session.cookies)).submit(page)
        }

    /**
     * 逐题暂存并回写最新 enc / remainTimeParam / lastUpdateTime。
     * 任何一题失败立即返回失败，调用方不得继续交卷。
     */
    suspend fun saveAnswerAndUpdate(
        page: CxSelfTestAnswerPage,
        questionId: String,
        answer: String,
    ): CxSelfTestSaveOutcome = repo.withSession { session ->
        val result = CxSelfTestApi(CxApi(session.cookies))
            .saveAnswer(page, questionId, answer, uid = session.uid)
        CxSelfTestSaveOutcome(result, page.applySaveResult(result))
    }

    /** 验证码 WebView 要注入与原生一致的 Cookie 与 uid。 */
    suspend fun sessionSnapshot(): CxSession = repo.withSession { it }
}