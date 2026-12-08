package com.sdmu.guanlitong.data.cx

import org.json.JSONArray
import org.json.JSONObject

/**
 * 已答自测详情的纯解析与导出（不依赖 Android，可直接 JVM 单测）。
 *
 * 真实页面结构（手机端 look-detail）：
 * - 外壳页：`input[name=answerId]`；`h3.tepytitH3` 题型分组，`ul.maskSheetUl li[data]` 题号。
 * - 单题页：`.qtContent` 题干、`.qtDetail` 选项、`.rightAnswerContent` 正确答案、
 *   `.qtAnalysis` 解析、`.knowPoints` 难度。
 */
object CxSelfTestExportParser {

    private const val SECTION_RE = """<h3 class="tepytitH3">(.*?)</h3>"""
    private const val CARD_RE = """<li data="(\d+)"[^>]*>(.*?)</li>"""

    fun parseLookPage(html: String): CxLookPage {
        val answerId = Regex("""id="answerId"[^>]*value="([^"]*)"""")
            .find(html)?.groupValues?.get(1)
            ?: Regex("""name="answerId"[^>]*value="([^"]*)"""")
                .find(html)?.groupValues?.get(1)
                .orEmpty()

        val cards = mutableListOf<CxLookCard>()
        val sections = html.split(Regex("(?=<h3 class=\"tepytitH3\">)"))
        for (section in sections) {
            val sectionTitle = Regex(SECTION_RE, RegexOption.DOT_MATCHES_ALL)
                .find(section)?.groupValues?.get(1)
                ?.let(::plainText)
                ?: continue
            val typeLabel = sectionTitle.replace(Regex("""^[一二三四五六七八九十]+[.、]\s*"""), "").trim()
            Regex(CARD_RE, RegexOption.DOT_MATCHES_ALL).findAll(section).forEach { match ->
                val icon = Regex("""<i class="([^"]*)"""")
                    .find(match.groupValues[2])?.groupValues?.get(1).orEmpty()
                cards += CxLookCard(qid = match.groupValues[1], typeLabel = typeLabel, icon = icon)
            }
        }
        return CxLookPage(answerId = answerId, cards = cards)
    }

    fun parseQuestion(html: String, index: Int, typeLabel: String): CxSelfTestExportQuestion? {
        val block = Regex("""<div[^>]*class="[^"]*answerScroll singleQuesId[^"]*"(.*)""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1) ?: html
        val title = firstOfClass(block, "qtContent")
        val options = Regex("""<div[^>]*class="[^"]*qtDetail[^"]*"[^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(block)
            .map { plainText(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toList()
        val correct = firstOfClass(block, "rightAnswerContent")
        if (title.isBlank() && correct.isBlank()) return null
        return CxSelfTestExportQuestion(
            index = index,
            type = typeLabel.ifBlank { "题目" },
            title = title,
            options = options,
            correctAnswer = correct,
            analysis = firstOfClass(block, "qtAnalysis"),
            difficulty = firstOfClass(block, "knowPoints"),
        )
    }

    fun toMarkdown(export: CxSelfTestExport): String = buildString {
        append("# ").append(export.title).append("\n\n")
        append("> 课程：").append(export.courseName.ifBlank { "学习通" })
        append(" ｜ 题数：").append(export.questions.size).append("\n\n---\n\n")
        export.questions.forEach { q ->
            append("## ").append(q.index).append(". ").append(q.type).append("\n\n")
            append("**题目**\n\n").append(q.title.ifBlank { "（题干为空）" }).append("\n\n")
            if (q.options.isNotEmpty()) {
                append("**选项**\n\n")
                q.options.forEach { append("- ").append(it).append('\n') }
                append('\n')
            }
            append("**正确答案**：").append(q.correctAnswer.ifBlank { "（无）" }).append("\n\n")
            if (q.analysis.isNotBlank()) append("**解析**：").append(q.analysis).append("\n\n")
            if (q.difficulty.isNotBlank()) append("**难度**：").append(q.difficulty).append("\n\n")
            append("---\n\n")
        }
    }

    /** 对外导出的 JSON：不含账号与本地 id，只含题目内容。 */
    fun toJson(export: CxSelfTestExport): String {
        val questions = JSONArray()
        export.questions.forEach { q ->
            questions.put(
                JSONObject()
                    .put("index", q.index)
                    .put("type", q.type)
                    .put("title", q.title)
                    .put("options", JSONArray(q.options))
                    .put("correctAnswer", q.correctAnswer)
                    .put("analysis", q.analysis)
                    .put("difficulty", q.difficulty),
            )
        }
        return JSONObject()
            .put("title", export.title)
            .put("courseName", export.courseName)
            .put("exportedAtMs", export.exportedAtMs)
            .put("questions", questions)
            .toString(2)
    }

    private fun firstOfClass(block: String, cls: String): String {
        val m = Regex(
            """<[^>]*class="[^"]*$cls[^"]*"[^>]*>(.*?)</(?:p|div|i|span)>""",
            RegexOption.DOT_MATCHES_ALL,
        ).find(block) ?: return ""
        return plainText(m.groupValues[1])
    }

    private fun plainText(fragment: String): String {
        val noImg = fragment.replace(Regex("<img[^>]*>"), "")
        val noBr = noImg.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        val text = noBr.replace(Regex("<[^>]+>"), "")
        return text.replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace(' ', ' ')
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n\s*\n+"""), "\n")
            .trim()
    }
}
