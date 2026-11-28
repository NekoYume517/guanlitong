package com.sdmu.guanlitong.data.sportsyun

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** 旧 JSP 的容错解析：按表头识别内容，不依赖页面位置、合并单元格或指标顺序。 */
object SportsyunParser {

    fun current(html: String): SportsyunCurrent {
        val rows = documentRows(html)
        if (rows.none { it.take(4) == listOf("项目名称", "测试成绩", "分数", "结论") }) {
            throw parseError("当前体测成绩表")
        }
        val headerIndex = rows.indexOfFirst { it.take(4) == listOf("项目名称", "测试成绩", "分数", "结论") }
        val currentHeader = rows[headerIndex]
        val summaryLabels = CURRENT_SUMMARY.filter { label -> currentHeader.any { it.startsWith(label) } }
        val items = mutableListOf<SportsyunScore>()
        var bonus = "—"
        var deduction = "—"
        var totalScore = "—"
        var grade = "—"
        var summary = false
        rows.drop(headerIndex + 1).forEach { row ->
            var index = 0
            while (index + 3 < row.size) {
                val name = row[index]
                val result = row[index + 1]
                val score = row[index + 2]
                val level = row[index + 3]
                if (name !in CURRENT_ITEMS) break
                items += SportsyunScore(name, result.valueOrDash(), score.valueOrDash(), level.valueOrDash())
                index += 4
                if (!summary && name == "身高测量") {
                    val tail = row.drop(index)
                    if (tail.size >= summaryLabels.size) {
                        summaryLabels.forEachIndexed { labelIndex, label ->
                            val value = tail.getOrNull(labelIndex).valueOrDash()
                            when (label) {
                                "加分" -> bonus = value
                                "减分" -> deduction = value
                                "体测总成绩" -> totalScore = value
                                "体测总结论" -> grade = value
                            }
                        }
                        summary = true
                    }
                }
            }
        }
        if (items.isEmpty()) throw parseError("当前体测项目")
        return SportsyunCurrent(
            items = items,
            bonus = bonus,
            deduction = deduction,
            totalScore = totalScore,
            grade = grade,
        )
    }

    fun history(html: String): List<SportsyunHistoryRecord> {
        val table = Jsoup.parse(html).select("table").firstOrNull { table ->
            rows(table).any { it.contains("学年") && it.contains("体测成绩") }
        } ?: throw parseError("历年体测成绩表")
        val rows = rows(table)
        val header = rows.first { it.contains("学年") && it.contains("体测成绩") }
        val year = header.indexOf("学年")
        val score = header.indexOf("体测成绩")
        val grade = header.indexOf("体测等级")
        return rows.dropWhile { it !== header }.drop(1).mapNotNull historyRows@ { row ->
            val value = row.getOrNull(year).orEmpty()
            if (value.isBlank() || row.size <= maxOf(year, score, grade)) {
                null
            } else {
                SportsyunHistoryRecord(value, row[score].valueOrDash(), row[grade].valueOrDash())
            }
        }
    }

    fun prescription(html: String): SportsyunPrescription {
        val doc = Jsoup.parse(html)
        val table = doc.select("table").firstOrNull { table ->
            rows(table).any { it.firstOrNull() == "评价指标" }
        } ?: throw parseError("运动处方指标表")
        val rows = rows(table)
        val header = rows.first { it.firstOrNull() == "评价指标" }.drop(1)
        fun named(name: String): List<String> =
            rows.firstOrNull { it.firstOrNull() == name }?.drop(1).orEmpty()
        val results = named("测试成绩")
        val scores = named("得分")
        val levels = named("评价等级")
        if (header.isEmpty() || results.size != header.size) throw parseError("运动处方指标")
        val metrics = header.indices.map { index ->
            SportsyunScore(
                name = header[index],
                result = results[index].valueOrDash(),
                score = scores.getOrNull(index).valueOrDash(),
                level = levels.getOrNull(index).valueOrDash(),
            )
        }
        val summary = doc.select("table").firstOrNull { rows(it).any { it.firstOrNull() == "测试得分" } }
        val summaryRow = summary?.let { rows(it).firstOrNull { it.firstOrNull() == "测试得分" } }.orEmpty()
        val sectionText = doc.body().text()
        val diagnosis = sectionText.substringAfter("三、健康诊断", "")
            .substringBefore("四、运动处方").trim().let(::oneLine)
        val exerciseTable = doc.select("table").firstOrNull { table ->
            rows(table).flatten().any { it == "心肺机能" } && rows(table).flatten().any { it == "柔韧素质" }
        }
        val exercises = mutableListOf<Pair<String, String>>()
        var pending = mutableListOf<String>()
        exerciseTable?.let { tableElement ->
            rows(tableElement).forEach { row ->
                val categories = row.map(::oneLine).filter { it in EXERCISE_CATEGORIES }
                if (categories.isNotEmpty()) {
                    pending = categories.toMutableList()
                } else if (pending.isNotEmpty()) {
                    val advice = row.map(::oneLine).filter { it.isNotBlank() }
                    if (advice.isNotEmpty()) {
                        pending.forEachIndexed { index, category ->
                            advice.getOrNull(index)?.takeIf { it.isNotBlank() }?.let {
                                exercises += category to it
                            }
                        }
                        pending = mutableListOf()
                    }
                }
            }
        }
        return SportsyunPrescription(
            metrics = metrics,
            totalScore = summaryRow.getOrNull(1).valueOrDash(),
            bonus = summaryRow.getOrNull(3).valueOrDash(),
            deduction = summaryRow.getOrNull(5).valueOrDash(),
            diagnosis = diagnosis,
            exercises = exercises,
        )
    }

    fun standards(html: String): SportsyunStandards {
        val rows = documentRows(html)
        val male = standardTable("大学男生", "引体向上", rows)
        val female = standardTable("大学女生", "仰卧起坐", rows)
        fun grid(title: String): List<List<String>> {
            val start = rows.indexOfFirst { it.firstOrNull() == title }
            if (start < 0) throw parseError(title)
            return rows.drop(start + 1).takeWhile { row ->
                row.firstOrNull()?.startsWith("表") != true
            }.filter { row -> row.any { it.isNotBlank() } }
        }
        return SportsyunStandards(
            male,
            female,
            SportsyunGrid("体重指数（BMI）", grid("表三：体重指数(BMI)单项评分表")),
            SportsyunGrid("加分项目", grid("表四：学生体质测试加分项目评分表")),
        )
    }

    private fun standardTable(title: String, strength: String, rows: List<List<String>>): SportsyunStandardTable {
        val sectionTitle = STANDARD_TITLES.getValue(title)
        val start = rows.indexOfFirst { it.firstOrNull() == sectionTitle }
        if (start < 0) throw parseError(sectionTitle)
        val end = rows.withIndex().drop(start + 1)
            .firstOrNull { it.value.firstOrNull() in STANDARD_TITLES.values }?.index ?: rows.size
        val section = rows.subList(start + 1, end)
        val header = section.firstOrNull { row ->
            row.firstOrNull() == "分值\\项目" && row.any { it.startsWith(strength) }
        } ?: throw parseError("评分标准表头")
        val metrics = header.drop(1).filter { it.isNotBlank() && it != "分值" }
        val entries = mutableListOf<SportsyunStandardEntry>()
        var level = ""
        section.dropWhile { it !== header }.drop(1).forEach { raw ->
            if (raw.any { it.startsWith("各项指标的权重比例") }) return@forEach
            val row = raw.toMutableList()
            if (row.firstOrNull()?.isDigits() != true) {
                level = row.removeFirstOrNull()?.replace(Regex("\\s+"), "").orEmpty()
                if (level !in LEVELS) return@forEach
            }
            if (row.firstOrNull()?.isDigits() == true) {
                entries += SportsyunStandardEntry(level, row[0], row.drop(1))
            }
        }
        if (metrics.isEmpty() || entries.isEmpty() || entries.any { it.values.size != metrics.size }) {
            throw parseError("评分标准分值")
        }
        val weightText = section.flatten()
            .firstOrNull { it.contains("各项指标的权重比例") }.orEmpty()
            .substringAfter("各项指标的权重比例：")
        val weights = WEIGHT.findAll(weightText).map { it.groupValues[1].trim() to it.groupValues[2] }.toList()
        return SportsyunStandardTable(title, metrics, entries, weights)
    }

    private fun documentRows(html: String): List<List<String>> = Jsoup.parse(html).select("tr").map { row ->
        row.children().filter { it.tagName() == "td" || it.tagName() == "th" }
            .map { oneLine(it.text()) }
    }

    private fun gridRows(rows: List<List<String>>): List<List<String>> = rows
        .map { row -> row.map(::oneLine) }
        .filter { row -> row.any { it.isNotBlank() } }
        .filterNot { row -> row.size == 1 && row[0].startsWith("体重指数BMI是") }

    private fun rows(table: Element): List<List<String>> = table.select("tr").map { row ->
        row.children().filter { it.tagName() == "td" || it.tagName() == "th" }
            .map { oneLine(it.text()) }
    }

    private fun String?.valueOrDash(): String = this?.takeIf { it.isNotBlank() } ?: "—"
    private fun String.isDigits(): Boolean = isNotEmpty() && all(Char::isDigit)
    private fun parseError(name: String) = SportsyunException(
        SportsyunErrorKind.PARSE,
        "${name}没有识别出来，网页格式可能有变化",
    )

    private val CURRENT_ITEMS = setOf("身高测量", "体重测量", "肺活量", "50米跑", "立定跳远", "1000米跑", "800米跑", "坐体前屈", "引体向上", "仰卧起坐", "左眼视力", "右眼视力")
    private val CURRENT_SUMMARY = listOf("加分", "减分", "体测总成绩", "体测总结论")
    private val LEVELS = setOf("优秀", "良好", "及格", "不及格")
    private val STANDARD_TITLES = mapOf(
        "大学男生" to "表一：学生体质测试评分标准（大学男生）",
        "大学女生" to "表二：学生体质测试评分标准（大学女生）",
        "表三：体重指数(BMI)单项评分表" to "表三：体重指数(BMI)单项评分表",
        "表四：学生体质测试加分项目评分表" to "表四：学生体质测试加分项目评分表",
    )
    private val WEIGHT = Regex("([^：%]+)：(\\d+(?:\\.\\d+)?)%")
    private val EXERCISE_CATEGORIES = setOf("心肺机能", "速度力量素质", "柔韧素质", "力量与耐力")
}

private fun oneLine(value: String): String = value.replace(Regex("\\s+"), " ").trim()
