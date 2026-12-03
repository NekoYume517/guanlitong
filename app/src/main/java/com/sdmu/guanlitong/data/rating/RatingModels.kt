package com.sdmu.guanlitong.data.rating

import org.json.JSONArray
import org.json.JSONObject

/** 评价身份来源；服务端课程键与绑定请求都用这两个名字。 */
enum class RatingSource(val serverName: String) {
    Jwxt("jwxt"),
    Grab("grab"),
    Sdgy("sdgy"),
}

/** 一次评价操作的目标课程：只带稳定字段，不含 Cookie / Token。 */
data class RatingCourseTarget(
    val courseKey: String,
    val courseName: String,
    val teacherName: String,
    val semester: String,
    val source: RatingSource = RatingSource.Jwxt,
)

/** 本地草稿：杀进程也不丢，只有点「提交」才会上传。 */
data class RatingDraft(
    val courseKey: String,
    val courseName: String,
    val teacherName: String,
    val semester: String,
    val overall: Int? = null,
    val strictness: Int? = null,
    val attendFreq: Int? = null,
    val attendMethods: Set<String> = emptySet(),
    val workload: Int? = null,
    val grading: Int? = null,
    val gain: Int? = null,
    val recommend: Int? = null,
    val comment: String = "",
    val updatedAt: Long = 0L,
) {
    fun withUpdatedAt(now: Long): RatingDraft = copy(updatedAt = now)

    /** 严格程度和点名频率选了就能提交；其余选填，服务端按已有项自动算分。 */
    val complete: Boolean
        get() = strictness != null && attendFreq != null

    fun toRequestJson(deviceKey: String): JSONObject = JSONObject().apply {
        put("course_key", courseKey)
        put("device_key", deviceKey)
        put("strictness", strictness ?: 0)
        put("attend_freq", attendFreq ?: 0)
        put("attend_methods", JSONArray(attendMethods.toList()))
        workload?.let { put("workload", it) }
        grading?.let { put("grading", it) }
        put("comment", comment)
        put("semester", semester)
    }

    companion object {
        fun empty(target: RatingCourseTarget): RatingDraft = RatingDraft(
            courseKey = target.courseKey,
            courseName = target.courseName,
            teacherName = target.teacherName,
            semester = target.semester,
        )

        fun fromRating(item: RemoteRating): RatingDraft = RatingDraft(
            courseKey = item.courseKey,
            courseName = item.courseName,
            teacherName = item.teacherName,
            semester = item.semester,
            overall = item.overall.takeIf { it in 1..5 },
            strictness = item.strictness.takeIf { it in 1..5 },
            attendFreq = item.attendFreq.takeIf { it in 0..3 },
            attendMethods = item.attendMethods.toSet(),
            workload = item.workload,
            grading = item.grading,
            gain = item.gain,
            recommend = item.recommend,
            comment = item.comment,
            updatedAt = item.updatedAt,
        )
    }
}

/** 本地草稿 JSON 编解码；坏数据返回 null，不让整个评价页崩掉。 */
object RatingDraftCodec {

    fun encode(draft: RatingDraft): JSONObject = JSONObject().apply {
        put("courseKey", draft.courseKey)
        put("courseName", draft.courseName)
        put("teacherName", draft.teacherName)
        put("semester", draft.semester)
        put("overall", draft.overall ?: JSONObject.NULL)
        put("strictness", draft.strictness ?: JSONObject.NULL)
        put("attendFreq", draft.attendFreq ?: JSONObject.NULL)
        put("attendMethods", JSONArray(draft.attendMethods.toList()))
        put("workload", draft.workload ?: JSONObject.NULL)
        put("grading", draft.grading ?: JSONObject.NULL)
        put("gain", draft.gain ?: JSONObject.NULL)
        put("recommend", draft.recommend ?: JSONObject.NULL)
        put("comment", draft.comment)
        put("updatedAt", draft.updatedAt)
    }

    fun decode(raw: String?): RatingDraft? {
        if (raw.isNullOrBlank()) return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val courseKey = json.optString("courseKey")
        if (courseKey.isBlank()) return null
        return RatingDraft(
            courseKey = courseKey,
            courseName = json.optString("courseName"),
            teacherName = json.optString("teacherName"),
            semester = json.optString("semester"),
            overall = json.nullableInt("overall", 1..5),
            strictness = json.nullableInt("strictness", 1..5),
            attendFreq = json.nullableInt("attendFreq", 0..3),
            attendMethods = json.optJSONArray("attendMethods")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optString(index).takeIf { it.isNotBlank() }
                }.toSet()
            }.orEmpty(),
            workload = json.nullableInt("workload", 1..5),
            grading = json.nullableInt("grading", 1..5),
            gain = json.nullableInt("gain", 1..5),
            recommend = json.nullableInt("recommend", 1..5),
            comment = json.optString("comment"),
            updatedAt = json.optLong("updatedAt"),
        )
    }

    private fun JSONObject.nullableInt(key: String, range: IntRange): Int? {
        if (!has(key) || isNull(key)) return null
        return optInt(key).takeIf { it in range }
    }
}

/** 课程汇总；样本不足时服务端把两个分数给成 null。 */
data class RatingSummary(
    val courseKey: String,
    val courseName: String,
    val teacherName: String,
    val n: Int,
    val score: Double?,
    val recommendScore: Double?,
    val overall: Double?,
    val strictness: Double?,
    val grading: Double?,
    val workload: Double?,
    val sampleSufficient: Boolean,
    val averageScore: Double? = null,
    val tags: List<RatingTag> = emptyList(),
    val comments: List<RatingComment> = emptyList(),
    val distribution: List<ScoreBucket> = emptyList(),
) {
    companion object {
        fun fromJson(json: JSONObject): RatingSummary = RatingSummary(
            courseKey = json.optString("course_key"),
            courseName = json.optString("course_name"),
            teacherName = json.optString("teacher_name"),
            n = json.optInt("n"),
            score = json.nullableDouble("score"),
            recommendScore = json.nullableDouble("recommend_score"),
            overall = json.nullableDouble("overall"),
            strictness = json.nullableDouble("strictness"),
            grading = json.nullableDouble("grading"),
            workload = json.nullableDouble("workload"),
            sampleSufficient = json.optBoolean("sample_sufficient", false),
            averageScore = json.nullableDouble("average_score"),
            tags = json.optJSONArray("tags")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { item ->
                        val label = item.optString("label")
                        if (label.isBlank()) null else RatingTag(label, item.optInt("count"))
                    }
                }
            }.orEmpty(),
            comments = json.optJSONArray("comments")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { item ->
                        val text = item.optString("comment")
                        if (text.isBlank()) null else RatingComment(text, item.optLong("created_at"))
                    }
                }
            }.orEmpty(),
            distribution = json.optJSONArray("distribution")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { item ->
                        ScoreBucket(item.optString("label"), item.optInt("count"))
                    }
                }
            }.orEmpty(),
        )
    }
}

/** 评价中心里的一条词条，如「作业多 · 3」。 */
data class RatingTag(val label: String, val count: Int)

/** 匿名留言；不含任何身份字段。 */
data class RatingComment(val comment: String, val createdAt: Long)

/** 分数分布的一档，如「60-80 · 4 人」。 */
data class ScoreBucket(val label: String, val count: Int)

/** 评价中心课程搜索结果。 */
data class CourseSearchItem(
    val courseKey: String,
    val courseName: String,
    val teacherName: String,
    val n: Int,
    val score: Double?,
    val averageScore: Double?,
    val sampleSufficient: Boolean,
) {
    companion object {
        fun fromJson(json: JSONObject): CourseSearchItem? {
            val key = json.optString("course_key")
            if (key.isBlank()) return null
            return CourseSearchItem(
                courseKey = key,
                courseName = json.optString("course_name"),
                teacherName = json.optString("teacher_name"),
                n = json.optInt("n"),
                score = if (json.has("score") && !json.isNull("score")) json.optDouble("score") else null,
                averageScore = if (json.has("average_score") && !json.isNull("average_score")) {
                    json.optDouble("average_score")
                } else {
                    null
                },
                sampleSufficient = json.optBoolean("sample_sufficient", false),
            )
        }
    }
}

/** 服务端返回的一条评价（`/v1/me/rating`、`/v1/me/ratings`、upsert 响应共用）。 */
data class RemoteRating(
    val id: String,
    val courseKey: String,
    val courseName: String,
    val teacherName: String,
    val overall: Int,
    /** 服务端按选项实时折算的推荐分（0–100）；旧响应没有时为 null。 */
    val score: Double? = null,
    val strictness: Int,
    val attendFreq: Int,
    val attendMethods: List<String>,
    val workload: Int?,
    val grading: Int?,
    val gain: Int?,
    val recommend: Int?,
    val comment: String,
    val semester: String,
    val createdAt: Long,
    val updatedAt: Long,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    val editableUntil: Long = 0L,
    val created: Boolean? = null,
) {
    companion object {
        fun fromJson(json: JSONObject): RemoteRating? {
            val id = json.optString("id")
            val courseKey = json.optString("course_key")
            if (id.isBlank() || courseKey.isBlank()) return null
            return RemoteRating(
                id = id,
                courseKey = courseKey,
                courseName = json.optString("course_name"),
                teacherName = json.optString("teacher_name"),
                overall = json.optInt("overall"),
                score = if (json.has("score") && !json.isNull("score")) {
                    json.optDouble("score")
                } else {
                    null
                },
                strictness = json.optInt("strictness"),
                attendFreq = json.optInt("attend_freq"),
                attendMethods = json.optJSONArray("attend_methods")?.let { array ->
                    (0 until array.length()).mapNotNull { index ->
                        array.optString(index).takeIf { it.isNotBlank() }
                    }
                }.orEmpty(),
                workload = json.nullableInt("workload", 1..5),
                grading = json.nullableInt("grading", 1..5),
                gain = json.nullableInt("gain", 1..5),
                recommend = json.nullableInt("recommend", 1..5),
                comment = json.optString("comment"),
                semester = json.optString("semester"),
                createdAt = json.optLong("created_at"),
                updatedAt = json.optLong("updated_at"),
                canEdit = json.optBoolean("can_edit", false),
                canDelete = json.optBoolean("can_delete", false),
                editableUntil = json.optLong("editable_until"),
                created = if (json.has("created")) json.optBoolean("created") else null,
            )
        }

        private fun JSONObject.nullableInt(key: String, range: IntRange): Int? {
            if (!has(key) || isNull(key)) return null
            return optInt(key).takeIf { it in range }
        }
    }
}

/** `/v1/me/ratings` 的整段响应，含当前窗口终点。 */
data class RatingHistory(
    val windowStart: Long,
    val windowEnd: Long,
    val editableUntil: Long,
    val items: List<RemoteRating>,
) {
    companion object {
        fun fromJson(json: JSONObject): RatingHistory = RatingHistory(
            windowStart = json.optLong("window_start"),
            windowEnd = json.optLong("window_end"),
            editableUntil = json.optLong("editable_until"),
            items = json.optJSONArray("items")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let(RemoteRating::fromJson)
                }
            }.orEmpty(),
        )
    }
}

private fun JSONObject.nullableDouble(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key)