package com.sdmu.guanlitong.ui.navigation

import com.sdmu.guanlitong.data.zhs.ZhsQuestion

/**
 * 问答详情的内存暂存：打开详情时暂存问题正文，路由只带稳定 ID。
 *
 * 回答接口不一定带回问题正文，详情页拿不到时靠它兜底；进程死亡后暂存失效，
 * 页面回到「正在读取问题…」。只放内存，不写路由、Intent 或磁盘。
 *
 * 这里**按 questionId 存取**，不能复用 [PayloadVault]：那个的 `put()` 返回的是
 * 随机句柄，而详情页只知道 questionId，键对不上会永远读不到，表现为问题卡片
 * 一直停在「正在读取问题…」、AI 回答提示「问题内容还没加载好」。
 */
object ZhsQaAnswerRequests {

    /** 最多留这么多条，超出按最近最少使用淘汰，避免长期使用后无限增长。 */
    internal const val MAX_ENTRIES = 64

    private val questions = object : LinkedHashMap<String, ZhsQuestion>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ZhsQuestion>): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun put(question: ZhsQuestion) {
        questions[question.id] = question
    }

    /** 只读不取走：同一页面的重复重组、回到前台都要能再读到。 */
    @Synchronized
    fun peek(questionId: String): ZhsQuestion? = questions[questionId]

    @Synchronized
    fun remove(questionId: String) {
        questions.remove(questionId)
    }

    @Synchronized
    fun clear() = questions.clear()
}
