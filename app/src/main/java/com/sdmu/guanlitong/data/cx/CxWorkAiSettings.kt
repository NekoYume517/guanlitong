package com.sdmu.guanlitong.data.cx

import android.content.Context

/**
 * 「章节任务点 AI 作答」开关。
 *
 * 规则：
 * - 没有可用的模型配置时一律关闭，且不允许打开；
 * - 有配置且用户从未手动改过：默认开启；
 * - 用户手动关掉后持久化关闭；
 * - 配置从无到有后开关恢复可用，仍按「从未改过 = 默认开启」处理。
 */
class CxWorkAiSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(hasModel: Boolean): Boolean {
        if (!hasModel) return false
        return if (prefs.contains(KEY_ENABLED)) prefs.getBoolean(KEY_ENABLED, true) else true
    }

    /** 用户是否手动设置过开关（用于显示「配置后自动开启」提示）。 */
    fun explicitlySet(): Boolean = prefs.contains(KEY_ENABLED)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    private companion object {
        const val PREFS = "cx_work_ai"
        const val KEY_ENABLED = "work_ai_enabled"
    }
}
