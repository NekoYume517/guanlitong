package com.sdmu.guanlitong.data.cx

import android.content.Context

/**
 * 自测答题页的本地偏好：AI 作答后是否额外生成「解析」。
 *
 * 默认开启；与草稿、预览缓存共用 prefs 文件，键独立。关闭后只填答案，
 * 不再发起第二次解析调用（省 token/时间），已有解析保持不变。
 */
class CxSelfTestSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun explanationEnabled(): Boolean = prefs.getBoolean(KEY_EXPLANATION, true)

    fun setExplanationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EXPLANATION, enabled).apply()
    }

    companion object {
        private const val PREFS = "guanlitong_cx_selftest"
        private const val KEY_EXPLANATION = "explain:enabled"
    }
}
