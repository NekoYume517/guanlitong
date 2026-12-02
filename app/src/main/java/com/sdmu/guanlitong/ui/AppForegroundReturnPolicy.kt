package com.sdmu.guanlitong.ui

/**
 * 区分「整个 App 从后台回来」与「应用内 Activity 切换」的纯状态机。
 *
 * - 最后一个 Activity detach 后不立刻算后台；调用方延迟一段时间再调
 *   [onBackgroundDelayElapsed]，届时仍没有 Activity 才算真正进入后台；
 * - 延迟窗口内又有 attach（应用内 A→B）→ [onAttach] 返回 false；
 * - 真正后台过再 attach → 返回 true，并且只消费一次。
 */
class ForegroundReturnPolicy {

    private var pendingBackground = false
    private var wentBackground = false

    fun onDetach() {
        pendingBackground = true
    }

    /** 延迟窗口结束时调用：返回这次是否真正进入后台。 */
    fun onBackgroundDelayElapsed(): Boolean {
        if (!pendingBackground) return false
        pendingBackground = false
        wentBackground = true
        return true
    }

    /** 新 Activity attach：返回这次是否「从后台回来」；结果只消费一次。 */
    fun onAttach(): Boolean {
        pendingBackground = false
        val returned = wentBackground
        wentBackground = false
        return returned
    }
}
