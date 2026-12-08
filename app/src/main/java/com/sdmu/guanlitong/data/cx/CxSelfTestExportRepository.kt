package com.sdmu.guanlitong.data.cx

import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * 导出一个「已完成」自测：只抓正确答案，不含我的答案。
 *
 * 链路（手机端已答详情）：
 * 1. 列表项 [CxSelfTestItem.enterUrl]（mtask）会 302 到 `exam/phone/look`，
 *    页面里 `input[name=answerId]` 是这次作答记录 id。
 * 2. 外壳页 `ul.maskSheetUl li[data]` 是每道题的 questionLinkId。
 * 3. 逐题请求 `exam/phone/look-detail?...&isDetail=true&questionLinkId=`，
 *    解析 `.qtContent/.qtDetail/.rightAnswerContent/.qtAnalysis`。
 */
class CxSelfTestExportRepository(private val repo: CxRepository) {

    suspend fun export(
        course: CxCourse,
        cpi: String,
        item: CxSelfTestItem,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): CxSelfTestExport = withContext(Dispatchers.IO) {
        repo.withSession { session ->
            val api = CxApi(session.cookies)
            if (item.enterUrl.isBlank()) {
                throw CxException("缺少进入链接，请刷新列表后重试", 502)
            }
            // 1) 入口页只用来拿这次作答记录的 answerId；它本身是手机端外壳，不含题号。
            val (status, lookHtml) = api.getFollowing(item.enterUrl, REF)
            api.ensurePageOk(status, lookHtml, "查看已答自测")
            val answerId = CxSelfTestExportParser.parseLookPage(lookHtml).answerId
            if (answerId.isBlank()) {
                throw CxException("没有找到这次自测的作答记录", 502)
            }
            // 2) 答题卡页（look-detail 不带 isDetail）才有完整的题号 + 题型分组。
            val cardUrl = "$BASE/exam/phone/look-detail" +
                "?courseId=${course.courseId}&classId=${course.clazzId}&examId=${item.taskrefId}" +
                "&examAnswerId=$answerId&cpi=$cpi&newVersion=1&protocol_v=1"
            val (cardStatus, cardHtml) = api.getFollowing(cardUrl, REF)
            api.ensurePageOk(cardStatus, cardHtml, "读取已答自测题号")
            val look = CxSelfTestExportParser.parseLookPage(cardHtml)
            if (look.cards.isEmpty()) {
                throw CxException("没有解析到题目", 502)
            }

            // 单题详情页较大，逐题串行太慢；用有限并发（默认 4 路）拉取，
            // 仍有速率上限，避免把学习通接口打爆。结果按原题序归位。
            val total = look.cards.size
            val done = AtomicInteger(0)
            val semaphore = Semaphore(CONCURRENCY)
            val questions = coroutineScope {
                look.cards.mapIndexed { index, card ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            delay(START_STAGGER_MS)
                            val url = lookDetailUrl(
                                courseId = course.courseId,
                                clazzId = course.clazzId,
                                cpi = cpi,
                                examId = item.taskrefId,
                                answerId = answerId,
                                questionLinkId = card.qid,
                            )
                            val (qStatus, qHtml) = api.getFollowing(url, REF)
                            api.ensurePageOk(qStatus, qHtml, "读取自测题目")
                            val parsed = CxSelfTestExportParser.parseQuestion(
                                qHtml,
                                index + 1,
                                card.typeLabel,
                            )
                            onProgress(done.incrementAndGet(), total)
                            parsed
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            if (questions.isEmpty()) {
                throw CxException("没有解析到题目内容", 502)
            }
            CxSelfTestExport(
                id = UUID.randomUUID().toString(),
                accountKey = signAccountKey(session),
                courseName = course.name,
                title = item.title,
                exportedAtMs = System.currentTimeMillis(),
                questions = questions,
            )
        }
    }

    private fun lookDetailUrl(
        courseId: String,
        clazzId: String,
        cpi: String,
        examId: String,
        answerId: String,
        questionLinkId: String,
    ): String = "$BASE/exam/phone/look-detail" +
        "?courseId=$courseId&classId=$clazzId&examId=$examId&examAnswerId=$answerId" +
        "&isDetail=true&questionLinkId=$questionLinkId&times=0&newVersion=1" +
        "&selfAnswerId=0&cpi=$cpi&protocol_v=1"

    private companion object {
        const val BASE = "https://mooc1.chaoxing.com/exam-ans"
        const val REF = "https://mooc1.chaoxing.com/"
        /** 并发上限：太高容易触发学习通风控，4 路在速度与安全间折中。 */
        const val CONCURRENCY = 4
        /** 每个并发槽启动前的轻微错峰，避免同一瞬间 4 个请求。 */
        const val START_STAGGER_MS = 80L
    }
}
