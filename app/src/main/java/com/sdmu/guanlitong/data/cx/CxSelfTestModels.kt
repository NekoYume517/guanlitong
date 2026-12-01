package com.sdmu.guanlitong.data.cx

/**
 * 学习通「自测」模型，对照老项目 exam-tool 与 chaoxing-fenbushi 里抓到的
 * `stu-exam-list.js` / 手机端 `selftest-page` 页面。
 *
 * 当前只适配「模拟测验」：提交后才能看答案，不需要逐题作答/交卷中途展示解析。
 */

/** 自测列表项状态；页面只给「待做 / 已完成」两种文案。 */
enum class CxSelfTestStatus(val label: String) {
    PENDING("待做"),
    DONE("已完成"),
    UNKNOWN("未知"),
    ;

    companion object {
        fun fromLabel(raw: String): CxSelfTestStatus = when {
            raw.contains("待做") -> PENDING
            raw.contains("已完成") -> DONE
            else -> UNKNOWN
        }
    }
}

/** 「我的自测」列表项；[taskrefId] 是进入自测时 examId 用的数字 id。 */
data class CxSelfTestItem(
    val title: String,
    val taskrefId: String,
    val status: CxSelfTestStatus,
    val enterUrl: String = "",
)

/** 题目来源：题库 / 错题集（对应 createType 0 / 1）。 */
enum class CxSelfTestSource(val createType: Int, val label: String) {
    QUESTION_BANK(0, "题库"),
    WRONG_BOOK(1, "错题集"),
}

/** 抽题方式（对应 selectType）。 */
enum class CxSelfTestMethod(val selectType: Int, val label: String) {
    RANDOM(0, "随机抽题"),
    FOLDER(1, "从文件夹选题"),
    TYPE(2, "按题型选题"),
    DIFFICULTY(3, "按难度选题"),
    TOPIC(4, "按知识点选题"),
}

/**
 * 一个可选题项（文件夹 / 题型 / 难度 / 知识点）。
 *
 * [id] 是提交时要回传的标识：文件夹是原始 `dirids`（如 `[253747194]`），
 * 题型是 `data` 数字，难度是该档位，知识点是题目的 `name`。
 */
data class CxSelfTestChoice(
    val id: String,
    val name: String,
    val total: Int,
    val depth: Int = 0,
    /** 按题型时有独立 typeId，老页面为 0。 */
    val typeId: String = "0",
)

/** 一门课的抽题选项集合；按需加载，不用一次全取。 */
data class CxSelfTestOptions(
    val items: List<CxSelfTestChoice> = emptyList(),
)

/** 新建自测的表单（只保留模拟测验需要的字段）。 */
data class CxSelfTestDraft(
    val title: String,
    val minutes: Int,
    val source: CxSelfTestSource,
    val method: CxSelfTestMethod,
    /** 随机抽题的数量；其它方式用 [quantities]。 */
    val randomCount: Int = 0,
    /** choice.id → 抽题数量，只保留 > 0 的项。 */
    val quantities: Map<String, Int> = emptyMap(),
    val doNoRepeat: Boolean = false,
)

/** 新建结果：成功时带生成任务 id，失败带可读原因。 */
data class CxSelfTestCreateResult(
    val ok: Boolean,
    val taskId: String = "",
    val message: String = "",
)

/** 生成任务轮询状态。 */
data class CxSelfTestTask(
    val ok: Boolean,
    val done: Boolean,
    val paperId: String = "",
    val message: String = "",
)

/**
 * 进入自测前的说明页参数（examnotes）。
 *
 * [captchaCheck] 为 true 时必须先由用户在 WebView 里完成官方验证码，
 * 拿到一次性的 `captchavalidate` 才能换到答题页。
 */
data class CxSelfTestEntry(
    val examId: String,
    val answerId: String,
    val captchaId: String,
    val captchaCheck: Boolean,
    val needCode: Boolean,
    val limitTime: Int,
    val selftestMode: Int,
)

/** 题型：用于 AI 提示词与答案格式校验。 */
enum class CxSelfTestQType(val code: String, val label: String) {
    SINGLE("single", "单选题"),
    MULTI("multi", "多选题"),
    JUDGE("judge", "判断题"),
    FILL("fill", "填空题"),
    ESSAY("essay", "简答题"),
    UNKNOWN("unknown", "未知题型"),
}

/** 答题页上的一道题。 */
data class CxSelfTestQuestion(
    val id: String,
    val index: Int,
    val type: CxSelfTestQType,
    val typeName: String,
    val title: String,
    val options: List<CxSelfTestOption>,
    val fillCount: Int = 1,
    val existingAnswer: String = "",
)

data class CxSelfTestOption(
    val key: String,
    val text: String,
    /** 页面 input 的 value；与展示字母不同时提交用它（老结构为空表示用 key）。 */
    val value: String = "",
)

/**
 * 一张答题页：隐藏表单、保存地址与题目列表。
 *
 * 老考试的 preview-save / reVersionSubmitTestNew 仍可直接用这些字段提交；
 * 手机端 start 页如果给的 saveUrl 不同，优先用页面里的。
 */
data class CxSelfTestAnswerPage(
    val courseId: String,
    val classId: String,
    val cpi: String,
    val examId: String,
    val testPaperId: String,
    val testUserRelationId: String,
    val saveUrl: String,
    val formInputs: Map<String, String>,
    val questions: List<CxSelfTestQuestion>,
    val enc: String,
    val remainTimeParam: String,
    val lastUpdateTime: String,
    val total: Int,
    /** 当前是第几题（1-based）；手机端答题页一页一题。 */
    val currentIndex: Int = 1,
    /** 原始答题页 HTML，仅用于解析失败时脱敏诊断，不落盘、不写日志。 */
    val sourceHtml: String = "",
    /** 整卷预览 URL；旧项目的保存/交卷 Referer 用它。 */
    val referer: String = "",
)

/** 删除结果：服务端可能 200 + status=false，不能只看 HTTP 码。 */
data class CxSelfTestDeleteResult(val ok: Boolean, val message: String = "")

/** 单次提交结果。 */
data class CxSelfTestSubmitResult(
    val ok: Boolean,
    val message: String = "",
    val enc: String = "",
    val remainTimeParam: String = "",
    val lastUpdateTime: String = "",
)