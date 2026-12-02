package com.sdmu.guanlitong.ui.navigation

import com.sdmu.guanlitong.data.zhs.ZhsQuestion

/**
 * 问答详情的内存句柄：打开详情时暂存问题正文，路由只带稳定 ID。
 *
 * 回答接口不一定带回问题正文，详情页拿不到时用它兜底；进程死亡后句柄失效，
 * 页面回到「正在读取问题…」并靠回答接口重新取正文。
 */
object ZhsQaAnswerRequests {
    private val vault = PayloadVault<ZhsQuestion>()

    fun put(question: ZhsQuestion): String = vault.put(question)
    fun peek(id: String): ZhsQuestion? = vault.peek(id)
    fun remove(id: String) = vault.remove(id)
}
