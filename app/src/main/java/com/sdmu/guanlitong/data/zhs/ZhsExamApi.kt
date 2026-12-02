package com.sdmu.guanlitong.data.zhs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 知到「作业考试」（`studentexam-api`）客户端。
 *
 * 与课程接口的三点差异，缺一个都调不通：
 * 1. 密钥模块是 **3**，不是课程用的 13、学习用的 11；
 * 2. 必须先 CAS 预登录 `studentExam/gateway/f/v1/gologin/login`，否则一律 302 回 passport；
 * 3. 保存答案走 `answer/saveStudentAnswer`，但参数不是平铺字段，而是
 *    `stuExamAnswer=<数组 JSON 字符串>` + `recruitId`；用平铺字段会「成功」但不生效。
 *
 * 客户端持有独立的 [ZhsHttp]：预登录会往 Cookie 里写 studentexam 专属 JSESSIONID，
 * 不能回写账号态会话，避免污染其它接口。
 */
internal class ZhsExamClient(
    session: ZhsSession,
    private val course: ZhsCourse,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : ZhsExamGateway {

    private val http = ZhsHttp(LinkedHashMap(session.cookies))
    private var examKey: String? = null
    private var schoolId: Int? = null
    private var loggedIn = false

    /** 会话里的 uuid（`CASLOGC.uuid`），部分接口要它。 */
    val uuid: String = ZhsBrushCodec.casUuid(session.cookies["CASLOGC"])

    suspend fun list(flag: Int): List<ZhsExamItem> = withContext(Dispatchers.IO) {
        val body = post(
            "student/getStudentHomework",
            linkedMapOf(
                "recruitId" to course.recruitId,
                "courseId" to course.courseId,
                "flag" to flag,
                "pageSize" to 100,
                "pageNum" to 0,
            ),
        )
        ZhsExamParser.parseList(body, flag == 1)
    }

    /** 剩余重做机会；接口给 0 时也照常可以重做，仅作提示。 */
    suspend fun redoNum(examId: String): Int = withContext(Dispatchers.IO) {
        runCatching {
            val body = post("student/redoNum", linkedMapOf("recruitId" to course.recruitId, "examId" to examId))
            JSONObject(body).optInt("rt", 0)
        }.getOrDefault(0)
    }

    /** 申请重做：上游真正的动作是 `saveCourseTran`，`applyRedo` 只做校验。 */
    override suspend fun redo(examId: String): Boolean = withContext(Dispatchers.IO) {
        val body = post(
            "student/saveCourseTran",
            linkedMapOf(
                "recruitId" to course.recruitId,
                "examId" to examId,
                "description" to "",
                "courseId" to course.courseId,
            ),
        )
        JSONObject(body).optInt("rt", -1) >= 0
    }

    override suspend fun paper(stuExamId: String, examId: String): ZhsExamPaper = withContext(Dispatchers.IO) {
        val body = post(
            "student/doHomework",
            linkedMapOf(
                "recruitId" to course.recruitId,
                "studentExamId" to stuExamId,
                "examId" to examId,
                "schoolId" to requireSchoolId(),
                "courseId" to course.courseId,
            ),
        )
        ZhsExamParser.parsePaper(body, stuExamId, examId)
    }

    /** 题干 → 已存答案（未提交的作答页、重做后的预填都走这里）。 */
    override suspend fun storedAnswers(
        stuExamId: String,
        examId: String,
        questions: List<ZhsExamQuestion>,
    ): Map<String, List<String>> = withContext(Dispatchers.IO) {
        val eids = questions.map { it.eid }.filter { it.isNotBlank() }
        if (eids.isEmpty()) return@withContext emptyMap()
        val body = post(
            "answer/getStuAnswerInfoNew",
            linkedMapOf(
                "recruitId" to course.recruitId,
                "examId" to examId,
                "stuExamId" to stuExamId,
                "schoolId" to requireSchoolId(),
                "courseId" to course.courseId,
                "questionIds" to eids.joinToString(","),
            ),
        )
        ZhsExamParser.parseStoredAnswers(body)
    }

    /**
     * 保存答案。
     *
     * 上游一次请求只落**一条**答案：把整卷塞进同一个 `stuExamAnswer` 数组时，
     * 回读会发现除最后一条外全部没写进去（实测 8 题丢 7 题）。所以这里逐题提交，
     * 题间留一点间隔；调用方不需要关心这个限制。
     */
    override suspend fun saveAnswers(
        stuExamId: String,
        examId: String,
        answers: List<Pair<ZhsExamQuestion, List<String>>>,
    ) = withContext(Dispatchers.IO) {
        var first = true
        for ((question, ids) in answers) {
            if (question.eid.isBlank() || ids.isEmpty()) continue
            if (!first) delay(SAVE_GAP_MS)
            first = false
            val array = JSONArray().put(
                JSONObject()
                    .put("examId", examId)
                    .put("recruitId", course.recruitId.toString())
                    .put("stuExamId", stuExamId)
                    .put("eid", question.eid)
                    .put("answer", ids.joinToString(","))
                    .put("schoolId", requireSchoolId().toString())
                    .put("deviceId", "")
                    .put("examType", "")
                    .put("fromType", 3)
                    .put("dataIds", "")
                    .put("questionType", question.typeId),
            )
            post(
                "answer/saveStudentAnswer",
                linkedMapOf(
                    "stuExamAnswer" to array.toString(),
                    "recruitId" to course.recruitId,
                ),
            )
        }
    }

    override suspend fun submit(stuExamId: String, examId: String): Int? = withContext(Dispatchers.IO) {
        val body = post(
            "answer/submit",
            linkedMapOf(
                "recruitId" to course.recruitId,
                "stuExamId" to stuExamId,
                "examId" to examId,
                "schoolId" to requireSchoolId(),
                "courseId" to course.courseId,
            ),
        )
        ZhsExamParser.parseSubmitScore(body)
    }

    /** 已提交卷子：题目 + 分数。题目里的 `id` 是数字题号（判分要用它）。 */
    override suspend fun result(stuExamId: String, examId: String): Pair<Int?, List<ZhsExamResultQuestion>> =
        withContext(Dispatchers.IO) {
            val body = post(
                "student/lookHomework",
                linkedMapOf(
                    "recruitId" to course.recruitId,
                    "studentExamId" to stuExamId,
                    "examId" to examId,
                    "schoolId" to requireSchoolId(),
                    "courseId" to course.courseId,
                ),
            )
            ZhsExamParser.parseResult(body)
        }

    /** 逐题判分，按数字题号返回。 */
    override suspend fun marks(stuExamId: String, examId: String, numericIds: List<String>): Map<String, ZhsExamMark> =
        withContext(Dispatchers.IO) {
            if (numericIds.isEmpty()) return@withContext emptyMap()
            val body = post(
                "answer/getStuAnswerInfo",
                linkedMapOf(
                    "recruitId" to course.recruitId,
                    "stuExamId" to stuExamId,
                    "examId" to examId,
                    "schoolId" to requireSchoolId(),
                    "courseId" to course.courseId,
                    "questionIds" to numericIds.joinToString(","),
                ),
            )
            ZhsExamParser.parseMarks(body)
        }

    // ── 网络与密钥 ─────────────────────────────────────────────

    private suspend fun post(path: String, params: Map<String, Any>): String {
        ensureLogin()
        val key = requireKey()
        val secret = ZhsCrypto.aesEncrypt(ZhsExamJson.compact(params), key)
        val form = linkedMapOf(
            "secretStr" to secret,
            "recruitId" to course.recruitId.toString(),
        )
        val response = ZhsLearnApi.network({ http.postForm("$API/$path", form, headers()) }, "作业考试加载失败")
        checkAuth(response)
        ZhsLearnApi.rejectHtml(response.body)
        return response.body
    }

    private fun ensureLogin() {
        if (loggedIn) return
        val target = "https://onlineexamh5new.zhihuishu.com/stuExamWeb.html"
        val response = ZhsLearnApi.network(
            { http.get("$GATEWAY/f/v1/gologin/login?fromurl=${ZhsHttp.urlEncode(target)}") },
            "作业考试登录失败",
        )
        if (response.url.contains("passport.zhihuishu.com")) throw ZhsLearnApi.expired()
        loggedIn = true
    }

    private suspend fun requireKey(): String {
        examKey?.let { return it }
        val encrypted = ZhsCrypto.rsaEncryptForExchange(module = MODULE)
        val response = ZhsLearnApi.network(
            {
                http.get(
                    "${ZhsCourseApi.KEY_EXCHANGE_URL}?uid=${ZhsHttp.urlEncode(encrypted)}",
                    mapOf(
                        "Accept" to "application/json",
                        "Origin" to "https://onlineweb.zhihuishu.com",
                        "Referer" to "https://onlineweb.zhihuishu.com/",
                        "X-Requested-With" to "XMLHttpRequest",
                    ),
                )
            },
            "作业考试密钥获取失败",
        )
        checkAuth(response)
        val sl = ZhsCourseApi.parseKeySl(response.body)
            ?: throw ZhsException("作业考试密钥交换失败", ZhsErrorKind.SERVER)
        val key = ZhsCrypto.rsaDecryptKey(sl)
            ?: throw ZhsException("作业考试密钥解析失败", ZhsErrorKind.PARSE)
        examKey = key
        return key
    }

    private suspend fun requireSchoolId(): Int {
        schoolId?.let { return it }
        val body = runCatching {
            val key = requireKey()
            val secret = ZhsCrypto.aesEncrypt(
                ZhsExamJson.compact(linkedMapOf("recruitId" to course.recruitId)),
                key,
            )
            val response = http.postForm(
                "$API/exam/getLoginSchoolInfo",
                linkedMapOf("secretStr" to secret, "recruitId" to course.recruitId.toString()),
                headers(),
            )
            checkAuth(response)
            JSONObject(response.body).optJSONObject("rt")?.optInt("schoolId", 0) ?: 0
        }.getOrDefault(0)
        schoolId = body
        return body
    }

    private fun headers(): Map<String, String> = buildMap {
        put("Accept", "application/json, text/plain, */*")
        put("Origin", ORIGIN)
        put("Referer", "$ORIGIN/")
        // 这套接口不是所有请求都吃 jt-cas，但有就带上，和网页一致。
    }

    private fun checkAuth(response: ZhsHttp.Response) {
        if (response.url.contains("passport.zhihuishu.com")) throw ZhsLearnApi.expired()
        if (response.code == 401 || response.code == 403) throw ZhsLearnApi.expired()
        if (zhsAuthRequired(response.body)) throw ZhsLearnApi.expired()
        if (response.body.contains("aes解密异常")) {
            // 密钥被轮换：丢掉缓存，下一次调用重换。
            examKey = null
            throw ZhsException("作业考试密钥已失效，请重试", ZhsErrorKind.SERVER)
        }
    }

    companion object {
        internal const val GATEWAY = "https://studentexam-api.zhihuishu.com/studentExam/gateway"
        internal const val API = "$GATEWAY/t/v1"
        internal const val ORIGIN = "https://onlineexamh5new.zhihuishu.com"

        /** `c/has` 的作业考试密钥模块号。 */
        internal const val MODULE = 3

        /** 逐题保存之间的间隔：上游一次请求只落一条答案。 */
        internal const val SAVE_GAP_MS = 350L
    }
}

/** 已提交卷子里的一道题（数字题号 + 题干 + 我选的答案）。 */
data class ZhsExamResultQuestion(
    val numericId: String,
    val title: String,
    val answerIds: List<String>,
)

/** 参数序列化：紧凑 JSON，字段顺序按传入顺序（上游按 JSON 字符串解密，顺序只影响可读性）。 */
internal object ZhsExamJson {
    fun compact(params: Map<String, Any>): String {
        val json = JSONObject()
        params.forEach { (key, value) -> json.put(key, value) }
        return json.toString()
    }
}
