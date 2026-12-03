package com.sdmu.guanlitong.data.zhs

/** 回放里的单个视频片段。 */
data class ZhsMeetVideo(
    val id: Long,
    val name: String,
    val durationSec: Int,
)

/** 见面课（回放）条目。liveId 就是 liveCourseId。 */
data class ZhsMeetItem(
    val liveId: Long,
    val courseId: Long,
    val recruitId: Long,
    val title: String,
    /** 开播时间（毫秒）；回放可能为空。 */
    val startTime: Long = 0L,
    val endTime: Long = 0L,
    /** 1=已结束/回放可看，3=未开始。 */
    val status: Int = 0,
    /** 回放总时长（秒）；拉取视频清单后填。 */
    val durationSec: Int = 0,
    /** 视频清单里的第一个视频 id，上报时要带；空 = 没有回放。 */
    val videoId: Long = 0,
    /** 1 = 直播互动课，2 = 校内讨论（无回放）。 */
    val taskType: Int = 1,
    /** 进度分 / 测验分（服务端给，展示用）。 */
    val progressScore: Double = 0.0,
    val totalScore: Double = 0.0,
    val examScore: Double = 0.0,
    /** 已上报过的分钟数（本地记录，用于续刷）。 */
    val reportedMinutes: Int = 0,
) {
    val totalMinutes: Int get() = if (durationSec <= 0) 0 else (durationSec + 59) / 60
    /** 只有直播互动课且带 videoId 的才有回放，校内讨论刷不了。 */
    val playable: Boolean get() = taskType == 1 && videoId > 0
    val percent: Int
        get() = if (totalMinutes <= 0) 0 else (reportedMinutes * 100 / totalMinutes).coerceIn(0, 100)
}

/**
 * 上报速度。见面课是「每分钟打一个标记」，与真实播放无关，
 * 所以这里的间隔就是唯一的速度旋钮：越小越快，也越容易撞风控。
 */
enum class ZhsMeetSpeed(val label: String, val detail: String, val gapMs: Long) {
    FAST("0.3 秒/条", "最快，风险略高", 300L),
    NORMAL("0.5 秒/条", "推荐", 500L),
    SAFE("1 秒/条", "保守", 1_000L),
    SLOW("2 秒/条", "最稳，适合长课", 2_000L),
    ;

    /** n 分钟按这个速度要多久（秒）。 */
    fun estimateSeconds(minutes: Int): Int = ((minutes.coerceAtLeast(0) * gapMs) / 1000).toInt()

    companion object {
        val Default = NORMAL
    }
}

/** 刷计时进度。 */
data class ZhsMeetBrushProgress(
    val title: String,
    val totalMinutes: Int,
    val doneMinutes: Int,
    val message: String,
    val finished: Boolean = false,
    val failed: Int = 0,
) {
    val fraction: Float
        get() = if (totalMinutes <= 0) 0f else (doneMinutes.toFloat() / totalMinutes).coerceIn(0f, 1f)
}

data class ZhsMeetBrushResult(
    val doneMinutes: Int,
    val totalMinutes: Int,
    val failed: Int,
    val message: String,
    val success: Boolean,
)
