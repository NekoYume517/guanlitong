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
        // 多空填空：每个 answerEditor 只放自己那一空的答案；单空/非填空写原值。
        val editors = page.formInputs.keys
            .filter { it.startsWith("answerEditor$questionId") }
            .sortedBy { it.removePrefix("answerEditor$questionId").toIntOrNull() ?: Int.MAX_VALUE }
        if (editors.isEmpty()) {
            // 老结构没有 answerEditor 字段，保持原行为。
        } else if (editors.size == 1) {
            form[editors.single()] = answer
        } else {
            val parts = answer.split('|')
            editors.forEachIndexed { index, name ->
                form[name] = parts.getOrElse(index) { "" }
            }
        }
        return form
    }

    /**
     * 真正交卷表单：**不带任何 answer<qid> 字段**（对照旧项目 `exam.py submit()`）。
     *
     * 答案完全依赖前面逐题 preview-save 暂存；答案字段塞进交卷表单服务端不认，
     * 这正是「交卷后空卷」的根因。真正交卷只回传 enc/remainTime 等通用字段。
     */
    fun submitForm(
        page: CxSelfTestAnswerPage,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, String> {
        val form = common(page, nowMs)
        form["tempSave"] = "false"
        form["type"] = "1"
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