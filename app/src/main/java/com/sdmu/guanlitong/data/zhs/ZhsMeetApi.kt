package com.sdmu.guanlitong.data.zhs

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 见面课（回放）的时长上报。
 *
 * 玩法与章节视频完全不同：服务端不看播放进度，只认**每分钟一条「第 N 分钟看过」的标记**：
 *
 * ```
 * GET appcomm-live-api.zhihuishu.com/app-commserv-live/gateway/t/v1
 *     /pc/live/setWatchHistorySecret?paramSecret=<加密串>&jsonpCallBack=jsonpCallBack
 * ```
 *
 * `paramSecret` 的明文是 `recruitId;liveCourseId;userId;relativeTime;watchType;curVideoId`，
 * 用页面里的 D24444 编码：逐字符与 `zhihuishu` 循环异或，再取每个字节的 hex。
 * 所以「倍速」只取决于两次上报之间的间隔，跟视频播放毫不相干。
 */
internal object ZhsMeetCodec {

    private const val KEY = "zhihuishu"

    /** D24444.X：异或 + hex（每字节取后 4 位，与页面一致）。 */
    fun secret(values: List<Any?>): String = buildString {
        val plain = values.joinToString(";") { it?.toString().orEmpty() }
        plain.forEachIndexed { index, ch ->
            val x = ch.code xor KEY[index % KEY.length].code
            val hex = x.toString(16).padStart(2, '0')
            append(hex.takeLast(4))
        }
    }

    /**
     * 从回放链接里解析课程与场次。
     *
     * 支持 `https://lc.zhihuishu.com/live/vod_room.html?liveId=1&courseId=2&recruitId=3`，
     * 也支持只贴 liveId。
     */
    fun parseVodUrl(
        text: String,
        defaultCourseId: Long,
        defaultRecruitId: Long,
    ): ZhsMeetItem? {
        val trim = text.trim()
        if (trim.isEmpty()) return null
        val liveId = queryLong(trim, "liveId") ?: trim.toLongOrNull() ?: return null
        if (liveId <= 0) return null
        val courseId = queryLong(trim, "courseId") ?: defaultCourseId
        val recruitId = queryLong(trim, "recruitId") ?: defaultRecruitId
        return ZhsMeetItem(
            liveId = liveId,
            courseId = courseId,
            recruitId = recruitId,
            title = "见面课 $liveId",
            status = 1,
        )
    }

    internal fun queryLong(url: String, key: String): Long? {
        val marker = "$key="
        val start = url.indexOf(marker)
        if (start < 0) return null
        val rest = url.substring(start + marker.length)
        val value = rest.substringBefore('&').substringBefore('#')
        return value.toLongOrNull()
    }
}

/** 见面课接口。目前用到两个：视频清单（拿时长）与分钟上报。 */
internal class ZhsMeetClient(
    private val session: ZhsSession,
    private val course: ZhsCourse,
) : ZhsMeetGateway {

    /**
     * 本课程的见面课列表。
     *
     * 接口本身要先拿到 stuonline 的会话 Cookie，直接打 JSON 会返回 `maps: null`，
     * 所以先访问一次列表页再请求；两个请求都在同一个 [ZhsHttp] 里，Cookie 才会带上。
     */
    suspend fun list(): List<ZhsMeetItem> = withContext(Dispatchers.IO) {
        val http = ZhsHttp(session.cookies.toMutableMap())
        val listPage = http.get(
            "https://stuonline.zhihuishu.com/stuonline/teachMeeting/stuListV2" +
                "?recruitId=${course.recruitId}",
        )
        ZhsLearnApi.checkAuth(listPage)
        val response = http.postForm(
            "https://stuonline.zhihuishu.com/stuonline/json/teachMeeting/listTeachMeetingStu?examV2=ss",
            linkedMapOf(
                "recruitId" to course.recruitId.toString(),
                "page.pageNo" to "0",
                "page.pageSize" to "20",
            ),
            headers = mapOf(
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "application/json, text/javascript, */*; q=0.01",
                "Referer" to "https://stuonline.zhihuishu.com/stuonline/teachMeeting/stuListV2" +
                    "?recruitId=${course.recruitId}",
            ),
        )
        ZhsLearnApi.checkAuth(response)
        val body = response.body
        val maps = runCatching { JSONObject(body).optJSONArray("maps") }.getOrNull()
            ?: return@withContext emptyList()
        buildList {
            for (i in 0 until maps.length()) {
                val item = maps.optJSONObject(i) ?: continue
                add(
                    ZhsMeetItem(
                        liveId = item.optLong("liveCourseId"),
                        courseId = item.optLong("courseId", course.courseId),
                        recruitId = item.optLong("recruitId", course.recruitId),
                        title = item.optString("taskName").ifBlank { "见面课" },
                        startTime = item.optLong("startTime"),
                        endTime = item.optLong("endTime"),
                        status = item.optInt("taskStatus"),
                        videoId = item.optString("videoId").toLongOrNull() ?: 0,
                        taskType = item.optInt("taskType", 1),
                        progressScore = item.optDouble("progressScore", 0.0),
                        totalScore = item.optDouble("totalScore", 0.0),
                        examScore = item.optDouble("examScore", 0.0),
                    ),
                )
            }
        }
    }

    /** 回放视频清单：时长 + 上报要用的 videoId。 */
    override suspend fun videos(liveId: Long): List<ZhsMeetVideo> = withContext(Dispatchers.IO) {
        val http = ZhsHttp(session.cookies.toMutableMap())
        val cb = "zhsMeetCb"
        val url = "https://im.zhihuishu.com/livehome/getVideosByLiveId" +
            "?s=${System.currentTimeMillis()}&jsonpCallBack=$cb&liveId=$liveId"
        val response = http.get(url, headers = mapOf("Referer" to "https://lc.zhihuishu.com/"))
        ZhsLearnApi.checkAuth(response)
        val body = response.body
        val json = body.substringAfter('(', "").substringBeforeLast(')')
        if (json.isBlank()) return@withContext emptyList()
        runCatching { JSONArray(json) }.getOrNull()?.let { array ->
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optLong("id")
                    if (id <= 0) continue
                    add(
                        ZhsMeetVideo(
                            id = id,
                            name = item.optString("name"),
                            durationSec = item.optInt("duration"),
                        ),
                    )
                }
            }
        }.orEmpty()
    }

    /** 上报「第 [minute] 分钟看过」。服务端幂等，重复报同一分钟也返回成功。 */
    override suspend fun report(liveId: Long, minute: Int, videoId: Long): Boolean =
        withContext(Dispatchers.IO) {
            val uid = userId()
            if (uid.isBlank()) {
                // 没有数字 userId 就拼不出 paramSecret，直接给出明确原因，别伪装成「这一分钟失败」。
                Log.w(TAG, "report skipped: missing userId")
                throw ZhsException("拿不到用户 id，无法上报观看记录", ZhsErrorKind.SERVER)
            }
            val param = ZhsMeetCodec.secret(
                listOf(course.recruitId, liveId, uid, minute, "2", videoId),
            )
            val url = "https://appcomm-live-api.zhihuishu.com/app-commserv-live/gateway/t/v1" +
                "/pc/live/setWatchHistorySecret?paramSecret=" + ZhsHttp.urlEncode(param) +
                "&jsonpCallBack=jsonpCallBack"
            val response = ZhsHttp(session.cookies.toMutableMap()).get(
                url,
                headers = mapOf(
                    "Accept" to "application/json, text/javascript, */*; q=0.01",
                    "Referer" to "https://lc.zhihuishu.com/",
                    "X-Requested-With" to "XMLHttpRequest",
                ),
            )
            ZhsLearnApi.checkAuth(response)
            val body = response.body
            val ok = body.contains("\"success\":true") || body.contains("\"rt\":true")
            if (!ok) {
                // 只记诊断特征：HTTP 状态、body 长度、是否出现关键字段。
                // 不记录 Cookie、完整 URL、paramSecret 或用户 id。
                Log.w(
                    TAG,
                    "report rejected: http=${response.code} bytes=${body.length}" +
                        " hasSuccess=${body.contains("success")}" +
                        " hasRt=${body.contains("\"rt\"")}" +
                        " hasError=${body.contains("error", ignoreCase = true)}",
                )
            }
            ok
        }

    /** 上报需要数字 userId，会话里没有，向用户中心要一次并缓存。 */
    suspend fun userId(): String = withContext(Dispatchers.IO) {
        cachedUserId?.let { return@withContext it }
        val response = ZhsHttp(session.cookies.toMutableMap()).get(
            "https://appcomm-user.zhihuishu.com/app-commserv-user/userInfo/getUserInfoAndAuthInfo",
            headers = mapOf("Referer" to "https://onlineweb.zhihuishu.com/"),
        )
        ZhsLearnApi.checkAuth(response)
        val body = response.body
        val id = Regex("\"userId\"\\s*:\\s*\"?(\\d+)").find(body)?.groupValues?.get(1).orEmpty()
        if (id.isNotBlank()) cachedUserId = id
        id
    }

    private var cachedUserId: String? = null

    private companion object {
        const val TAG = "ZhsMeetClient"
    }
}
