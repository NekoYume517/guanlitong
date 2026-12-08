package com.sdmu.guanlitong.data.cx

/**
 * 已导出的自测（只保留正确答案，不含我的答案）。
 *
 * 由「已完成」自测项导出：题目、选项、正确答案、解析（如有）、难度。
 */
data class CxSelfTestExport(
    val id: String,
    val accountKey: String,
    val courseName: String,
    val title: String,
    val exportedAtMs: Long,
    val questions: List<CxSelfTestExportQuestion>,
)

data class CxSelfTestExportQuestion(
    val index: Int,
    val type: String,
    val title: String,
    val options: List<String>,
    val correctAnswer: String,
    val analysis: String = "",
    val difficulty: String = "",
)

/** 查看试卷外壳页的解析结果：答题记录 id + 题号/题型/对错图标。 */
data class CxLookPage(
    val answerId: String,
    val cards: List<CxLookCard>,
)

data class CxLookCard(
    val qid: String,
    val typeLabel: String,
    /** right_icon / wrong_icon / bandui_icon；导出只用正确答案，这里仅作顺序依据。 */
    val icon: String = "",
)
