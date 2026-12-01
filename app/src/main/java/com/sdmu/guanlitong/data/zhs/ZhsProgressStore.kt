package com.sdmu.guanlitong.data.zhs

import android.content.Context
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** 知到课程进度快照里的最小字段；不含 secret/recruitAndCourseId/Cookie。 */
data class ZhsProgressCourse(
    val courseId: Long,
    val recruitId: Long,
    val name: String,
    val shared: Boolean,
    val progress: Int?,
)

/** 一个账号最近一次课程列表刷新后的进度快照。 */
data class ZhsProgressSnapshot(
    val accountKey: String,
    val courses: List<ZhsProgressCourse>,
    val savedAt: Long,
    /** 共享课或翻转课返回数量触顶 PAGE_SIZE 时，列表可能还有更多。 */
    val mayHaveMore: Boolean,
)

/**
 * 知到课程进度的轻量本地持久化。
 *
 * 账号用 SHA-256 摘要隔离（不落明文手机号）；字段只有 courseId / recruitId / name /
 * shared / progress / savedAt，绝不写 secret（recruitAndCourseId）、Cookie 或 AES key。
 * 每次列表刷新成功后整体替换当前账号的课程数组，自然删除已消失的 courseId。
 */
object ZhsProgressStore {

    private const val PREFS = "zhs_progress"
    private const val KEY_PREFIX = "snapshot_"

    fun keyFor(account: String): String = sha256Hex("zhs:$account")

    fun load(context: Context, account: String): ZhsProgressSnapshot? {
        if (account.isBlank()) return null
        val key = keyFor(account)
        val raw = prefs(context).getString(KEY_PREFIX + key, null) ?: return null
        return ZhsProgressCodec.decode(raw)?.takeIf { it.accountKey == key }
    }

    fun replace(
        context: Context,
        account: String,
        courses: List<ZhsProgressCourse>,
        savedAt: Long,
        mayHaveMore: Boolean,
    ) {
        if (account.isBlank()) return
        val key = keyFor(account)
        val snapshot = ZhsProgressSnapshot(
            accountKey = key,
            courses = courses.distinctBy { it.courseId },
            savedAt = savedAt,
            mayHaveMore = mayHaveMore,
        )
        prefs(context).edit()
            .putString(KEY_PREFIX + key, ZhsProgressCodec.encode(snapshot))
            .apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun sha256Hex(raw: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

/** 知到进度快照的 JSON 编解码；字段固定，坏记录单独丢弃。 */
object ZhsProgressCodec {

    fun encode(snapshot: ZhsProgressSnapshot): String = JSONObject().apply {
        put("accountKey", snapshot.accountKey)
        put("savedAt", snapshot.savedAt)
        put("mayHaveMore", snapshot.mayHaveMore)
        put("courses", JSONArray().apply {
            snapshot.courses.forEach { course ->
                put(JSONObject().apply {
                    put("courseId", course.courseId)
                    put("recruitId", course.recruitId)
                    put("name", course.name)
                    put("shared", course.shared)
                    put("progress", course.progress ?: JSONObject.NULL)
                })
            }
        })
    }.toString()

    fun decode(raw: String?): ZhsProgressSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val courses = root.optJSONArray("courses") ?: JSONArray()
            val list = buildList {
                for (index in 0 until courses.length()) {
                    val item = courses.optJSONObject(index) ?: continue
                    val courseId = item.optLong("courseId", 0L).takeIf { it > 0 } ?: continue
                    add(
                        ZhsProgressCourse(
                            courseId = courseId,
                            recruitId = item.optLong("recruitId", 0L),
                            name = item.optString("name"),
                            shared = item.optBoolean("shared", false),
                            progress = if (item.isNull("progress")) {
                                null
                            } else {
                                item.optInt("progress", -1).takeIf { it in 0..100 }
                            },
                        ),
                    )
                }
            }
            ZhsProgressSnapshot(
                accountKey = root.optString("accountKey"),
                courses = list,
                savedAt = root.optLong("savedAt", 0L),
                mayHaveMore = root.optBoolean("mayHaveMore", false),
            )
        }.getOrNull()
    }
}
