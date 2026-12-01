package com.sdmu.guanlitong.data.cx

import android.content.Context

/**
 * 整卷预览 URL 的短期缓存：captcha WebView 捕获后可复用，避免每次重新验证码。
 *
 * URL 带 enc，按敏感数据处理：不打印、不写日志，只存本机 SharedPreferences。
 * 默认 45 分钟过期；加载失败时调用方应 clear 并重新验证。
 */
class CxSelfTestPreviewCache(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(courseId: String, clazzId: String, examId: String, url: String, nowMs: Long = System.currentTimeMillis()) {
        if (url.isBlank()) return
        prefs.edit()
            .putString(key(courseId, clazzId, examId), url)
            .putLong(timeKey(courseId, clazzId, examId), nowMs)
            .apply()
    }

    fun get(
        courseId: String,
        clazzId: String,
        examId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        val url = prefs.getString(key(courseId, clazzId, examId), null) ?: return null
        val savedAt = prefs.getLong(timeKey(courseId, clazzId, examId), 0)
        if (savedAt <= 0 || nowMs - savedAt > TTL_MS) {
            clear(courseId, clazzId, examId)
            return null
        }
        return url
    }

    fun clear(courseId: String, clazzId: String, examId: String) {
        prefs.edit()
            .remove(key(courseId, clazzId, examId))
            .remove(timeKey(courseId, clazzId, examId))
            .apply()
    }

    private fun key(courseId: String, clazzId: String, examId: String) =
        "preview:$courseId:$clazzId:$examId"

    private fun timeKey(courseId: String, clazzId: String, examId: String) =
        "preview_at:$courseId:$clazzId:$examId"

    companion object {
        private const val PREFS = "guanlitong_cx_selftest"
        const val TTL_MS = 45 * 60 * 1000L
    }
}