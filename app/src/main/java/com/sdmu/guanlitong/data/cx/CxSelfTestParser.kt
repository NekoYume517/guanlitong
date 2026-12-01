package com.sdmu.guanlitong.data.cx

import org.json.JSONArray
import org.json.JSONObject

/** `exam-question-count` 的结果。 */
data class CxSelfTestCount(val ok: Boolean, val count: Int, val message: String = "")

/**
 * 自测页面的纯解析：列表、抽题选项、题量、创建/生成任务响应。
 *
 * 页面结构对照 chaoxing-fenbushi 抓到的 `selftest_page.html` 与手机端
 * `selftest-list`：列表项是 `<li onclick="goTask">`，选项是带数量的 `li` 片段。
 * 只做「模拟测验」，不解析逐题答案解析页。
 */
internal object CxSelfTestParser {

    fun parseList(html: String): List<CxSelfTestItem> {
        val items = mutableListOf<CxSelfTestItem>()
        for (match in LIST_ITEM_RE.findAll(html)) {
            val url = match.groupValues[1]
            val block = match.groupValues[2]
            val title = NAME_RE.find(block)?.groupValues?.get(1)?.let(::unescape)?.trim().orEmpty()
            if (title.isBlank()) continue
            val status = CxSelfTestStatus.fromLabel(
                STATUS_RE.find(block)?.groupValues?.get(1).orEmpty(),
            )
            val taskrefId = TASKREF_RE.find(url)?.groupValues?.get(1)
                ?: RELATION_RE.find(block)?.groupValues?.get(1)
                ?: continue
            items += CxSelfTestItem(
                title = title,
                taskrefId = taskrefId,
                status = status,
                enterUrl = unescape(url),
            )
        }
        return items
    }

    fun parseCount(body: String): CxSelfTestCount {
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return CxSelfTestCount(false, 0, "题量接口返回格式异常")
        val ok = json.optBoolean("status")
        return CxSelfTestCount(
            ok = ok,
            count = if (ok) json.optInt("count", 0) else 0,
            message = json.optString("msg").ifBlank { if (ok) "" else "暂不支持自测" },
        )
    }

    /** 文件夹列表：每个 `marbom16` 块一条，`dirids` 是提交时的标识。 */
    fun parseFolders(html: String): List<CxSelfTestChoice> {
        val result = mutableListOf<CxSelfTestChoice>()
        val ids = DIRIDS_RE.findAll(html).toList()
        for (m in ids) {
            val start = (m.range.first - 700).coerceAtLeast(0)
            val before = html.substring(start, m.range.first)
            val name = NAME_FL_RE.findAll(before).lastOrNull()?.groupValues?.get(1)?.trim().orEmpty()
            if (name.isBlank()) continue
            val after = html.substring(m.range.endExclusive, (m.range.endExclusive + 220).coerceAtMost(html.length))
            val total = TOTAL_SPAN_RE.find(after)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val depth = ulDepth(html, m.range.first)
            val id = m.groupValues[1].trim()
            if (id.isBlank()) continue
            result += CxSelfTestChoice(
                id = id,
                name = unescape(name),
                total = total,
                depth = depth,
            )
        }
        return result.distinctBy { it.id }
    }

    /** 按题型 / 按难度：`li` 里一个输入框 + 总数。 */
    fun parseNumberedChoices(
        html: String,
        inputClass: String,
        idAttr: String,
    ): List<CxSelfTestChoice> {
        val result = mutableListOf<CxSelfTestChoice>()
        for (block in LI_RE.findAll(html).map { it.groupValues[1] }) {
            val name = NAME_FL_RE.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val input = Regex("""<input[^>]*class="$inputClass"[^>]*>""").find(block)?.value ?: continue
            val id = attr(input, idAttr)?.trim().orEmpty()
            val total = TOTAL_SPAN_RE.find(block)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (name.isBlank() || id.isBlank()) continue
            result += CxSelfTestChoice(id = id, name = unescape(name), total = total)
        }
        return result.distinctBy { it.id }
    }

    /** 按知识点（题库/错题集共用）：`input name=<topicId>` + `topicTotalSum`。 */
    fun parseTopicChoices(html: String): List<CxSelfTestChoice> {
        val result = mutableListOf<CxSelfTestChoice>()
        for (block in LI_RE.findAll(html).map { it.groupValues[1] }) {
            val name = NAME_FL_RE.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val input = TOPIC_INPUT_RE.find(block)?.value ?: continue
            val id = attr(input, "name")?.trim().orEmpty()
            val total = TOPIC_TOTAL_RE.find(block)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (name.isBlank() || id.isBlank()) continue
            result += CxSelfTestChoice(id = id, name = unescape(name), total = total)
        }
        return result.distinctBy { it.id }
    }

    fun parseCreate(body: String): CxSelfTestCreateResult {
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return CxSelfTestCreateResult(false, message = "新建自测返回格式异常")
        return if (json.optBoolean("status")) {
            CxSelfTestCreateResult(true, taskId = json.optString("taskId"))
        } else {
            CxSelfTestCreateResult(
                false,
                message = json.optString("msg").ifBlank { "新建自测失败" },
            )
        }
    }

    /** 删除响应：实测成功为 `{"msg":"操作成功","status":true}`。 */
    fun parseDelete(body: String): CxSelfTestDeleteResult {
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return CxSelfTestDeleteResult(false, "删除返回格式异常")
        return if (json.optBoolean("status")) {
            CxSelfTestDeleteResult(true)
        } else {
            CxSelfTestDeleteResult(
                false,
                json.optString("msg").ifBlank { "删除失败" },
            )
        }
    }

    fun parseTask(body: String): CxSelfTestTask {
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return CxSelfTestTask(false, false, message = "生成状态返回格式异常")
        if (!json.optBoolean("status")) {
            return CxSelfTestTask(
                false,
                false,
                message = json.optString("msg").ifBlank { "自测试卷生成失败" },
            )
        }
        val paperId = json.optString("paperId")
        val examId = json.optString("examId")
        val taskStatus = json.optString("taskStatus")
        val generated = paperId.isNotBlank() && paperId != "0" ||
            examId.isNotBlank() && examId != "0"
        // 实测响应为 {"taskStatus":"ok","paperId":...}；缺 taskStatus 时以 paperId 为准。
        val done = generated && (taskStatus.isBlank() || taskStatus == "ok")
        return CxSelfTestTask(
            ok = true,
            done = done,
            paperId = paperId.ifBlank { examId },
            message = if (done) "生成完成" else "自测试卷生成中",
        )
    }

    /**
     * 创建表单（与手机端 `create-self-test` 请求一致）。
     *
     * 只支持模拟测验：`selftestMode=0`；`questionNum` 是各方式抽题数之和。
     * 数量为 0 的项不提交，服务端按各自题量校验。
     */
    fun createForm(
        courseId: String,
        clazzId: String,
        cpi: String,
        draft: CxSelfTestDraft,
    ): Map<String, String> {
        val quantities = draft.quantities.filterValues { it > 0 }
        val questionNum = when (draft.method) {
            CxSelfTestMethod.RANDOM -> draft.randomCount.coerceAtLeast(0)
            else -> quantities.values.sum()
        }
        val dirs = JSONArray()
        val types = JSONArray()
        val easies = JSONArray()
        val topics = JSONArray()
        if (draft.method != CxSelfTestMethod.RANDOM) {
            for ((id, number) in quantities) {
                when (draft.method) {
                    CxSelfTestMethod.FOLDER -> dirs.put(
                        JSONObject().put("selectNum", number).put("dirs", JSONArray(id)),
                    )

                    CxSelfTestMethod.TYPE -> types.put(
                        JSONObject().put("selectNum", number).put("type", id.toIntOrNull() ?: 0)
                            .put("typeId", 0),
                    )

                    CxSelfTestMethod.DIFFICULTY -> easies.put(
                        JSONObject().put("selectNum", number).put("easy", id.toIntOrNull() ?: 0),
                    )

                    CxSelfTestMethod.TOPIC -> topics.put(
                        JSONObject().put("selectNum", number).put("topicId", id.toLongOrNull() ?: 0L),
                    )

                    CxSelfTestMethod.RANDOM -> Unit
                }
            }
        }
        return linkedMapOf(
            "topicid" to "0",
            "courseId" to courseId,
            "classId" to clazzId,
            "cpi" to cpi,
            "createType" to draft.source.createType.toString(),
            "selectType" to draft.method.selectType.toString(),
            "selectDirs" to dirs.toString(),
            "selectTypes" to types.toString(),
            "selectEasy" to easies.toString(),
            "selectTopics" to topics.toString(),
            "selectLabels" to "[]",
            "limitTime" to draft.minutes.toString(),
            "questionNum" to questionNum.toString(),
            "doNoRepeat" to draft.doNoRepeat.toString(),
            "title" to draft.title.trim(),
            "selftestMode" to "0",
            "recommendSet" to "{}",
        )
    }

    /** examnotes 说明页：进入自测需要的 answerId / 验证码标记 / 限时。 */
    fun parseEntry(html: String): CxSelfTestEntry {
        fun hidden(id: String): String =
            Regex("""id="$id"[^>]*value="([^"]*)"""")
                .find(html)?.groupValues?.get(1)
                ?.takeIf { it.isNotBlank() }
                ?: Regex("""value="([^"]*)"[^>]*id="$id"""")
                    .find(html)?.groupValues?.get(1)
                    .orEmpty()

        return CxSelfTestEntry(
            examId = hidden("examId").ifBlank { hidden("testPaperId") },
            answerId = hidden("answerId").ifBlank { hidden("testUserRelationId") },
            captchaId = hidden("captchaCaptchaId"),
            captchaCheck = hidden("captchaCheck") == "1",
            needCode = hidden("needCode") == "1",
            limitTime = hidden("limitTime").toIntOrNull() ?: 0,
            selftestMode = hidden("selftestMode").toIntOrNull() ?: 0,
        )
    }

    /**
     * 答题页解析，结构沿用老考试 preview 页（`questionLi` / `answerBg` /
     * `#submitTest`）。手机端 start 页的字段名若不同，会退到隐藏表单里的
     * `type{id}` / `answer{id}`；真机首跑时按实际结构调整。
     */
    fun parseAnswerPage(
        html: String,
        courseId: String,
        classId: String,
        cpi: String,
        examId: String,
    ): CxSelfTestAnswerPage {
        val formInputs = linkedMapOf<String, String>()
        for (tag in INPUT_TAG_RE.findAll(html).map { it.value }) {
            val name = attr(tag, "name") ?: continue
            val value = attr(tag, "value").orEmpty()
            formInputs[name] = value
        }
        // 填空在手机端是 textarea name="answerEditor<blankId>"，先登记名字供保存时填值。
        for (tag in TEXTAREA_TAG_RE.findAll(html).map { it.value }) {
            val name = attr(tag, "name") ?: continue
            if (name.startsWith("answerEditor")) formInputs.putIfAbsent(name, "")
        }
        for (m in TEXTAREA_CONTENT_RE.findAll(html)) {
            val name = m.groupValues[1]
            if (name.startsWith("answerEditor")) {
                val value = cleanText(m.groupValues[2])
                if (value.isNotBlank()) formInputs[name] = value
            }
        }
        val rawSave = Regex("""<form[^>]*id="submitTest"[^>]*action="([^"]*)"""")
            .find(html)?.groupValues?.get(1)
            ?: formInputs["saveUrl"]?.takeIf { it.isNotBlank() }
            ?: Regex("""id="saveUrl"[^>]*value="([^"]*)"""")
                .find(html)?.groupValues?.get(1)
            ?: ""
        val saveUrl = when {
            rawSave.isBlank() -> ""
            rawSave.startsWith("//") -> "https:$rawSave"
            // 答题页自身的 _HOST_ 是 mooc1-2.chaoxing.com；相对 action 必须落到这里，
            // 不是 mooc1-api（否则保存/交卷 404 或 401）。
            rawSave.startsWith("/") -> "https://mooc1-2.chaoxing.com$rawSave"
            else -> rawSave
        }

        val ariaLabels = Regex("aria-label=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
            .findAll(html).map { it.groupValues[1] }.filter { "共" in it }.toList()
        val totalFromPage = ariaLabels.firstNotNullOfOrNull {
            Regex("共\\s*(\\d+)\\s*题").find(it)?.groupValues?.get(1)?.toIntOrNull()
        } ?: Regex("共\\s*(\\d+)\\s*题").find(html)?.groupValues?.get(1)?.toIntOrNull()
        val currentFromPage = ariaLabels.firstNotNullOfOrNull {
            Regex("当前第\\s*(\\d+)\\s*题").find(it)?.groupValues?.get(1)?.toIntOrNull()
        } ?: Regex("当前第\\s*(\\d+)\\s*题").find(html)?.groupValues?.get(1)?.toIntOrNull()
            ?: (formInputs["start"]?.toIntOrNull()?.plus(1))
        val total = totalFromPage
            ?: Regex("""题量:\s*(\d+)""").find(html)?.groupValues?.get(1)?.toIntOrNull()
            ?: formInputs["questionCount"]?.toIntOrNull() ?: 0
        // 手机端答题页是「一页一题」，按 do-exam-s 的 answerMain 结构解析。
        val questions = parseSingleQuestionPage(html, formInputs)

        return CxSelfTestAnswerPage(
            courseId = formInputs["courseId"].orEmpty().ifBlank { courseId },
            classId = formInputs["classId"].orEmpty().ifBlank { classId },
            cpi = formInputs["cpi"].orEmpty().ifBlank { cpi },
            examId = formInputs["examId"].orEmpty().ifBlank { examId },
            testPaperId = formInputs["testPaperId"].orEmpty()
                .ifBlank { formInputs["examRelationId"].orEmpty() }
                .ifBlank { examId },
            testUserRelationId = formInputs["testUserRelationId"].orEmpty()
                .ifBlank { formInputs["examRelationAnswerId"].orEmpty() }
                .ifBlank { formInputs["answerId"].orEmpty() },
            saveUrl = saveUrl,
            formInputs = formInputs,
            questions = questions,
            enc = formInputs["enc"].orEmpty(),
            remainTimeParam = formInputs["remainTimeParam"].orEmpty()
                .ifBlank { formInputs["remainTime"].orEmpty() },
            lastUpdateTime = formInputs["relationAnswerLastUpdateTime"].orEmpty(),
            total = if (total > 0) total else questions.size,
            currentIndex = (currentFromPage ?: 1).coerceAtLeast(1),
            sourceHtml = html,
        )
    }

    /**
     * 整卷预览页（phone/preview）：优先按老桌面 `sigleQuestionDiv` 解析；
     * 如果是多块 `answerMain` 则逐块按单题页解析。解析不出题时返回空 questions，
     * 由调用方回退到逐页翻题。
     */
    fun parseWholePaper(
        html: String,
        courseId: String,
        classId: String,
        cpi: String,
        examId: String,
    ): CxSelfTestAnswerPage {
        val formInputs = linkedMapOf<String, String>()
        for (tag in INPUT_TAG_RE.findAll(html).map { it.value }) {
            attr(tag, "name")?.let { formInputs[it] = attr(tag, "value").orEmpty() }
        }
        for (tag in TEXTAREA_TAG_RE.findAll(html).map { it.value }) {
            attr(tag, "name")?.takeIf { it.startsWith("answerEditor") }
                ?.let { formInputs.putIfAbsent(it, "") }
        }
        for (m in TEXTAREA_CONTENT_RE.findAll(html)) {
            val name = m.groupValues[1]
            if (name.startsWith("answerEditor")) {
                val value = cleanText(m.groupValues[2])
                if (value.isNotBlank()) formInputs[name] = value
            }
        }
        val questions = when {
            // 真实整卷预览主结构：每个 allAnswerList 一块（没有 questionLi/sigleQuestionDiv）。
            ALL_ANSWER_LIST_RE.containsMatchIn(html) -> {
                val starts = ALL_ANSWER_LIST_RE.findAll(html).toList()
                starts.mapIndexedNotNull { i, match ->
                    val end = starts.getOrNull(i + 1)?.range?.first ?: html.length
                    val block = html.substring(match.range.first, end)
                    val question = parseSingleQuestionPage(block, formInputs).firstOrNull()
                        ?: return@mapIndexedNotNull null
                    val startAttr = Regex("name=\"start\" value=\"(\\d+)\"")
                        .find(block)?.groupValues?.get(1)?.toIntOrNull()
                    question.copy(index = (startAttr ?: i) + 1)
                }
            }

            SIGLE_DIV_RE.containsMatchIn(html) -> parseOldExamQuestions(html, formInputs)
            else -> {
                val starts = ANSWER_MAIN_RE.findAll(html).toList()
                if (starts.size <= 1) emptyList()
                else starts.mapNotNull { match ->
                    val end = starts.firstOrNull { it.range.first > match.range.first }
                        ?.range?.first ?: html.length
                    parseSingleQuestionPage(html.substring(match.range.first, end), formInputs)
                        .firstOrNull()
                }
            }
        }
        val rawSave = Regex("""<form[^>]*id="submitTest"[^>]*action="([^"]*)"""")
            .find(html)?.groupValues?.get(1)
            ?: formInputs["saveUrl"].orEmpty()
        val saveUrl = when {
            rawSave.isBlank() -> ""
            rawSave.startsWith("//") -> "https:$rawSave"
            rawSave.startsWith("/") -> "https://mooc1-2.chaoxing.com$rawSave"
            else -> rawSave
        }
        return CxSelfTestAnswerPage(
            courseId = formInputs["courseId"].orEmpty().ifBlank { courseId },
            classId = formInputs["classId"].orEmpty().ifBlank { classId },
            cpi = formInputs["cpi"].orEmpty().ifBlank { cpi },
            examId = formInputs["examId"].orEmpty().ifBlank { examId },
            testPaperId = formInputs["testPaperId"].orEmpty()
                .ifBlank { formInputs["examRelationId"].orEmpty() }
                .ifBlank { examId },
            testUserRelationId = formInputs["testUserRelationId"].orEmpty()
                .ifBlank { formInputs["examRelationAnswerId"].orEmpty() },
            saveUrl = saveUrl,
            formInputs = formInputs,
            questions = questions,
            enc = formInputs["enc"].orEmpty(),
            remainTimeParam = formInputs["remainTimeParam"].orEmpty(),
            lastUpdateTime = formInputs["relationAnswerLastUpdateTime"].orEmpty(),
            total = questions.size,
            currentIndex = 1,
            sourceHtml = html,
        )
    }

    /**
     * 手机端「一页一题」结构（do-exam-s.answerMain / answerCon）：
     * - qid 来自 `div.answerMain[data]` 或隐藏 questionId；
     * - 题干在 `div.tit`，去掉开头的 `<h3>题型</h3>`；
     * - 选项在 `div.mulChoice|answerList[name=A]` 的 `div.answerInfo`；
     * - 答案字段是 `answers<qid>`（单选/多选），填空仍走 answerEditor。
     */
    private fun parseSingleQuestionPage(
        html: String,
        formInputs: Map<String, String>,
    ): List<CxSelfTestQuestion> {
        val main = ANSWER_MAIN_RE.find(html)
        // 整卷预览的每个 allAnswerList 块自带 questionId；全局 formInputs 会被最后一题覆盖，
        // 所以优先从当前块取。
        val blockQid = Regex("name=\"questionId\"[^>]*value=\"(\\d+)\"")
            .find(html)?.groupValues?.get(1)
        val qid = main?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
            ?: blockQid?.takeIf { it.isNotBlank() }
            ?: formInputs["questionId"].orEmpty()
        if (qid.isBlank()) return emptyList()
        val block = main?.let { html.substring(it.range.first) } ?: html
        val type = typeOf(formInputs, qid, block)
        var title = TIT_RE.find(block)?.groupValues?.get(1)
            ?.let { cleanText(TITLE_TYPE_H3_RE.replace(it, " ")) }
            .orEmpty()
        if (title.length <= 2) title = "第 ${formInputs["start"]?.toIntOrNull()?.plus(1) ?: 1} 题"
        val options = if (type == CxSelfTestQType.FILL || type == CxSelfTestQType.ESSAY) {
            emptyList()
        } else {
            val starts = CHOICE_DIV_RE.findAll(block).toList()
            starts.mapIndexedNotNull { index, m ->
                val name = m.groupValues.getOrNull(1).orEmpty().trim().uppercase()
                val key = if (name.length == 1 && name[0] in 'A'..'Z') name
                else ('A' + index).toString()
                val end = starts.getOrNull(index + 1)?.range?.first
                    ?: (m.range.last + 800).coerceAtMost(block.length)
                val inner = block.substring(m.range.last + 1, end)
                val text = ANSWER_INFO_RE.find(inner)?.groupValues?.get(1)
                    ?.let { cleanText(it) }.orEmpty()
                CxSelfTestOption(key, text.take(200), value = key)
            }.distinctBy { it.key }
        }
        val fillTextareas = Regex("""<textarea[^>]*name="answerEditor$qid""").findAll(block).count()
        val fillCount = if (type == CxSelfTestQType.FILL) {
            TITLE_BLANK_RE.findAll(title).count().coerceAtLeast(fillTextareas).coerceAtLeast(1)
        } else {
            1
        }
        return listOf(
            CxSelfTestQuestion(
                id = qid,
                index = (formInputs["start"]?.toIntOrNull()?.plus(1) ?: 1),
                type = type,
                typeName = formInputs["typeName$qid"].orEmpty().ifBlank { type.label },
                title = title,
                options = options,
                fillCount = fillCount,
                existingAnswer = formInputs["answers$qid"].orEmpty()
                    .ifBlank { formInputs["answer$qid"].orEmpty() },
            ),
        )
    }

    /**
     * 逐条照搬老 `exam.py load()`：
     * - qids 来自 `name="answer(\d+)"`（同一 qid 一个题）；
     * - 题目块从 `<div id="sigleQuestionDiv_{qid}"` 到下一个 sigleQuestionDiv；
     * - 题干用 h3 正则（含 span 分值前缀），清脚本/公式/标签；
     * - 选项优先 span[data]+answer_p，其次 answer{qid} 的 input。
     *
     * 兼容填空多空输入 `answer{qid}_1`：先按老正则取 qid，如果少于页面里
     * `name="answer` 的不同前缀数量，再用 `answer(\d+)[^"]*` 补一轮并按 qid 去重。
     */
    private fun parseOldExamQuestions(
        html: String,
        formInputs: Map<String, String>,
    ): List<CxSelfTestQuestion> {
        val qids = extractQids(html)
        if (qids.isEmpty()) return emptyList()
        return qids.mapIndexed { index, qid ->
            val startTag = """<div id="sigleQuestionDiv_$qid""""
            var start = html.indexOf(startTag)
            if (start < 0) start = html.indexOf("sigleQuestionDiv_$qid")
            if (start < 0) {
                return@mapIndexed CxSelfTestQuestion(
                    id = qid,
                    index = index + 1,
                    type = typeOf(formInputs, qid, ""),
                    typeName = formInputs["typeName$qid"].orEmpty(),
                    title = "第 ${index + 1} 题",
                    options = emptyList(),
                )
            }
            var end = html.length
            for (other in qids) {
                if (other == qid) continue
                val ni = html.indexOf("""<div id="sigleQuestionDiv_$other"""", start + 10)
                if (ni > start && ni < end) end = ni
            }
            val block = html.substring(start, end)

            var title = "第 ${index + 1} 题"
            val h3 = OLD_TITLE_RE.find(block)?.groupValues?.get(1)
            if (h3 != null) {
                val text = cleanText(h3)
                if (text.length > 5) title = text
            }

            val options = mutableListOf<CxSelfTestOption>()
            for (m in oldOptionRegex(qid).findAll(block)) {
                val key = m.groupValues[1].trim()
                val text = cleanText(m.groupValues[2]).take(200)
                if (key.isNotEmpty()) options += CxSelfTestOption(key, text, value = key)
            }
            if (options.isEmpty()) {
                var seq = 0
                for (tag in INPUT_TAG_RE.findAll(block).map { it.value }) {
                    if (attr(tag, "name") != "answer$qid") continue
                    val raw = attr(tag, "value").orEmpty()
                    val key = if (raw.length == 1 && raw[0].uppercaseChar() in 'A'..'Z') {
                        raw.uppercase()
                    } else {
                        ('A' + seq).toString()
                    }
                    seq++
                    val pos = block.indexOf(tag)
                    val after = if (pos >= 0) {
                        cleanText(block.substring(pos + tag.length,
                            (pos + tag.length + 200).coerceAtMost(block.length))).take(100)
                    } else {
                        ""
                    }
                    options += CxSelfTestOption(key, after, value = raw)
                }
                options.distinctBy { it.key }
            }

            val type = typeOf(formInputs, qid, block)
            // 填空：手机端是 textarea name="answerEditor<qid><blank>"，老结构是 answer<qid>_n。
            val fillInputs = INPUT_TAG_RE.findAll(block).count {
                attr(it.value, "name").orEmpty().let { name ->
                    name.startsWith("answer$qid") || name.startsWith("answerEditor$qid")
                }
            } + Regex("""<textarea[^>]*name="answerEditor$qid""").findAll(block).count()
            val fillCount = if (type == CxSelfTestQType.FILL) {
                TITLE_BLANK_RE.findAll(title).count().coerceAtLeast(fillInputs).coerceAtLeast(1)
            } else {
                1
            }
            CxSelfTestQuestion(
                id = qid,
                index = index + 1,
                type = type,
                typeName = formInputs["typeName$qid"].orEmpty().ifBlank { type.label },
                title = title,
                options = options,
                fillCount = fillCount,
                existingAnswer = formInputs["answer$qid"].orEmpty(),
            )
        }
    }

    private fun extractQids(html: String): List<String> {
        val all = linkedSetOf<String>()
        // 老结构（exam.py）：name="answer<qid>"
        Regex("name=\"answer(\\d+)\"").findAll(html).forEach { all += it.groupValues[1] }
        // 手机端：name="answers<qid>"（多选/答案容器）
        Regex("name=\"answers(\\d+)\"").findAll(html).forEach { all += it.groupValues[1] }
        // 兜底：题目块 id（填空没有 answer 输入，只能从这里拿 qid）
        Regex("id=\"sigleQuestionDiv_(\\d+)\"").findAll(html).forEach { all += it.groupValues[1] }
        // 带后缀的填空输入 answer<qid>_1
        Regex("name=\"answer(\\d+)[^\"]*\"").findAll(html).forEach { all += it.groupValues[1] }
        return all.sortedBy { it.toLongOrNull() ?: Long.MAX_VALUE }
    }

    private fun typeOf(
        formInputs: Map<String, String>,
        qid: String,
        block: String,
    ): CxSelfTestQType {
        // 先看 typeName：新版自测把填空=2、判断=3，与老考试编码不同。
        val name = formInputs["typeName$qid"].orEmpty()
        when {
            name.contains("多选") -> return CxSelfTestQType.MULTI
            name.contains("单选") -> return CxSelfTestQType.SINGLE
            name.contains("判断") -> return CxSelfTestQType.JUDGE
            name.contains("填空") -> return CxSelfTestQType.FILL
            name.contains("简答") -> return CxSelfTestQType.ESSAY
        }
        return when (formInputs["type$qid"].orEmpty()) {
            "0" -> CxSelfTestQType.SINGLE
            "1" -> CxSelfTestQType.MULTI
            "2" -> CxSelfTestQType.FILL
            "3" -> CxSelfTestQType.JUDGE
            "4" -> CxSelfTestQType.ESSAY
            else -> when {
                Regex("type=\"checkbox\"").containsMatchIn(block) -> CxSelfTestQType.MULTI
                Regex("type=\"radio\"").containsMatchIn(block) -> CxSelfTestQType.SINGLE
                Regex("type=\"text\"").containsMatchIn(block) -> CxSelfTestQType.FILL
                else -> CxSelfTestQType.UNKNOWN
            }
        }
    }

    private fun oldOptionRegex(qid: String) = Regex(
        """<span\s+data="([A-D])"[^>]*qid="$qid"[^>]*class="[^"]*num_option[^"]*"[^>]*>\s*[A-D]\s*</span>\s*""" +
            """<div[^>]*class="fl answer_p"[^>]*>(.*?)</div>""",
        RegexOption.DOT_MATCHES_ALL,
    )

    /**
     * 保存 / 交卷响应：老接口成功时返回 `data=更新时间|剩余时间|新enc`，
     * 失败或已交卷时给 status/msg；这里统一成可读结果。
     */
    fun parseSubmit(body: String): CxSelfTestSubmitResult {
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (json != null) {
            val status = json.optString("status")
            val data = json.optString("data")
            if (status == "submitted" || status == "forceSubmitted") {
                return CxSelfTestSubmitResult(false, "自测已提交")
            }
            val parts = data.split('|')
            if (parts.size >= 3) {
                return CxSelfTestSubmitResult(
                    ok = true,
                    enc = parts[2],
                    lastUpdateTime = parts[0],
                    remainTimeParam = parts[1],
                )
            }
            if (status == "true" || status == "success") {
                return CxSelfTestSubmitResult(true)
            }
            return CxSelfTestSubmitResult(
                false,
                json.optString("msg").ifBlank { "提交失败" },
            )
        }
        return if ("提交成功" in body || "成功" in body) {
            CxSelfTestSubmitResult(true)
        } else {
            CxSelfTestSubmitResult(false, "提交失败")
        }
    }

    private fun cleanText(raw: String): String {
        var text = raw
        text = text.replace(LATEX_IMG_RE) { m ->
            val data = m.groupValues[1]
            val latex = runCatching { java.net.URLDecoder.decode(data, "UTF-8") }
                .getOrDefault(data).trim('"')
            if (latex.isBlank()) " [公式] " else " {$latex} "
        }
        text = text.replace(SCRIPT_RE, " ")
        text = text.replace(TAG_RE, " ")
        return unescape(text).replace(Regex("""\s+"""), " ").trim()
    }

    private fun ulDepth(html: String, position: Int): Int {
        var depth = 0
        for (m in UL_RE.findAll(html)) {
            if (m.range.first >= position) break
            depth += if (m.value.startsWith("</")) -1 else 1
        }
        return depth.coerceAtLeast(0)
    }

    private fun attr(tag: String, name: String): String? =
        Regex("""[\s]$name="([^"]*)"""").find(tag)?.groupValues?.get(1)

    private fun unescape(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")

    private val LIST_ITEM_RE = Regex(
        """<li[^>]*onclick="goTask\(this\);"[^>]*data="([^"]*)"[^>]*>(.*?)</li>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val NAME_RE = Regex("""<p class="name">\s*<span>([^<]*)</span>""", RegexOption.DOT_MATCHES_ALL)
    private val STATUS_RE = Regex("""<b>\s*([^<]*)</b>""")
    private val TASKREF_RE = Regex("""taskrefId=(\d+)""")
    private val RELATION_RE = Regex("""relationid="(\d+)"""")
    private val DIRIDS_RE = Regex("""dirids="([^"]*)"""")
    private val NAME_FL_RE = Regex("""<p class="fl">([^<]*)</p>""")
    private val TOTAL_SPAN_RE = Regex("""/\s*<span[^>]*>\s*(\d+)\s*</span>""")
    private val LI_RE = Regex("""<li>(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)
    private val TOPIC_INPUT_RE = Regex("""<input[^>]*class="topicNum"[^>]*>""")
    private val TOPIC_TOTAL_RE = Regex("""topicTotalSum[^>]*>\s*(\d+)\s*</span>""")
    private val UL_RE = Regex("""</?ul\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val INPUT_TAG_RE = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TEXTAREA_TAG_RE = Regex("""<textarea\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TEXTAREA_CONTENT_RE = Regex(
        """<textarea[^>]*name="([^"]*)"[^>]*>(.*?)</textarea>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val SIGLE_DIV_RE = Regex("id=\"sigleQuestionDiv_(\\d+)\"")
    private val ALL_ANSWER_LIST_RE = Regex(
        "<div[^>]*class=\"[^\"]*allAnswerList[^\"]*\"[^>]*data=\"(\\d+)\"",
    )
    private val ANSWER_MAIN_RE = Regex(
        "<div[^>]*class=\"[^\"]*answerMain[^\"]*\"[^>]*data=\"(\\d+)\"",
    )
    private val TIT_RE = Regex(
        """<div[^>]*class="[^"]*\btit\b[^"]*"[^>]*>(.*?)</div>""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val TITLE_TYPE_H3_RE = Regex("""<h3[^>]*>.*?</h3>""", RegexOption.DOT_MATCHES_ALL)
    private val CHOICE_DIV_RE = Regex(
        """<div[^>]*class="[^"]*(?:mulChoice|answerList)[^"]*"[^>]*name="([A-Za-z]+)"[^>]*>""",
    )
    private val ANSWER_INFO_RE = Regex(
        """<div[^>]*class="[^"]*answerInfo[^"]*"[^>]*>(.*?)</div>""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val ANSWER_NAME_RE = Regex("name=\"answer(\\d+)\"")
    private val OLD_TITLE_RE = Regex(
        """<h3[^>]*>.*?<span[^>]*>.*?</span>\s*(.*?)</h3>""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private const val FALLBACK_WINDOW_BEFORE = 5_000
    private const val FALLBACK_WINDOW_AFTER = 2_500
    private val QUESTION_START_RE =
        Regex("""<div[^>]*class="[^"]*questionLi[^"]*"[^>]*data="(\d+)"""")
    private val TITLE_H3_RE =
        Regex("""<h3[^>]*class="[^"]*mark_name[^"]*"[^>]*>(.*?)</h3>""", RegexOption.DOT_MATCHES_ALL)
    private val OPTION_RE = Regex(
        """<span[^>]*data="[^"]*"[^>]*qid="\d+"[^>]*>\s*([A-Z])\s*</span>\s*""" +
            """<div[^>]*class="[^"]*answer_p[^"]*"[^>]*>(.*?)</div>""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val OPTION_INPUT_RE =
        Regex("""<input[^>]*name="answer\d+"[^>]*value="([A-Z])"""")
    private val TITLE_BLANK_RE = Regex("""_{2,}|（\s*）|\(\s*\)""")
    private val LATEX_IMG_RE = Regex("""<img[^>]*data="([^"]*)"[^>]*>""")
    private val SCRIPT_RE = Regex("""<script[^>]*>.*?</script>""", RegexOption.DOT_MATCHES_ALL)
    private val TAG_RE = Regex("""<[^>]+>""")
}