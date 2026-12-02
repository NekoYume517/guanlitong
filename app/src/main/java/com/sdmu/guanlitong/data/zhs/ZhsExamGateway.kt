package com.sdmu.guanlitong.data.zhs

/**
 * 刷分引擎依赖的作业考试能力。真实实现是 [ZhsExamClient]，
 * 单测用内存假实现，引擎本身不碰网络。
 */
internal interface ZhsExamGateway {
    suspend fun redo(examId: String): Boolean

    suspend fun paper(stuExamId: String, examId: String): ZhsExamPaper

    suspend fun storedAnswers(
        stuExamId: String,
        examId: String,
        questions: List<ZhsExamQuestion>,
    ): Map<String, List<String>>

    suspend fun saveAnswers(
        stuExamId: String,
        examId: String,
        answers: List<Pair<ZhsExamQuestion, List<String>>>,
    )

    suspend fun submit(stuExamId: String, examId: String): Int?

    suspend fun result(stuExamId: String, examId: String): Pair<Int?, List<ZhsExamResultQuestion>>

    suspend fun marks(
        stuExamId: String,
        examId: String,
        numericIds: List<String>,
    ): Map<String, ZhsExamMark>
}

/**
 * 按「账号 + 课程」复用 [ZhsExamClient]。
 *
 * 一个 client 缓存着 CAS 预登录态、AES 密钥与 schoolId；每次调用都新建会把
 * 「预登录 + 换密钥 + 取学校」重新走一遍，作答时每点一次选项就要多打三四个请求。
 * 退出登录时由 [ZhsRepository.logout] 调 [clear] 清空，避免把上一个账号的会话留给下一个。
 */
internal object ZhsExamClientPool {

    private val clients = HashMap<String, ZhsExamClient>()

    fun of(session: ZhsSession, course: ZhsCourse): ZhsExamClient {
        val key = keyOf(session.account, course)
        return synchronized(clients) {
            clients.getOrPut(key) { ZhsExamClient(session, course) }
        }
    }

    /** 会话换了（重登）时，同账号的缓存也要作废，否则会拿旧 Cookie 打接口。 */
    fun invalidate(account: String) {
        synchronized(clients) {
            clients.keys.removeAll { it.startsWith("$account|") }
        }
    }

    fun clear() {
        synchronized(clients) { clients.clear() }
    }

    private fun keyOf(account: String, course: ZhsCourse): String =
        "$account|${course.courseId}|${course.recruitId}"
}
