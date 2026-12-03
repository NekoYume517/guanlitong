package com.sdmu.guanlitong.data.zhs

import kotlinx.coroutines.delay

/** 上报能力，单测用假实现。 */
internal interface ZhsMeetGateway {
    suspend fun videos(liveId: Long): List<ZhsMeetVideo>

    suspend fun report(liveId: Long, minute: Int, videoId: Long): Boolean
}

/**
 * 见面课刷时长。
 *
 * 服务端只认「第 N 分钟看过」的标记且幂等，所以这里按视频顺序把所有分钟打完：
 * 每个视频用自己的 videoId，视频内从第 1 分钟报到 `ceil(时长/60)`，全局分钟用累计值。
 * 速度由 [ZhsMeetSpeed.gapMs] 决定。已上报过的分钟从 [ZhsMeetItem.reportedMinutes]
 * 之后继续，中途停下再点也能接上。
 *
 * 服务端按连续分钟计分，所以某分钟重试 [retry] 次仍失败时直接停止本轮，
 * 不再继续报后面的分钟（报了也不生效），由用户稍后从断点续刷。
 */
internal class ZhsMeetBrush(
    private val gateway: ZhsMeetGateway,
    private val gapMs: Long = ZhsMeetSpeed.Default.gapMs,
    private val retry: Int = 2,
) {

    suspend fun run(
        item: ZhsMeetItem,
        onProgress: (ZhsMeetBrushProgress) -> Unit = {},
    ): ZhsMeetBrushResult {
        val videos = gateway.videos(item.liveId).filter { it.durationSec > 0 }
            .ifEmpty {
                // 清单临时拿不到时仍按条目自身信息兜底。
                if (item.durationSec > 0 && item.videoId > 0) {
                    listOf(ZhsMeetVideo(item.videoId, item.title, item.durationSec))
                } else {
                    emptyList()
                }
            }
        val total = videos.sumOf { (it.durationSec + 59) / 60 }
        if (total <= 0) {
            val message = "拿不到回放时长，先确认这场课能不能回放"
            onProgress(
                ZhsMeetBrushProgress(
                    title = item.title,
                    totalMinutes = 0,
                    doneMinutes = 0,
                    message = message,
                    finished = true,
                    failed = 1,
                ),
            )
            return ZhsMeetBrushResult(0, 0, 1, message, false)
        }

        var done = item.reportedMinutes.coerceIn(0, total)
        onProgress(
            ZhsMeetBrushProgress(item.title, total, done, "共 $total 分钟，从第 ${done + 1} 分钟开始"),
        )

        var offset = 0
        for (video in videos) {
            val minutes = (video.durationSec + 59) / 60
            for (local in 1..minutes) {
                val minute = offset + local
                if (minute <= done) continue

                var ok = false
                var attempt = 0
                var failure: ZhsException? = null
                while (attempt <= retry && !ok) {
                    ok = try {
                        gateway.report(item.liveId, minute, video.id)
                    } catch (e: ZhsException) {
                        // 登录失效必须让上层弹出重新登录，不能当成「这一分钟失败」。
                        if (e.kind == ZhsErrorKind.EXPIRED) throw e
                        failure = e
                        false
                    } catch (e: Throwable) {
                        false
                    }
                    if (!ok && attempt < retry) delay(600)
                    attempt++
                }

                if (!ok) {
                    // 把数据层给的明确原因（如「拿不到用户 id」）带进文案，
                    // 否则用户只看到「第 N 分钟上报失败」无从排查。
                    val reason = failure?.message
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "：$it" }
                        .orEmpty()
                    val message = "第 $minute 分钟上报失败$reason，已停止（已完成 $done / $total 分钟）"
                    onProgress(
                        ZhsMeetBrushProgress(
                            title = item.title,
                            totalMinutes = total,
                            doneMinutes = done,
                            message = message,
                            finished = true,
                            failed = 1,
                        ),
                    )
                    return ZhsMeetBrushResult(
                        doneMinutes = done,
                        totalMinutes = total,
                        failed = 1,
                        message = message,
                        success = false,
                    )
                }

                done = minute
                if (done % 5 == 0 || done == total) {
                    onProgress(
                        ZhsMeetBrushProgress(
                            title = item.title,
                            totalMinutes = total,
                            doneMinutes = done,
                            message = "已报 $done / $total 分钟",
                        ),
                    )
                }
                delay(gapMs)
            }
            offset += minutes
        }

        val success = done >= total
        onProgress(
            ZhsMeetBrushProgress(
                title = item.title,
                totalMinutes = total,
                doneMinutes = done,
                message = if (success) "全部 $total 分钟已上报" else "上报 $done / $total 分钟",
                finished = true,
            ),
        )
        return ZhsMeetBrushResult(
            doneMinutes = done,
            totalMinutes = total,
            failed = 0,
            message = if (success) "已刷完 $total 分钟" else "还剩 ${total - done} 分钟没报上",
            success = success,
        )
    }
}
