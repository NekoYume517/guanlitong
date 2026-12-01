package com.sdmu.guanlitong.data.refresh

/**
 * 页面实例第一次进入强制刷新一次；同一实例重组、旋转和状态变化不再强制。
 * 页面用 rememberSaveable 保存 consumed，真正重新进入的新实例才会再次为 false。
 */
object PageEntryPolicy {
    fun shouldForce(entryConsumed: Boolean): Boolean = !entryConsumed
}
