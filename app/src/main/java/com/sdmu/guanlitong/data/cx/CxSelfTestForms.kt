package com.sdmu.guanlitong.data.cx

/**
 * 老项目 `exam.py save_answer()/submit()` 的表单字段，原样照搬。
 *
 * 暂存只提交 `answer<qid>`（并附带 `answers<qid>` 兼容新版），
 * 交卷把累积的各题答案一起带上。`enc` 等全部来自页面/暂存响应，不自行生成。
 */
object CxSelfTestForms {

    private const val PREVIEW_SAVE_HOST =
        "https://mooc1.chaoxing.com/exam-ans/exam/test/preview-save"
    private const val SUBMIT_HOST =
        "https://mooc1.chaoxing.com/exam-ans/exam/test/reVersionSubmitTestNew"

    fun examRelationId(page: CxSelfTestAnswerPage): String =
        page.formInputs["examRelationId"].orEmpty().ifBlank { page.testPaperId }

    fun saveAnswerForm(
        page: CxSelfTestAnswerPage,
        questionId: String,
        answer: String,
        questionIndex: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, String> {
        val form = common(page, nowMs)
        form["tempSave"] = "true"
        form["type"] = "1"
        form["questionId"] = questionId
        form["start"] = questionIndex.coerceAtLeast(0).toString()
        form["type$questionId"] = page.formInputs["type$questionId"].orEmpty()
        form["typeName$questionId"] = page.formInputs["typeName$questionId"].orEmpty()
        form["answer$questionId"] = answer
        // 新版页面字段是 answers<qid>；两者都带，服务端认哪个用哪个。
        form["answers$questionId"] = answer
        page.formInputs.keys
            .filter { it.startsWith("answerEditor$questionId") }
            .forEach { form[it] = answer }
        return form
    }

    fun submitForm(
        page: CxSelfTestAnswerPage,
        answers: Map<String, String>,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, String> {
        val form = common(page, nowMs)
        form["tempSave"] = "false"
        form["type"] = "1"
        form.putAll(answers)
        return form
    }

    /**
     * [posParam] 是 `CxSelfTestPos.getPos()` 返回的完整串（本身已含 pos=/rd=/value…），
     * 直接拼进 URL，不能再加一个 `pos=`。
     */
    fun saveAnswerUrl(
        page: CxSelfTestAnswerPage,
        questionId: String,
        posParam: String = "",
    ): String {
        val posPart = posParam.ifBlank { "pos=" }
        return "$PREVIEW_SAVE_HOST?classId=${page.classId}&courseId=${page.courseId}" +
            "&cpi=${page.cpi}&testPaperId=${page.testPaperId}" +
            "&testUserRelationId=${page.testUserRelationId}&tempSave=true&$posPart" +
            "&qid=$questionId&version=1&view=json&_csign=0&_signcode=undefined" +
            "&_signc=undefined&_signe=undefined&_signk=undefined&_cxcid=undefined" +
            "&_cxtime=undefined&_signt=undefined"
    }

    fun submitUrl(page: CxSelfTestAnswerPage): String =
        "$SUBMIT_HOST?classId=${page.classId}&courseId=${page.courseId}" +
            "&testPaperId=${page.testPaperId}&testUserRelationId=${page.testUserRelationId}" +
            "&cpi=${page.cpi}&version=1&tempSave=false&pos=&view=json"

    private fun common(page: CxSelfTestAnswerPage, nowMs: Long): LinkedHashMap<String, String> =
        linkedMapOf(
            "courseId" to page.courseId,
            "paperId" to examRelationId(page),
            "testPaperId" to page.testPaperId,
            "examCreateUserId" to page.cpi,
            "testUserRelationId" to page.testUserRelationId,
            "classId" to page.classId,
            "type" to "1",
            "enc" to page.enc,
            "remainTime" to page.remainTimeParam,
            "tempSave" to "true",
            "timeOver" to "false",
            "encRemainTime" to page.remainTimeParam,
            "encLastUpdateTime" to page.lastUpdateTime,
            "userId" to page.formInputs["userId"].orEmpty(),
            "cpi" to page.cpi,
            "examRelationId" to examRelationId(page),
            "enterPageTime" to nowMs.toString(),
            "exitdtime" to "0",
            "monitorforcesubmit" to "0",
            "feedbackEnc" to "",
        )
}