package com.sdmu.guanlitong.data.zhs

import org.json.JSONArray
import org.json.JSONObject

/**
 * 作业考试报文解析。上游字段会缺、会是 null、会把数字写成字符串，这里全部兜底；
 * 关键字段（examId、eid、选项）缺失的条目直接丢弃，宁可不显示也不留半截数据。
 */
internal object ZhsExamParser {

    fun parseList(body: String, pending: Boolean): List<ZhsExamItem> {
        val json = jsonObject(body)
        val list = json.optJSONObject("rt")?.optJSONArray("studentHomeworkList") ?: return emptyList()
        return buildList {
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val examId = item.optString("examId").takeIf { it.isNotBlank() } ?: continue
                add(
                    ZhsExamItem(
                        id = id,
                        examId = examId,
                        title = item.optString("examName").ifBlank { "未命名作业" },
                        chapter = item.optString("cpOrderNumber"),
                        score = scoreOf(item.opt("score")),
                        state = item.optInt("state", if (pending) ZhsExamItem.STATE_IN_PROGRESS else 0),
                        backNum = item.optInt("backNum", 0),
                        totalScore = scoreOf(item.opt("totalScore")),
                    ),
                )
            }
        }
    }

    fun parsePaper(body: String, stuExamId: String, examId: String): ZhsExamPaper {
        val base = jsonObject(body).optJSONObject("rt")?.optJSONObject("examBase")
            ?: throw ZhsException("试卷没有返回内容，请重试", ZhsErrorKind.PARSE)
        val questions = buildList {
            val parts = base.optJSONArray("workExamParts") ?: JSONArray()
            for (p in 0 until parts.length()) {
                val part = parts.optJSONObject(p) ?: continue
                val rows = part.optJSONArray("questionDtos") ?: continue
                for (i in 0 until rows.length()) {
                    questionOf(rows.optJSONObject(i))?.let(::add)
                }
            }
        }
        if (questions.isEmpty()) throw ZhsException("试卷题目为空，请重试", ZhsErrorKind.PARSE)
        return ZhsExamPaper(
            stuExamId = stuExamId,
            examId = examId,
            title = base.optString("name"),
            chapter = base.optString("toChapter"),
            totalScore = scoreOf(base.opt("totalScore")),
            questions = questions,
        )
    }

    fun parseStoredAnswers(body: String): Map<String, List<String>> {
        val rt = jsonObject(body).optJSONObject("rt") ?: return emptyMap()
        val out = LinkedHashMap<String, List<String>>()
        rt.keys().forEach { eid ->
            val answer = rt.optJSONObject(eid)?.optString("answer").orEmpty()
            out[eid] = splitIds(answer)
        }
        return out
    }

    fun parseMarks(body: String): Map<String, ZhsExamMark> {
        val rt = jsonObject(body).optJSONObject("rt") ?: return emptyMap()
        val out = LinkedHashMap<String, ZhsExamMark>()
        rt.keys().forEach { id ->
            val row = rt.optJSONObject(id) ?: return@forEach
            out[id] = ZhsExamMark(
                answerIds = splitIds(row.optString("answer")),
                score = row.optString("score").toDoubleOrNull() ?: 0.0,
                fullScore = row.optString("totalScore").toDoubleOrNull() ?: 0.0,
            )
        }
        return out
    }

    fun parseSubmitScore(body: String): Int? {
        val json = jsonObject(body)
        val rt = json.optJSONObject("rt") ?: return null
        if (rt.optString("statu") == "-1") {
            val message = rt.optString("msg")
            if (message.contains("重复")) throw ZhsException("这份卷已经提交过了", ZhsErrorKind.SERVER)
            if (message.contains("时间") || message.contains("结束")) {
                throw ZhsException(message.ifBlank { "已过截止时间" }, ZhsErrorKind.SERVER)
            }
        }
        return scoreOf(rt.opt("score"))
    }

    fun parseResult(body: String): Pair<Int?, List<ZhsExamResultQuestion>> {
        val rt = jsonObject(body).optJSONObject("rt")
            ?: throw ZhsException("没有取到答卷，请重试", ZhsErrorKind.PARSE)
        val questions = buildList {
            val parts = rt.optJSONObject("examBase")?.optJSONArray("workExamParts") ?: JSONArray()
            for (p in 0 until parts.length()) {
                val rows = parts.optJSONObject(p)?.optJSONArray("questionDtos") ?: continue
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: continue
                    val id = row.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        ZhsExamResultQuestion(
                            numericId = id,
                            title = row.optString("name"),
                            answerIds = emptyList(),
                        ),
                    )
                }
            }
        }
        return scoreOf(rt.opt("score")) to questions
    }

    private fun questionOf(row: JSONObject?): ZhsExamQuestion? {
        if (row == null) return null
        val eid = row.optString("eid").takeIf { it.isNotBlank() } ?: return null
        val options = buildList {
            val array = row.optJSONArray("questionOptions") ?: return@buildList
            for (i in 0 until array.length()) {
                val option = array.optJSONObject(i) ?: continue
                val id = option.optString("id").takeIf { it.isNotBlank() } ?: continue
                add(ZhsExamOption(id, ZhsExamText.plain(option.optString("content"))))
            }
        }
        if (options.isEmpty()) return null
        return ZhsExamQuestion(
            eid = eid,
            typeId = row.optJSONObject("questionType")?.optInt("id", ZhsExamQuestion.TYPE_SINGLE)
                ?: ZhsExamQuestion.TYPE_SINGLE,
            title = row.optString("name"),
            options = options,
        )
    }

    private fun jsonObject(body: String): JSONObject =
        runCatching { JSONObject(body) }.getOrElse {
            throw ZhsException("知到返回的数据格式异常", ZhsErrorKind.PARSE)
        }

    private fun splitIds(raw: String): List<String> =
        raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** 上游分数可能是数字、字符串、也可能是 "60.0"。 */
    fun scoreOf(value: Any?): Int? = when (value) {
        null -> null
        is Number -> value.toInt()
        is String -> value.trim().toDoubleOrNull()?.toInt()
        else -> null
    }
}
