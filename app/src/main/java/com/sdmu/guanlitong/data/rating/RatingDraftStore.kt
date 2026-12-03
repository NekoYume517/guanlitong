package com.sdmu.guanlitong.data.rating

import android.content.Context

/**
 * 评价草稿：按「身份 + 课程 + 学期」分开存，草稿只在本机。
 *
 * 不做启动缓存刷新，也不会在切换账号后读到其他身份的草稿。
 */
class RatingDraftStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("guanlitong_rating_drafts", Context.MODE_PRIVATE)

    fun load(identityKey: String, courseKey: String, semester: String): RatingDraft? =
        RatingDraftCodec.decode(prefs.getString(keyOf(identityKey, courseKey, semester), null))

    fun save(identityKey: String, draft: RatingDraft) {
        val raw = RatingDraftCodec.encode(draft).toString()
        prefs.edit().putString(keyOf(identityKey, draft.courseKey, draft.semester), raw).apply()
    }

    fun clear(identityKey: String, courseKey: String, semester: String) {
        prefs.edit().remove(keyOf(identityKey, courseKey, semester)).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    /** 不含身份的课程键只用于定位草稿，避免把学号直接写进键名。 */
    private fun keyOf(identityKey: String, courseKey: String, semester: String): String =
        "d_" + RatingSigning.sha256Hex(
            "$identityKey|$courseKey|$semester".toByteArray(Charsets.UTF_8)
        ).take(32)
}