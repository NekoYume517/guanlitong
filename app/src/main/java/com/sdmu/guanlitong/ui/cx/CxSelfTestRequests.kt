package com.sdmu.guanlitong.ui.cx

import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxSelfTestAnswerPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * 自测二级页之间的内存交接（验证码页、答题页），路由只带句柄。
 *
 * 与 [com.sdmu.guanlitong.ui.cx.GestureSignRequests] 同一套做法：页面参数不进
 * 路由字符串，避免把 Cookie / 票据类内容带进深链或日志。
 */
object CxSelfTestRequests {

    /** 验证码页需要的上下文；[url] 来自列表项的 goTask 地址（含 enc_task）。 */
    data class Captcha(
        val url: String,
        val course: CxCourse,
        val cpi: String,
        val examId: String,
        val answerId: String,
    )

    data class Answer(
        val course: CxCourse,
        val page: CxSelfTestAnswerPage,
        /** 重新验证码时用的入口 URL（task-exam）；为空则只能靠缓存 URL 刷新。 */
        val entryUrl: String = "",
        val cpi: String = "",
        val examId: String = "",
        val answerId: String = "",
    )

    private val captchaStore = mutableMapOf<String, Captcha>()
    private val answerStore = mutableMapOf<String, Answer>()

    /** 列表刷新信号：新建/交卷/返回后让列表重新拉一次。 */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun bump() {
        _version.value = _version.value + 1
    }

    fun putCaptcha(request: Captcha): String {
        val key = UUID.randomUUID().toString()
        captchaStore[key] = request
        return key
    }

    fun captcha(key: String): Captcha? = captchaStore[key]

    fun putAnswer(request: Answer): String {
        val key = UUID.randomUUID().toString()
        answerStore[key] = request
        return key
    }

    fun answer(key: String): Answer? = answerStore[key]
}