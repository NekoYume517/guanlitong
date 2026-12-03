package com.sdmu.guanlitong.data.zhs

import android.content.Context
import android.util.Log
import com.sdmu.guanlitong.data.llm.LlmAssistant
import com.sdmu.guanlitong.data.llm.LlmAssistantResult
import com.sdmu.guanlitong.data.llm.LlmMessage
import com.sdmu.guanlitong.data.llm.LlmStreamEvent
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 单元测试的 AI 作答：把题干、选项、以及「这些组合试过且判错」一起给模型，
 * 要求只回字母。解析时严格校验字母必须落在本题选项内，否则这题交回随机。
 */
object ZhsExamAi {

    internal const val SYSTEM =
        "你是答题助手。只输出答案本身，不要解释、不要 Markdown、不要多余标点。" +
            "单选题与判断题：只输出一个选项字母（如 B）；" +
            "多选题：输出全部正确选项字母、按字母顺序连写（如 ABD），不要输出选项文字、不要解释；" +
            "必须从给定选项中作答；无法确定时就选最可能的那个，绝对不要留空、不要输出空白。"

    /** 一轮最多问几道题，超出的部分交给随机，避免长卷把时间耗在模型上。 */
    const val MAX_AI_QUESTIONS = 30

    fun prompt(question: ZhsExamQuestion, tried: List<List<String>>): String = buildString {
        append("题型：").append(question.label).append('\n')
        append("题干：").append(question.plainTitle).append('\n')
        append("选项：\n")
        question.options.forEachIndexed { index, option ->
            append(letterOf(index)).append(". ").append(option.text).append('\n')
        }
        if (tried.isNotEmpty()) {
            append('\n')
            if (!question.multiSelect && tried.size == 1) {
                // 单选/判断只有一组已判错时，直接把「字母（文字）」说清楚。
                val combo = tried.first()
                val letters = combo.mapNotNull { letterForText(question, it) }
                append("之前选「")
                if (letters.isNotEmpty()) {
                    append(letters.joinToString("、")).append("」（").append(combo.joinToString("、")).append("）")
                } else {
                    append(combo.joinToString("、") { "「$it」" }).append("」")
                }
                append("被判错了，请换一个选项，只回一个字母。\n")
            } else {
                // 多选、或多组已判错：逐行给出「字母（文字）」，避免模型只盯着文字。
                append("已判错的组合：\n")
                tried.forEach { combo ->
                    append("- ").append(renderCombo(question, combo)).append('\n')
                }
                append(
                    "上面这些组合已被判错，请给出一个与它们都不同的组合；" +
                        "单选题只回一个字母，多选题回全部正确字母并按字母顺序连写。\n",
                )
            }
            if (question.multiSelect) {
                val all = question.options.map { it.text }
                if (tried.any { it.toSet() == all.toSet() }) {
                    append("注意：全选也错，说明至少有一个选项是错的。\n")
                }
            }
        }
        append("\n只输出选项字母。")
    }

    /** 选项文字对应的字母；找不到返回 null。用于把已判错组合同时标出字母。 */
    private fun letterForText(question: ZhsExamQuestion, text: String): String? {
        val index = question.options.indexOfFirst { it.text == text }
        return if (index >= 0) letterOf(index).toString() else null
    }

    /** 把一组已判错选项渲染成「B、C（文字、文字）」，字母缺失时退回纯文字。 */
    private fun renderCombo(question: ZhsExamQuestion, combo: List<String>): String {
        val letters = combo.mapNotNull { letterForText(question, it) }
        val texts = combo.joinToString("、")
        return if (letters.isEmpty()) texts else letters.joinToString("、") + "（" + texts + "）"
    }

    /**
     * 解析模型输出；字母不在本题范围内视为失败（返回空）。
     *
     * 模型常回「The answer is B」「答案是：C」「B（乙）」这类带解释的文本，
     * 不能把解释里的英文单词字母当答案。顺序：
     * 1. 明确的「答案 / 选择」标记；
     * 2. 行首或标点分隔的独立大写字母串（A-H）；
     * 3. 兜底取最后一组前后都不是字母的独立大写字母。
     *
     * 字母完全解析不出来时，再按模型实际常见的两种回法兜底：
     * 4. 选项原文：按行/标点切段，去掉「答案/选项/是/：」等前后缀后与选项文本比对；
     * 5. 判断题语义：选项是「正确/错误、对/错、√/×」一类时，把「对/错」映射到对应选项。
     * 兜底同样遵守：单选只返回 1 项、多选每项都在选项内、仍解析不出返回空。
     */
    fun normalize(question: ZhsExamQuestion, raw: String): List<String> {
        val text = stripFence(raw)
        if (text.isBlank()) return emptyList()
        val letters = findLetters(text)
        if (letters.isNotEmpty()) {
            if (!question.multiSelect && letters.size != 1) return emptyList()
            if (letters.any { letterOfIndex(it) !in question.options.indices }) return emptyList()
            return letters.mapNotNull { letter ->
                question.options.getOrNull(letterOfIndex(letter))?.id
            }
        }
        val byText = matchOptionTexts(question, text)
        if (byText.isNotEmpty()) return byText
        // 选项文本是纯数字时，模型的「5 / 第5条 / 第五条 / 选项五」这类数字/序号写法要能命中。
        val byNumber = matchNumericOption(question, text)
        if (byNumber.isNotEmpty()) return byNumber
        return matchJudge(question, text)
    }

    /** 选项原文兜底：逐段整段匹配选项文本，忽略空白与大小写。 */
    private fun matchOptionTexts(question: ZhsExamQuestion, text: String): List<String> {
        val matched = LinkedHashSet<String>()
        text.split(SEGMENT_SPLIT).forEach { rawSegment ->
            val segment = cleanSegment(rawSegment)
            if (segment.isEmpty()) return@forEach
            val direct = exactOptionIds(question, segment)
            if (direct.isNotEmpty()) {
                matched.addAll(direct)
                return@forEach
            }
            val stripped = stripMarks(segment)
            if (stripped != segment) {
                val afterStrip = exactOptionIds(question, stripped)
                if (afterStrip.isNotEmpty()) {
                    matched.addAll(afterStrip)
                    return@forEach
                }
            }
            // 「我认为答案是乙」这类标记在句中的写法：取最后一个标记之后的部分再试整段匹配。
            val tail = MARKER_TAIL.find(segment)?.groupValues?.getOrNull(1)
            if (!tail.isNullOrBlank()) {
                val afterMarker = exactOptionIds(question, stripMarks(cleanSegment(tail)))
                if (afterMarker.isNotEmpty()) {
                    matched.addAll(afterMarker)
                    return@forEach
                }
            }
            matched.addAll(containedOptionIds(question, normalizeText(stripped)))
        }
        val ids = matched.toList()
        if (ids.isEmpty()) return emptyList()
        if (!question.multiSelect && ids.size != 1) return emptyList()
        return ids
    }

    private fun exactOptionIds(question: ZhsExamQuestion, segment: String): List<String> {
        val target = normalizeText(segment)
        if (target.isEmpty()) return emptyList()
        return question.options.filter { normalizeText(it.text) == target }.map { it.id }
    }

    /**
     * 一段文字由多个选项原文用「和/与/及」或标点连起来时（如「甲和乙」），
     * 全部算命中；整段里还有别的字（如「不选甲」）就不算，避免把否定句当答案。
     */
    private fun containedOptionIds(question: ZhsExamQuestion, target: String): List<String> {
        if (target.isEmpty()) return emptyList()
        val hits = question.options.filter { option ->
            val text = normalizeText(option.text)
            text.isNotEmpty() && target.contains(text)
        }
        if (hits.size < 2) return emptyList()
        var rest = target
        hits.sortedByDescending { normalizeText(it.text).length }.forEach { option ->
            rest = rest.replaceFirst(normalizeText(option.text), "")
        }
        rest = CONNECTOR_NOISE.replace(rest, "")
        return if (rest.isEmpty()) hits.map { it.id } else emptyList()
    }

    /**
     * 数字/序号兜底：当本题存在纯数字选项（如 2/5/3/4）时，
     * 模型回「5」「答案 5」「选5」「第5条」「第五条」「选项五」都应命中文本为「5」的选项。
     *
     * 阿拉伯数字按最长连续数字匹配（不会把 15 拆成 1、5）；中文数字只在
     * 「第X条/个/项/题」「选项X」「选X」或整段就是该数字时才认，避免散文里出现「五」被误判。
     * 与其它兜底一致：单选只返回 1 项，多选每项都在选项内，命中不确定时返回空。
     */
    private fun matchNumericOption(question: ZhsExamQuestion, text: String): List<String> {
        val numeric = question.options.filter { NUMERIC_OPTION.matches(normalizeText(it.text)) }
        if (numeric.isEmpty()) return emptyList()
        val byDigits = numeric.associateBy { normalizeText(it.text) }
        val hits = LinkedHashSet<String>()
        NUMBER_TOKEN.findAll(text).forEach { match ->
            byDigits[match.value]?.let { hits.add(it.id) }
        }
        byDigits.forEach { (digits, option) ->
            val number = digits.toIntOrNull() ?: return@forEach
            val chinese = chineseNumeral(number)
            if (chinese.isNotEmpty() && mentionsChineseNumber(text, chinese)) hits.add(option.id)
        }
        val ids = hits.toList()
        if (ids.isEmpty()) return emptyList()
        if (!question.multiSelect && ids.size != 1) return emptyList()
        return ids
    }

    /** 中文数字是否以「第X条/个/项/题」「选项X」「选X」或整段形式出现在答案里。 */
    private fun mentionsChineseNumber(text: String, chinese: String): Boolean {
        val cn = Regex.escape(chinese)
        val patterns = listOf(
            Regex("""第\s*$cn\s*[条个项题]"""),
            Regex("""选\s*项?\s*$cn"""),
            Regex("""$cn\s*[条个项题]"""),
            Regex("""$cn\s*选项"""),
        )
        if (patterns.any { it.containsMatchIn(text) }) return true
        val cleaned = stripMarks(cleanSegment(text)).trim()
        return cleaned == chinese || cleaned == "第$chinese"
    }

    /** 1..99 的阿拉伯数字转中文数字；超出范围返回空串。 */
    private fun chineseNumeral(number: Int): String = when {
        number in 1..9 -> CN_DIGITS[number]
        number == 10 -> "十"
        number in 11..19 -> "十" + CN_DIGITS[number - 10]
        number in 20..99 -> CN_DIGITS[number / 10] + "十" +
            (if (number % 10 == 0) "" else CN_DIGITS[number % 10])
        else -> ""
    }

    /** 判断题兜底：选项里同时有「真」「假」两类文本时，按模型的语义选对应选项。 */
    private fun matchJudge(question: ZhsExamQuestion, text: String): List<String> {
        val trueOption = question.options.firstOrNull { judgeOptionOf(it.text) == true } ?: return emptyList()
        val falseOption = question.options.firstOrNull { judgeOptionOf(it.text) == false } ?: return emptyList()
        val value = judgeValueOf(text) ?: return emptyList()
        return listOf(if (value) trueOption.id else falseOption.id)
    }

    private fun judgeOptionOf(text: String): Boolean? =
        when (normalizeText(cleanSegment(text))) {
            in JUDGE_TRUE_OPTIONS -> true
            in JUDGE_FALSE_OPTIONS -> false
            else -> null
        }

    private fun judgeValueOf(text: String): Boolean? {
        val value = text.lowercase().replace(JUDGE_NOISE, "")
        if (value.isEmpty()) return null
        // 先精确匹配，再按包含判断；否定词优先，避免「不正确」被当成「正确」。
        when (value) {
            in JUDGE_TRUE_WORDS -> return true
            in JUDGE_FALSE_WORDS -> return false
        }
        if (JUDGE_NEGATIVE.any { value.contains(it) }) return false
        if (JUDGE_POSITIVE.any { value.contains(it) }) return true
        return null
    }

    /** 只去掉空白并转小写，用于选项文本比对。 */
    private fun normalizeText(value: String): String =
        value.lowercase().filterNot { it.isWhitespace() }

    /** 去掉一段文本两端的引号、括号、Markdown 与标点。 */
    private fun cleanSegment(segment: String): String =
        segment.replace(SEGMENT_EDGE, "").trim()

    /** 去掉「答案/选项/选/是/：」等前缀与「选项」后缀；最多剥三轮。 */
    private fun stripMarks(segment: String): String {
        var value = segment
        repeat(3) {
            val next = value.replace(MARK_PREFIX, "").replace(MARK_SUFFIX, "").trim()
            if (next == value) return value
            value = next
        }
        return value
    }

    /** 去掉代码块围栏与行内反引号，保留其中的答案文本。 */
    private fun stripFence(raw: String): String = raw
        .replace("```", " ")
        .replace("`", " ")
        .trim()

    private val ANSWER_MARKER = Regex("""答案\s*[:：]?\s*""")
    private val CHOICE_MARKER = Regex("""选择\s*[:：]?\s*""")
    /** 标记之后的一串答案字母，允许「A、B、D」「A,B,D」「A/B/D」「A和B」这类分隔。 */
    private val MARKED_LETTERS = Regex("""[A-Ha-h](?:[\s、,，/和及与]*[A-Ha-h])*""")
    private val DELIMITED =
        Regex("""(?:^|[\s，。,:：;；、/和及与])([A-H]{1,8})(?=$|[\s，。,:：;；、/和及与])""")
    private val DELIMITED_ANY =
        Regex("""(?:^|[\s，。,:：;；、/和及与])([A-Ha-h]{1,8})(?=$|[\s，。,:：;；、/和及与])""")
    private val STANDALONE_UPPER = Regex("""(?<![A-Za-z])([A-H]{1,8})(?![A-Za-z])""")
    private val STANDALONE_ANY = Regex("""(?<![A-Za-z])([A-Ha-h]{1,8})(?![A-Za-z])""")

    /** 选项原文兜底的分段：换行、中英文逗号顿号、句号、分号、冒号与斜杠。 */
    private val SEGMENT_SPLIT = Regex("""[\n\r\t，,、。；;：:｜|/]+""")
    /** 去掉片段两端的空白、引号、括号、Markdown 与标点。 */
    private val SEGMENT_EDGE = Regex(
        """^[\s"'“”‘’「」『』《》()（）\[\]【】<>*#`~_\-—–]+""" +
            """|[\s"'“”‘’「」『』《》()（）\[\]【】<>*#`~_\-—–。.，,、；;：:!！?？]+$""",
    )
    /** 「答案/选项/选择/选/是/答」这类前缀，可带冒号。 */
    private val MARK_PREFIX = Regex("""^(?:正确答案|答案|选项|选择|选|是|答)\s*[:：]?\s*""")
    /** 句尾的「选项/答案」后缀。 */
    private val MARK_SUFFIX = Regex("""\s*(?:选项|答案)$""")
    /** 多个选项原文之间的连接词。 */
    private val CONNECTOR_NOISE = Regex("""[\s和与及跟、,，;；/｜|]+""")
    /** 纯数字选项文本；只对这类选项启用数字/序号兜底。 */
    private val NUMERIC_OPTION = Regex("""\d+""")
    /** 答案里的阿拉伯数字串；取最长连续数字，避免把 15 拆成 1、5。 */
    private val NUMBER_TOKEN = Regex("""\d+""")
    /** 中文数字 0..9，供序号兜底换算。 */
    private val CN_DIGITS = arrayOf("零", "一", "二", "三", "四", "五", "六", "七", "八", "九")
    /** 片段中最后一个「答案/选择」标记之后的部分，用于「我认为答案是乙」这类句子。 */
    private val MARKER_TAIL = Regex(""".*(?:正确答案|答案|选项|选择)\s*[:：]?\s*(.+)$""")

    private val JUDGE_TRUE_OPTIONS =
        setOf("正确", "对", "√", "✓", "是", "true", "t", "yes", "y")
    private val JUDGE_FALSE_OPTIONS =
        setOf("错误", "错", "×", "✗", "✘", "否", "false", "f", "no", "n", "不正确", "不对", "不是")
    private val JUDGE_TRUE_WORDS =
        setOf("对", "正确", "是", "√", "✓", "true", "t", "yes", "y", "v")
    private val JUDGE_FALSE_WORDS =
        setOf("错", "错误", "否", "×", "✗", "✘", "false", "f", "no", "n", "不正确", "不对", "不是", "x")
    /** 判断题文本里不承载语义的字符与前后缀。 */
    private val JUDGE_NOISE = Regex(
        """[\s"'“”‘’「」『』()（）\[\]【】<>*#`~_\-—–。.，,、；;：:!！?？]+""" +
            """|正确答案|答案|选项|选择""",
    )
    private val JUDGE_NEGATIVE = listOf(
        "不正确", "不对", "不是", "错误", "错", "否", "×", "✗", "✘", "false",
    )
    private val JUDGE_POSITIVE = listOf("正确", "对", "是", "√", "✓", "true", "yes")

    private fun findLetters(text: String): List<String> {
        val marker = ANSWER_MARKER.find(text) ?: CHOICE_MARKER.find(text)
        if (marker != null) {
            // 标记之后可能有「是：」等连接词，直接在其后扫描第一串字母。
            val rest = text.substring(marker.range.last + 1)
            val answer = MARKED_LETTERS.find(rest)?.value ?: return emptyList()
            return lettersOf(answer)
        }
        // 「A、B、D」这类分隔写法要把每一组都收下，不能只取最后一个。
        val delimited = DELIMITED.findAll(text).map { it.groupValues[1] }.toList()
            .ifEmpty { DELIMITED_ANY.findAll(text).map { it.groupValues[1] }.toList() }
        if (delimited.isNotEmpty()) return lettersOf(delimited.joinToString(""))
        // 没有标记时取最后一组独立字母；先认大写，避免英文单词被误读。
        val standalone = STANDALONE_UPPER.findAll(text).lastOrNull()?.groupValues?.get(1)
            ?: STANDALONE_ANY.findAll(text).lastOrNull()?.groupValues?.get(1)
            ?: return emptyList()
        return lettersOf(standalone)
    }

    private fun lettersOf(raw: String): List<String> =
        raw.uppercase().filter { it in 'A'..'H' }.map { it.toString() }.distinct()

    /** 失败原因去掉换行并截断，避免撑爆通知或界面；不包含任何凭据。 */
    fun failureMessage(message: String?): String = message.orEmpty()
        .replace(Regex("""\s+"""), " ")
        .trim()
        .take(FAILURE_MAX_CHARS)

    private fun letterOf(index: Int): Char = ('A' + index)

    private fun letterOfIndex(letter: String): Int =
        if (letter.length == 1) letter[0] - 'A' else -1

    /**
     * 用 App 里配置的大模型作答；没有配置时构造前就该被 [LlmAssistant.hasConfiguredModel] 拦下。
     *
     * 这里把底层 stream 一次性聚合成整段文本（等价于非流式 [LlmAssistant.complete]，
     * 同样先收全再解析，不会把「流正常结束但没文本」和「请求失败」混在一起），
     * 额外保留收尾帧的 stopReason，便于诊断模型是被截断（length）还是正常结束。
     */
    fun answerer(context: Context): ZhsExamAnswerer {
        val appContext = context.applicationContext
        return ZhsExamAnswerer { question, tried, sink ->
            val promptText = prompt(question, tried)
            sink.onPrompt(promptText)
            Log.i(TAG, "request start options=${question.options.size} tried=${tried.size}")
            val startedAt = System.currentTimeMillis()
            // 整次请求的超时：底层只有连接/读取超时，模型迟迟不回时可能长时间不结束。
            val events = withTimeoutOrNull(REQUEST_TIMEOUT_MS) {
                LlmAssistant.stream(
                    context = appContext,
                    messages = listOf(LlmMessage(role = "user", text = promptText)),
                    system = SYSTEM,
                    temperature = 0.0,
                    maxTokens = 2_000,
                    source = "知到单元测试",
                ).toList()
            }
            val elapsed = System.currentTimeMillis() - startedAt
            if (events == null) {
                Log.w(TAG, "model timeout after ${elapsed}ms")
                sink.onFailure(TIMEOUT_MESSAGE)
                return@ZhsExamAnswerer emptyList()
            }
            val stopReason = events.filterIsInstance<LlmStreamEvent.Completed>()
                .firstNotNullOfOrNull { it.stopReason }
            when (val result = LlmAssistant.collectText(events)) {
                is LlmAssistantResult.Failure -> {
                    val reason = failureMessage(result.message).ifBlank { "模型返回错误" }
                    Log.w(TAG, "model failure after ${elapsed}ms stop=${stopReason ?: "-"} reason=$reason")
                    sink.onFailure(reason)
                    emptyList()
                }
                is LlmAssistantResult.Success -> {
                    val text = result.text
                    // 一次性把模型原话推给进度卡，再解析。
                    if (text.isNotEmpty()) sink.onDelta(text)
                    if (text.isBlank()) {
                        Log.w(TAG, "model empty after ${elapsed}ms stop=${stopReason ?: "-"} len=0")
                        sink.onFailure(EMPTY_OUTPUT_MESSAGE)
                        emptyList()
                    } else {
                        val answers = normalize(question, text)
                        Log.i(
                            TAG,
                            "model success after ${elapsed}ms stop=${stopReason ?: "-"} " +
                                "len=${text.length} picked=${answers.size} preview=${preview(text)}",
                        )
                        answers
                    }
                }
            }
        }
    }

    /** 日志里展示模型原文：压平空白并截断，只保留可读开头，不含任何凭据。 */
    private fun preview(text: String): String = text
        .replace(Regex("""\s+"""), " ")
        .trim()
        .take(FAILURE_MAX_CHARS)

    private const val TAG = "ZhsExamAi"

    /** 模型流正常结束但没有任何文本时的展示文案。 */
    const val EMPTY_OUTPUT_MESSAGE = "模型没有返回任何内容"

    /** 单题请求超时后的展示文案，日志与界面保持同一说法。 */
    const val TIMEOUT_MESSAGE = "模型响应超时"

    /** 单次模型请求的总超时。 */
    const val REQUEST_TIMEOUT_MS = 20_000L

    /** 失败原因在日志与界面里的最大长度。 */
    const val FAILURE_MAX_CHARS = 200
}
