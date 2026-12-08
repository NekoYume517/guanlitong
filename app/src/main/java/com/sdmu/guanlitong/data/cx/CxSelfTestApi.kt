package com.sdmu.guanlitong.data.cx

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 学习通自测协议层（模拟测验），对照 chaoxing-fenbushi 抓到的
 * `stu-exam-list.js` 与手机端 `selftest-page`：
 *
 * - 列表 `/exam/phone/selftest-list`（HTML，含 taskrefId / enc_task / 待做·已完成）；
 * - 题量 `/mooc2/exam/exam-question-count`；
 * - 抽题选项 `/exam/selftest-qbankdirs-new|qbanktypes|qbankeasy|qbanktopic`；
 * - 新建 `/mooc2/exam/create-self-test`，生成任务 `/mooc2/exam/selftest-autopapertask-status`；
 * - 删除 `/exam/test/deleteTestNew`。
 *
 * 进入自测后的验证码与答题链路不在这一层（P2/P3）。
 */
class CxSelfTestApi(
    private val api: CxApi,
    private val baseUrl: String = BASE,
) {

    /**
     * 列表只带 courseId/classId/cpi。
     *
     * 实测：加 `pageNum/pageSize/type` 后服务端返回 HTTP 200 但**空 body**，
     * 解析当然是 0 条——这就是真机空列表的原因。分页以后再按服务端接受的参数补。
     */
    suspend fun list(courseId: String, clazzId: String, cpi: String): List<CxSelfTestItem> =
        withContext(Dispatchers.IO) {
            val url = "$baseUrl/exam/phone/selftest-list" +
                "?courseId=$courseId&classId=$clazzId&cpi=$cpi"
            val (status, body) = api.getFollowing(url, selftestRef(courseId, clazzId, cpi))
            api.ensurePageOk(status, body, "读取自测列表")
            CxSelfTestParser.parseList(body)
        }

    suspend fun count(
        courseId: String,
        clazzId: String,
        cpi: String,
        source: CxSelfTestSource,
        doNoRepeat: Boolean,
    ): CxSelfTestCount = withContext(Dispatchers.IO) {
        val url = "$baseUrl/mooc2/exam/exam-question-count" +
            "?courseId=$courseId&classId=$clazzId&cpi=$cpi" +
            "&createType=${source.createType}&doNoRepeat=$doNoRepeat"
        val (status, body) = api.getFollowing(url, selftestRef(courseId, clazzId, cpi))
        if (status != 200) CxSelfTestCount(false, 0, "题量接口 HTTP $status")
        else CxSelfTestParser.parseCount(body)
    }

    suspend fun options(
        courseId: String,
        clazzId: String,
        cpi: String,
        source: CxSelfTestSource,
        method: CxSelfTestMethod,
    ): List<CxSelfTestChoice> = withContext(Dispatchers.IO) {
        if (source == CxSelfTestSource.WRONG_BOOK && method != CxSelfTestMethod.RANDOM &&
            method != CxSelfTestMethod.TOPIC
        ) {
            return@withContext emptyList()
        }
        val endpoint = when (method) {
            CxSelfTestMethod.FOLDER -> "selftest-qbankdirs-new"
            CxSelfTestMethod.TYPE -> "selftest-qbanktypes"
            CxSelfTestMethod.DIFFICULTY -> "selftest-qbankeasy"
            CxSelfTestMethod.TOPIC ->
                if (source == CxSelfTestSource.WRONG_BOOK) "selftest-wrongtopic" else "selftest-qbanktopic"

            CxSelfTestMethod.RANDOM -> return@withContext emptyList()
        }
        val url = "$baseUrl/exam/$endpoint?courseId=$courseId&classId=$clazzId&cpi=$cpi"
        val (status, body) = api.getFollowing(url, selftestRef(courseId, clazzId, cpi))
        api.ensurePageOk(status, body, "读取抽题选项")
        when (method) {
            CxSelfTestMethod.FOLDER -> CxSelfTestParser.parseFolders(body)
            CxSelfTestMethod.TYPE ->
                CxSelfTestParser.parseNumberedChoices(body, "typeQueNum", "data")

            CxSelfTestMethod.DIFFICULTY ->
                CxSelfTestParser.parseNumberedChoices(body, "easyNum", "data")

            CxSelfTestMethod.TOPIC -> CxSelfTestParser.parseTopicChoices(body)
            CxSelfTestMethod.RANDOM -> emptyList()
        }
    }

    suspend fun create(
        courseId: String,
        clazzId: String,
        cpi: String,
        draft: CxSelfTestDraft,
    ): CxSelfTestCreateResult = withContext(Dispatchers.IO) {
        val form = CxSelfTestParser.createForm(courseId, clazzId, cpi, draft)
        val url = "$baseUrl/mooc2/exam/create-self-test"
        val (status, body) = api.postForm(url, form, selftestRef(courseId, clazzId, cpi))
        if (status != 200) {
            CxSelfTestCreateResult(false, message = "新建自测失败（HTTP $status）")
        } else {
            CxSelfTestParser.parseCreate(body)
        }
    }

    suspend fun taskStatus(
        courseId: String,
        clazzId: String,
        cpi: String,
        taskId: String,
    ): CxSelfTestTask = withContext(Dispatchers.IO) {
        val url = "$baseUrl/mooc2/exam/selftest-autopapertask-status" +
            "?courseId=$courseId&classId=$clazzId&cpi=$cpi&taskId=$taskId"
        val (status, body) = api.getFollowing(url, selftestRef(courseId, clazzId, cpi))
        if (status != 200) CxSelfTestTask(false, false, message = "生成状态 HTTP $status")
        else CxSelfTestParser.parseTask(body)
    }

    /** 进入前的说明页：answerId / 验证码标记 / 限时。 */
    suspend fun entry(
        courseId: String,
        clazzId: String,
        cpi: String,
        examId: String,
    ): CxSelfTestEntry = withContext(Dispatchers.IO) {
        val url = "$baseUrl/exam/test/examcode/examnotes" +
            "?courseId=$courseId&classId=$clazzId&cpi=$cpi&examId=$examId"
        val (status, body) = api.getFollowing(url, selftestRef(courseId, clazzId, cpi))
        api.ensurePageOk(status, body, "进入自测")
        CxSelfTestParser.parseEntry(body)
    }

    /**
     * 用一次性的 `captchavalidate` 换答题页。验证码由用户在 WebView 完成，
     * 这里只提交 token；失败给出可读原因，让 UI 回到验证码。
     */
    suspend fun start(
        courseId: String,
        clazzId: String,
        cpi: String,
        examId: String,
        answerId: String,
        captchaValidate: String,
    ): CxSelfTestAnswerPage = withContext(Dispatchers.IO) {
        val token = java.net.URLEncoder.encode(captchaValidate, "UTF-8")
        val url = "$baseUrl/exam/phone/start" +
            "?courseId=$courseId&classId=$clazzId&examId=$examId&source=0" +
            "&examAnswerId=$answerId&cpi=$cpi&captchavalidate=$token"
        val (status, body) = api.getFollowing(url, selftestRef(courseId, clazzId, cpi))
        if (status != 200) throw CxException("进入自测失败（HTTP $status）", 502)
        if ("安全验证不通过" in body || "重新验证" in body) {
            throw CxException("验证码未通过或已过期，请重新验证", 0)
        }
        CxSelfTestParser.parseAnswerPage(body, courseId, clazzId, cpi, examId)
    }

    /** 暂存单题答案，严格按老项目 `exam.py save_answer()` 的字段与端点。 */
    suspend fun saveAnswer(
        page: CxSelfTestAnswerPage,
        questionId: String,
        answer: String,
        uid: String = "",
    ): CxSelfTestSubmitResult = withContext(Dispatchers.IO) {
        val index = page.questions.indexOfFirst { it.id == questionId }.let {
            if (it >= 0) it else 0
        }
        val form = CxSelfTestForms.saveAnswerForm(page, questionId, answer, index)
        val effectiveUid = uid.ifBlank { page.formInputs["userId"].orEmpty() }
        val pos = if (effectiveUid.isNotBlank()) {
            CxSelfTestPos.getPos(effectiveUid, questionId)
        } else {
            ""
        }
        val url = CxSelfTestForms.saveAnswerUrl(page, questionId, pos)
        val referer = page.referer.ifBlank { selftestRef(page.courseId, page.classId, page.cpi) }
        val (status, body) = api.postForm(url, form, referer)
        if (status != 200) CxSelfTestSubmitResult(false, "保存答案失败（HTTP $status）")
        else CxSelfTestParser.parseSubmit(body)
    }

    /**
     * 用 WebView 捕获到的「整卷预览 URL」直接走旧项目 exam.load 路线。
     *
     * URL 自带 courseId/classId/cpi/examRelationId/examRelationAnswerId/openc/enc；
     * GET 页面时 Referer=该预览 URL，保存/交卷的 Referer 也用它。
     */
    suspend fun previewFromUrl(url: String, uid: String): CxSelfTestAnswerPage =
        withContext(Dispatchers.IO) {
            val params = queryParams(url)
            val courseId = params["courseId"].orEmpty()
            val classId = params["classId"].orEmpty()
            val cpi = params["cpi"].orEmpty()
            val examRelationId = params["examRelationId"] ?: params["testPaperId"].orEmpty()
            val answerId = params["examRelationAnswerId"]
                ?: params["testUserRelationId"].orEmpty()
            val urlEnc = params["enc"].orEmpty()
            val urlRemain = params["remainTimeParam"].orEmpty()
            val urlLast = params["relationAnswerLastUpdateTime"].orEmpty()
            val urlOpenC = params["openc"].orEmpty()
            val (status, body) = api.getFollowing(url, url)
            api.ensurePageOk(status, body, "打开整卷预览")
            val page = CxSelfTestParser.parseWholePaper(body, courseId, classId, cpi, examRelationId)
            val inputs = LinkedHashMap(page.formInputs)
            inputs.putIfAbsent("courseId", courseId)
            inputs.putIfAbsent("classId", classId)
            inputs.putIfAbsent("cpi", cpi)
            inputs.putIfAbsent("testPaperId", examRelationId)
            inputs.putIfAbsent("examRelationId", examRelationId)
            inputs.putIfAbsent("testUserRelationId", answerId)
            if (urlOpenC.isNotBlank()) inputs.putIfAbsent("openc", urlOpenC)
            if (uid.isNotBlank()) inputs.putIfAbsent("userId", uid)
            page.copy(
                courseId = courseId.ifBlank { page.courseId },
                classId = classId.ifBlank { page.classId },
                cpi = cpi.ifBlank { page.cpi },
                examId = examRelationId.ifBlank { page.examId },
                testPaperId = examRelationId.ifBlank { page.testPaperId },
                testUserRelationId = answerId.ifBlank { page.testUserRelationId },
                enc = urlEnc.ifBlank { page.enc },
                remainTimeParam = urlRemain.ifBlank { page.remainTimeParam },
                lastUpdateTime = urlLast.ifBlank { page.lastUpdateTime },
                formInputs = inputs,
                referer = url,
            )
        }

    private fun queryParams(url: String): Map<String, String> {
        val raw = runCatching { java.net.URI(url).rawQuery }.getOrNull().orEmpty()
        if (raw.isEmpty()) return emptyMap()
        return raw.split('&').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else
                java.net.URLDecoder.decode(part.substring(0, i), "UTF-8") to
                    java.net.URLDecoder.decode(part.substring(i + 1), "UTF-8")
        }.toMap()
    }

    /**
     * 整卷浏览（do-exam-s.topreview）：先暂存当前页，再 GET phone/preview 拿整卷。
     * 拿不到题目时返回空 questions，由 Solver 回退到逐页翻题。
     */
    suspend fun previewWholePaper(page: CxSelfTestAnswerPage): CxSelfTestAnswerPage =
        withContext(Dispatchers.IO) {
            val current = page.questions.firstOrNull()
            val saved = if (current != null) {
                saveAnswer(page, current.id, current.existingAnswer)
            } else {
                CxSelfTestSubmitResult(true)
            }
            val working = page.copy(
                enc = saved.enc.ifBlank { page.enc },
                remainTimeParam = saved.remainTimeParam.ifBlank { page.remainTimeParam },
                lastUpdateTime = saved.lastUpdateTime.ifBlank { page.lastUpdateTime },
            )
            val url = "$baseUrl/exam/phone/preview" +
                "?courseId=${working.courseId}&classId=${working.classId}&source=0&imei=" +
                "&start=${(working.currentIndex - 1).coerceAtLeast(0)}&cpi=${working.cpi}" +
                "&examRelationId=${working.testPaperId}" +
                "&examRelationAnswerId=${working.testUserRelationId}" +
                "&monitorStatus=0&monitorOp=-1" +
                "&remainTimeParam=${java.net.URLEncoder.encode(working.remainTimeParam, "UTF-8")}" +
                "&relationAnswerLastUpdateTime=${working.lastUpdateTime}&enc=${working.enc}"
            val (status, body) = api.getFollowing(
                url,
                working.saveUrl.ifBlank {
                    selftestRef(working.courseId, working.classId, working.cpi)
                },
            )
            api.ensurePageOk(status, body, "打开整卷预览")
            CxSelfTestParser.parseWholePaper(
                body,
                working.courseId,
                working.classId,
                working.cpi,
                working.examId,
            )
        }

    /**
     * 手机端一页一题：按 do-exam-s 的 `getTheNextQuestion` 取下一题。
     *
     * start 从 0 开始，当前页 currentIndex 是 1-based，所以下一页 start=currentIndex。
     */
    suspend fun nextQuestion(page: CxSelfTestAnswerPage): CxSelfTestAnswerPage =
        withContext(Dispatchers.IO) {
            val url = "$baseUrl/exam/test/reVersionTestStartNew" +
                "?keyboardDisplayRequiresUserAction=1&courseId=${page.courseId}" +
                "&classId=${page.classId}&source=0&imei=&tId=${page.testPaperId}" +
                "&id=${page.testUserRelationId}&p=1&start=${page.currentIndex}" +
                "&cpi=${page.cpi}&isphone=true" +
                "&remainTimeParam=${java.net.URLEncoder.encode(page.remainTimeParam, "UTF-8")}" +
                "&relationAnswerLastUpdateTime=${page.lastUpdateTime}" +
                "&enc=${page.enc}"
            val (status, body) = api.getFollowing(
                url,
                page.saveUrl.ifBlank { selftestRef(page.courseId, page.classId, page.cpi) },
            )
            api.ensurePageOk(status, body, "翻到下一题")
            val next = CxSelfTestParser.parseAnswerPage(
                body,
                page.courseId,
                page.classId,
                page.cpi,
                page.examId,
            )
            next.copy(currentIndex = page.currentIndex + 1)
        }

    /**
     * 交卷，严格按老项目 `exam.py submit()`：**不带答案字段**。
     * 答案必须先逐题 [saveAnswer] 暂存，交卷只负责提交这份已暂存的答卷。
     */
    suspend fun submit(page: CxSelfTestAnswerPage): CxSelfTestSubmitResult =
        withContext(Dispatchers.IO) {
            val form = CxSelfTestForms.submitForm(page)
            val url = CxSelfTestForms.submitUrl(page)
            val referer = page.referer.ifBlank { "$baseUrl/mooc2/exam/preview" }
            val (status, body) = api.postForm(url, form, referer)
            if (status != 200) CxSelfTestSubmitResult(false, "交卷失败（HTTP $status）")
            else CxSelfTestParser.parseSubmit(body)
        }

    private fun fallbackSaveUrl(page: CxSelfTestAnswerPage, tempSave: Boolean): String =
        "$baseUrl/exam/test/preview-save" +
            "?classId=${page.classId}&courseId=${page.courseId}&cpi=${page.cpi}" +
            "&testPaperId=${page.testPaperId}&testUserRelationId=${page.testUserRelationId}" +
            "&tempSave=$tempSave"

    private fun fallbackSubmitUrl(page: CxSelfTestAnswerPage): String =
        "$baseUrl/exam/test/reVersionSubmitTestNew" +
            "?classId=${page.classId}&courseId=${page.courseId}" +
            "&testPaperId=${page.testPaperId}&testUserRelationId=${page.testUserRelationId}" +
            "&cpi=${page.cpi}&version=1&tempSave=false&pos=&view=json"

    private fun withQuery(url: String, query: String): String =
        if (url.isBlank()) url
        else url + (if ('?' in url) "&" else "?") + query

    /**
     * 删除自测（进回收站）。
     *
     * [paperId] 就是列表里的 taskrefId / relationid（实测 11513963 删除成功且列表消失）；
     * 服务端即使 HTTP 200 也可能 status=false，必须解析响应体。
     */
    suspend fun delete(paperId: String, clazzId: String): CxSelfTestDeleteResult =
        withContext(Dispatchers.IO) {
            val url = "$baseUrl/exam/test/deleteTestNew?id=$paperId&classId=$clazzId&recyle=1"
            val (status, body) = api.getFollowing(url, "$baseUrl/")
            if (status != 200) {
                Log.w(TAG, "删除自测 HTTP $status")
                CxSelfTestDeleteResult(false, "删除失败（HTTP $status）")
            } else {
                CxSelfTestParser.parseDelete(body)
            }
        }

    private fun selftestRef(courseId: String, clazzId: String, cpi: String): String =
        "$baseUrl/exam/phone/selftest-list?courseId=$courseId&classId=$clazzId&cpi=$cpi"

    companion object {
        private const val TAG = "CxSelfTestApi"
        const val BASE = "https://mooc1-2.chaoxing.com/exam-ans"
    }
}