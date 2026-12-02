package com.sdmu.guanlitong.ui.navigation

import com.sdmu.guanlitong.data.cx.CxNoticeEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 收件箱详情的内存暂存：路由只带一次性句柄，不放整条通知 JSON。
 *
 * 详情页优先按 [Payload.snapshot].id 从 CxNoticeStore（当前账号）重取最新数据；
 * 签到页里临时伪造的通知（不在本地库里）直接用快照兜底。
 * [version] 用于详情手动签到后通知父列表回来重扫。
 */
object CxInboxDetailRequests {

    data class Payload(
        val snapshot: CxNoticeEntity,
        /** 从签到卡片进来时带课程/活动名称，手划页写「最近记录」用。 */
        val courseName: String = "",
        val activeName: String = "",
    )

    private val vault = PayloadVault<Payload>()

    private val _version = MutableStateFlow(0)

    /** 详情里发生过手动签到等需要父列表刷新的变化；只增不减。 */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun put(payload: Payload): String = vault.put(payload)

    fun peek(handle: String): Payload? = vault.peek(handle)

    fun remove(handle: String) = vault.remove(handle)

    fun notifyParentChanged() {
        _version.value = _version.value + 1
    }
}
