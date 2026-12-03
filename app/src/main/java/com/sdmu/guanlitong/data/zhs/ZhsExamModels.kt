package com.sdmu.guanlitong.data.zhs

/**
 * 知到「作业考试」里的单元测试。
 *
 * 上游一个单元测试同时存在两套 ID：
 * - [id]（`studentHomeworkList[].id`，路由里也叫 studentExamId），做重做/查卷要它；
 * - [examId]（`examId`），提交答案、查分数要它。
 * 两者都不能互相替代。
 */
data class ZhsExamItem(
    val id: String,
    val examId: String,
    val title: String,
    /** 对应章节，例如「第四章」；列表页作为副标题展示。 */
    val chapter: String,
    /** 已提交时才有分数；未做/作答中为 null。 */
    val score: Int?,
    /** 上游 state：4 = 已提交，5 = 作答中（未提交）。 */
    val state: Int,
    /** 剩余重做机会（上游 backNum）；没有该字段时为 0。 */
    val backNum: Int,
    val totalScore: Int?,
) {
    val submitted: Boolean get() = score != null || state == STATE_SUBMITTED
    val inProgress: Boolean get() = state == STATE_IN_PROGRESS && score == null

    companion object {
        const val STATE_SUBMITTED = 4
        const val STATE_IN_PROGRESS = 5
    }
}

/** 试卷里的一项选项。[id] 是提交时真正要写的值，[text] 用来展示与跨轮比对。 */
data class ZhsExamOption(val id: String, val text: String)

/**
 * 试卷里的一道题。
 *
 * [eid] 是答疑接口使用的加密题号（`questionDtos[].eid`），保存答案必须用它；
 * `id` 在这一侧为 null，不能拿来提交。
 */
data class ZhsExamQuestion(
    val eid: String,
    /** 上游题型 id：1 单选、2 多选、14 判断；其它按单选处理。 */
    val typeId: Int,
    val title: String,
    val options: List<ZhsExamOption>,
) {
    val label: String
        get() = when (typeId) {
            TYPE_SINGLE -> "单选题"
            TYPE_MULTI -> "多选题"
            TYPE_JUDGE -> "判断题"
            else -> "选择题"
        }

    val multiSelect: Boolean get() = typeId == TYPE_MULTI

    /** 题干里的 HTML 会带 `<p>`，展示前清一遍。 */
    val plainTitle: String get() = ZhsExamText.plain(title)

    companion object {
        const val TYPE_SINGLE = 1
        const val TYPE_MULTI = 2
        const val TYPE_JUDGE = 14
    }
}

/** 一份单元测试试卷。 */
data class ZhsExamPaper(
    val stuExamId: String,
    val examId: String,
    val title: String,
    val chapter: String,
    val totalScore: Int?,
    val questions: List<ZhsExamQuestion>,
)

/** 一道题的判分结果：来自 `answer/getStuAnswerInfo`，按题干归并。 */
data class ZhsExamMark(
    /** 该题我选的选项 id。 */
    val answerIds: List<String>,
    /** 得分；满分即答对。 */
    val score: Double,
    val fullScore: Double,
) {
    val correct: Boolean get() = score > 0
}

/** 刷题过程中推给界面的一次状态。 */
data class ZhsExamBrushProgress(
    val examTitle: String,
    val round: Int,
    val maxRounds: Int,
    val message: String,
    val score: Int? = null,
    /** 卷面总分；界面显示「19 / 100 分」用。 */
    val totalScore: Int? = null,
    /** 本轮已处理题数（含沿用已对题）。 */
    val answered: Int = 0,
    /** 本轮总题数；界面画「本轮 x/n 题」小进度条用。 */
    val questionTotal: Int = 0,
    /** 当前正在问模型的题（题干纯文本）。 */
    val aiQuestion: String? = null,
    /** 送给模型的完整提示词。 */
    val aiPrompt: String? = null,
    /** 模型流式输出（增量拼接）。 */
    val aiOutput: String? = null,
    /** 当前题的选项文本，按原顺序；供进度页的 AI 卡片展示。 */
    val aiOptions: List<String> = emptyList(),
    /** 模型这一次的最终选择（选项文本）；空表示还没出结果或已转随机。 */
    val aiChoice: List<String> = emptyList(),
    /** 这次 AI 请求的失败原因（已截断）；空表示没有失败或已成功。 */
    val aiError: String? = null,
    /** [aiError] 所属题目的题干纯文本，和它绑定；用于避免错误串到别的题上。 */
    val aiErrorQuestion: String? = null,
    val finished: Boolean = false,
)

/** 刷题结果。 */
data class ZhsExamBrushResult(
    val score: Int?,
    val rounds: Int,
    val message: String,
    val success: Boolean,
)

/** 题干里的富文本转纯文本。只用于展示和跨轮比对，不参与提交。 */
object ZhsExamText {
    private val TAG = Regex("<[^>]+>")

    fun plain(raw: String?): String = TAG.replace(raw.orEmpty(), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .trim()
}
