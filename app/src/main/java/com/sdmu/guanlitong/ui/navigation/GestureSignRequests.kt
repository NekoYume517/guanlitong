package com.sdmu.guanlitong.ui.navigation

/** 手势签到的展示字段（课程名/活动名），只用于通知与「最近记录」，不是路由必需参数。 */
object GestureSignRequests {
    data class Payload(val courseName: String, val activeName: String)

    private val vault = PayloadVault<Payload>()

    fun put(courseName: String, activeName: String): String =
        vault.put(Payload(courseName, activeName))

    fun peek(handle: String): Payload? = vault.peek(handle)
    fun remove(handle: String) = vault.remove(handle)
    fun clear() = vault.clear()
}
