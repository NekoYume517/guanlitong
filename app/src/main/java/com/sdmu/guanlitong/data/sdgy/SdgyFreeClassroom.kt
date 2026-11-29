package com.sdmu.guanlitong.data.sdgy

import org.json.JSONArray
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.LocalDate

/** 与官方网页 getList 一致的一次查询；周次与星期来自刷新后的服务端页面。 */
data class SdgyFreeClassroomQuery(
    val date: LocalDate,
    val lessons: Set<Int>,
    val building: String = "",
    val keyword: String = "",
) {
    init {
        require(lessons.isNotEmpty() && lessons.all { it > 0 }) { "至少选择一个有效节次" }
        require(building.length <= 500 && keyword.length <= 200) { "筛选条件过长" }
    }
}

data class SdgyFreeClassroomPage(
    val rooms: List<String>,
    val page: Int,
    val hasMore: Boolean,
    val context: SdgyFreeClassroomContext,
)

data class SdgyClassroomCourse(
    val day: Int,
    val start: Int,
    val end: Int,
    val name: String,
    val teacher: String,
    val room: String,
)

data class SdgyClassroomSchedule(
    val classroom: String,
    val weekNum: Int,
    val selectedDate: LocalDate,
    val firstDayOfWeek: Int,
    val dates: List<LocalDate>,
    val courses: List<SdgyClassroomCourse>,
    val sections: Map<Int, String>,
)

/** 查询使用换票后的网页会话；部分账号的身份隐藏字段为空，不影响 getList。 */
data class SdgyFreeClassroomContext(
    val userId: String,
    val userType: String,
    val sessionKey: String,
    val schoolCode: String,
    val selectedDate: LocalDate,
    val termStart: LocalDate,
    val termEnd: LocalDate,
    val weekNum: Int,
    val dayOfWeek: Int,
    val firstDayOfWeek: Int,
    val lessons: Set<Int>,
    val maxLesson: Int,
    val campusValue: String,
    val smallTerm: String,
    val academicYear: String,
    val term: String,
    val building: String,
    val buildings: List<String>,
    val campusNames: List<String> = emptyList(),
)

object SdgyFreeClassroomCodec {
    private val input = Regex("(?is)<input\\b[^>]*>")
    private val attribute = Regex("""(?is)([:\w-]+)\s*=\s*(["'])(.*?)\2""")

    fun parseContext(html: String): SdgyFreeClassroomContext {
        val fields = linkedMapOf<String, String>()
        input.findAll(html).forEach { tag ->
            val attributes = attribute.findAll(tag.value).associate { it.groupValues[1].lowercase() to decode(it.groupValues[3]) }
            val id = attributes["id"] ?: return@forEach
            fields[id] = attributes["value"].orEmpty()
        }
        // thirdAuth 已将身份关联到网页 Cookie 会话；真实页面可能不渲染身份字段。
        val required = listOf("selectedDate",
            "startingDate", "endingDate", "weekNum", "dayOfWeek", "maxLesson", "lessons")
        if (required.any { fields[it].isNullOrBlank() }) throw SdgyException("空闲教室页面参数不完整", "bad_page")
        val maxLesson = fields.int("maxLesson", 0)
        if (maxLesson !in 1..100) throw SdgyException("空闲教室节次配置异常", "bad_page")
        return SdgyFreeClassroomContext(
            userId = fields["userID"].orEmpty(), userType = fields["userType"].orEmpty(),
            sessionKey = fields["c_session_key"].orEmpty(), schoolCode = fields["schoolCode"].orEmpty(),
            selectedDate = fields.date("selectedDate"), termStart = fields.date("startingDate"),
            termEnd = fields.date("endingDate"), weekNum = fields.int("weekNum", 1),
            dayOfWeek = fields.int("dayOfWeek", 0), firstDayOfWeek = fields.int("firstDayOfWeek", 0),
            lessons = parseLessons(fields["lessons"], maxLesson),
            maxLesson = maxLesson, campusValue = fields["campusValue"].orEmpty(),
            smallTerm = fields["smallTerm"].orEmpty(), building = fields["building"].orEmpty(),
            academicYear = fields["academicYear"].orEmpty(), term = fields["term"].orEmpty(),
            buildings = parseStringArray(fields["buildingList"]),
            campusNames = parseStringArray(fields["campusList"]),
        )
    }

    /** 官方当前校区为空，只有接口确实给出楼宇时才启用楼宇筛选。 */
    fun parseBuildings(raw: String): List<String> {
        val root = runCatching { JSONObject(raw) }.getOrElse {
            throw SdgyException("教学楼响应不是有效 JSON", "bad_response")
        }
        ensureSuccess(root)
        val array = root.optJSONArray("data") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optString(index).trim().takeIf { it.isNotEmpty() }
        }.distinct()
    }

    fun parseRooms(raw: String): List<String> {
        val root = runCatching { JSONObject(raw) }.getOrElse {
            throw SdgyException("空闲教室响应不是有效 JSON", "bad_response")
        }
        ensureSuccess(root)
        val array = root.optJSONArray("result") ?: throw SdgyException("空闲教室响应缺少结果", "bad_response")
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            item.optString("SKDD").trim().takeIf { it.isNotEmpty() }
        }.distinct()
    }

    /** 分页看原始行数，去重不能提前截断官方结果。 */
    fun hasMoreRooms(rawCount: Int, pageSize: Int): Boolean = rawCount >= pageSize

    fun scheduleQuery(context: SdgyFreeClassroomContext, classroom: String, token: String): Map<String, String> {
        require(classroom.isNotBlank()) { "教室不能为空" }
        val start = weekStart(context.selectedDate, context.firstDayOfWeek)
        return linkedMapOf(
            "userID" to context.userId, "userType" to context.userType,
            "c_session_key" to context.sessionKey, "schoolCode" to context.schoolCode,
            "academicYear" to context.academicYear, "term" to context.term,
            "selectedDate" to context.selectedDate.toString(), "weekNum" to context.weekNum.toString(),
            "firstDateOfWeek" to start.toString(), "firstDateMonth" to start.monthValue.toString(),
            "firstDayOfWeek" to context.firstDayOfWeek.toString(), "classroom" to classroom,
            "smallTerm" to context.smallTerm, "t" to sha1(token),
        )
    }

    fun parseSchedule(html: String, context: SdgyFreeClassroomContext, classroom: String): SdgyClassroomSchedule {
        val json = elementText(html, "classroomSchedulesJson")
        val root = runCatching { JSONObject(json) }.getOrElse {
            throw SdgyException("教室课表没读出来", "bad_response")
        }
        val courses = (1..7).flatMap { day ->
            val items = root.optJSONArray("xq$day") ?: JSONArray()
            (0 until items.length()).mapNotNull { index ->
                val item = items.optJSONObject(index) ?: return@mapNotNull null
                val start = item.optInt("ksjc")
                val end = item.optInt("jsjc", start)
                val name = item.optString("KCMC").trim()
                if (start <= 0 || end < start || name.isBlank()) return@mapNotNull null
                SdgyClassroomCourse(day, start, end, name, item.optString("SKLS").trim(),
                    item.optString("SKDD").trim().ifBlank { classroom })
            }
        }
        val times = runCatching { JSONArray(elementText(html, "classtimeListJson")) }.getOrNull()
        val sections = buildMap {
            if (times != null) for (index in 0 until times.length()) {
                val item = times.optJSONObject(index) ?: continue
                val number = item.optInt("DJJ")
                if (number > 0) put(number, item.optString("SKSJ").trim())
            }
        }
        return SdgyClassroomSchedule(classroom, context.weekNum, context.selectedDate,
            context.firstDayOfWeek, (0..6).map { weekStart(context.selectedDate, context.firstDayOfWeek).plusDays(it.toLong()) },
            courses, sections)
    }

    private fun weekStart(date: LocalDate, firstDay: Int): LocalDate =
        date.minusDays(((date.dayOfWeek.value - firstDay + 7) % 7).toLong())

    private fun elementText(html: String, id: String): String {
        val start = Regex("""(?is)<div\b[^>]*\bid\s*=\s*["']${Regex.escape(id)}["'][^>]*>""").find(html)
            ?: throw SdgyException("教室课表没读出来", "bad_page")
        val end = html.indexOf("</div>", start.range.last + 1)
        if (end < 0) throw SdgyException("教室课表没读出来", "bad_page")
        return decode(html.substring(start.range.last + 1, end).trim())
    }

    /** 与 index.js 一致，仅读取已刷新页面的服务端字段；不自行猜测当前日期或周次。 */
    fun requestForm(
        context: SdgyFreeClassroomContext,
        query: SdgyFreeClassroomQuery,
        page: Int,
        pageSize: Int = 10,
    ): Map<String, String> {
        require(page >= 1) { "页码从 1 开始" }
        require(query.date in context.termStart..context.termEnd) { "请选择本学期内的日期" }
        val lessons = query.lessons.filter { it <= context.maxLesson }.toSortedSet()
        require(lessons.isNotEmpty()) { "至少选择一个有效节次" }
        return linkedMapOf(
            "userID" to context.userId, "userType" to context.userType,
            "c_session_key" to context.sessionKey, "weekNum" to context.weekNum.toString(),
            "dayOfWeek" to context.dayOfWeek.toString(),
            "lessons" to lessons.joinToString(","), "campusValue" to context.campusValue,
            "smallTerm" to context.smallTerm, "pageNum" to page.toString(),
            "pageSize" to pageSize.toString(), "keyword" to query.keyword.trim(),
            "building" to query.building,
        )
    }

    fun filterQuery(context: SdgyFreeClassroomContext, token: String): Map<String, String> = linkedMapOf(
        "userID" to context.userId, "userType" to context.userType,
        "c_session_key" to context.sessionKey, "schoolCode" to context.schoolCode,
        "firstDayOfWeek" to context.firstDayOfWeek.toString(),
        "startingDate" to context.termStart.toString(), "endingDate" to context.termEnd.toString(),
        "maxLesson" to context.maxLesson.toString(), "lessons" to context.lessons.joinToString(","),
        "campusValue" to context.campusValue, "selectedDate" to context.selectedDate.toString(),
        "selectBuilding" to context.building, "t" to sha1(token),
    )

    fun backIndexQuery(context: SdgyFreeClassroomContext, date: LocalDate, lessons: Set<Int>,
                       building: String, token: String): Map<String, String> = linkedMapOf(
        "userID" to context.userId, "userType" to context.userType,
        "c_session_key" to context.sessionKey, "schoolCode" to context.schoolCode,
        "selectedDate" to date.toString(), "value" to context.campusValue,
        "t" to sha1(token), "lessons" to lessons.toSortedSet().joinToString(","), "building" to building,
    )

    fun parseLessons(raw: String?, maxLesson: Int): Set<Int> = raw.orEmpty().split(',')
        .mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..maxLesson }.toSortedSet()

    private fun ensureSuccess(root: JSONObject) {
        val code = root.optString("code")
        if (code != "0" && code != "200") {
            if (code in setOf("1000", "1003", "1006", "0006")) throw SdgyException("山管会话已过期", code)
            throw SdgyException(root.optString("msg").ifBlank { "查询失败，请稍后重试" })
        }
    }

    private fun parseStringArray(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            when (val item = array.opt(index)) {
                is String -> item.trim()
                is JSONObject -> listOf("name", "XQMC", "JASMC", "value", "id")
                    .firstNotNullOfOrNull { item.optString(it).trim().takeIf(String::isNotEmpty) }
                else -> null
            }?.takeIf { it.isNotEmpty() }
        }.distinct()
    }

    private fun Map<String, String>.required(key: String) = this[key]!!
    private fun Map<String, String>.int(key: String, fallback: Int) = this[key]?.toIntOrNull() ?: fallback
    private fun Map<String, String>.date(key: String) = try {
        LocalDate.parse(this[key])
    } catch (e: Exception) { throw SdgyException("空闲教室日期格式异常", "bad_page") }
    private fun decode(value: String): String = value.replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    private fun sha1(value: String): String = MessageDigest.getInstance("SHA-1")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

private const val FREE_CLASSROOM_ROOT = "/ydxy_commonmodule/html/freeclassroom/"
private const val FREE_CLASSROOM_PAGE_SIZE = 10

/** 会话内的一次网页响应；token 是这次响应之后 CookieJar 里的最新值。 */
internal data class SdgyFreeClassroomResponse(val body: String, val url: String, val token: String)

/** 一次网页换票的传输层；抽成接口只为让 JVM 测试验证同一次换票内的请求顺序。 */
internal interface SdgyFreeClassroomTransport {
    fun page(url: String, form: Map<String, String> = emptyMap()): SdgyFreeClassroomResponse

    fun request(
        url: String,
        form: Map<String, String> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
        method: String = "GET",
    ): SdgyFreeClassroomResponse
}

/**
 * 空闲教室的一次网页会话。
 *
 * 一次操作只换一次票：入口页、backIndex 刷新、查询和教室课表都走同一个 CookieJar，
 * 每次请求用的都是最新一次响应带回的 token 与页面上下文，
 * 不会出现新 Cookie 配旧页面参数，或页面刷新后仍拿入口 token 发请求。
 */
class SdgyFreeClassroomSession internal constructor(
    private val transport: SdgyFreeClassroomTransport,
    private val entryUrl: String,
) {
    private var entry: SdgyFreeClassroomResponse? = null

    private fun open(): SdgyFreeClassroomResponse =
        entry ?: transport.page(entryUrl).also { entry = it }

    fun context(): SdgyFreeClassroomContext = SdgyFreeClassroomCodec.parseContext(open().body)

    fun query(query: SdgyFreeClassroomQuery, page: Int): SdgyFreeClassroomPage {
        val html = open()
        val initial = SdgyFreeClassroomCodec.parseContext(html.body)
        // 日期、节次或楼宇变化时走 backIndex；服务器据此刷新 weekNum 与 dayOfWeek。
        val refreshed = if (initial.selectedDate == query.date &&
            initial.lessons == query.lessons && initial.building == query.building) {
            null
        } else {
            transport.page(
                resolve(html.url, FREE_CLASSROOM_ROOT + "backIndex"),
                SdgyFreeClassroomCodec.backIndexQuery(initial, query.date, query.lessons, query.building, html.token),
            )
        }
        val latest = refreshed ?: html
        val current = refreshed?.let { SdgyFreeClassroomCodec.parseContext(it.body) } ?: initial
        val raw = transport.request(
            resolve(latest.url, FREE_CLASSROOM_ROOT + "getList"),
            SdgyFreeClassroomCodec.requestForm(current, query, page, FREE_CLASSROOM_PAGE_SIZE),
            headers = mapOf("t" to latest.token), method = "POST",
        ).body
        val rooms = SdgyFreeClassroomCodec.parseRooms(raw)
        val rawCount = JSONObject(raw).optJSONArray("result")?.length() ?: rooms.size
        return SdgyFreeClassroomPage(
            rooms, page, SdgyFreeClassroomCodec.hasMoreRooms(rawCount, FREE_CLASSROOM_PAGE_SIZE), current,
        )
    }

    fun schedule(context: SdgyFreeClassroomContext, classroom: String): SdgyClassroomSchedule {
        val html = open()
        val initial = SdgyFreeClassroomCodec.parseContext(html.body)
        // 与 query 用同一套判断：日期、周次、节次和楼宇都一致才复用入口页的上下文，
        // 否则先用入口 token 走 backIndex，再用刷新后的 context 与 token 请求课表。
        val unchanged = initial.selectedDate == context.selectedDate &&
            initial.weekNum == context.weekNum &&
            initial.lessons == context.lessons &&
            initial.building == context.building
        val refreshed = if (unchanged) {
            null
        } else {
            transport.page(
                resolve(html.url, FREE_CLASSROOM_ROOT + "backIndex"),
                SdgyFreeClassroomCodec.backIndexQuery(
                    initial, context.selectedDate, context.lessons, context.building, html.token,
                ),
            )
        }
        val latest = refreshed ?: html
        val current = refreshed?.let { SdgyFreeClassroomCodec.parseContext(it.body) } ?: initial
        val detail = transport.page(
            resolve(latest.url, FREE_CLASSROOM_ROOT + "showClassroomSchedules"),
            SdgyFreeClassroomCodec.scheduleQuery(current, classroom, latest.token),
        )
        return SdgyFreeClassroomCodec.parseSchedule(detail.body, current, classroom)
    }

    fun buildings(campus: String): List<String> {
        if (campus.isBlank()) return emptyList()
        val html = open()
        val raw = transport.request(
            resolve(html.url, FREE_CLASSROOM_ROOT + "getBuildingList"),
            mapOf("campus" to campus),
            headers = mapOf("t" to html.token), method = "POST",
        ).body
        return SdgyFreeClassroomCodec.parseBuildings(raw)
    }
}

/** 沿用山管真实换票：一个会话一个 CookieJar，进入页面时只换一次票。 */
object SdgyFreeClassroomApi {
    fun open(client: SdgyClient): SdgyFreeClassroomSession =
        SdgyFreeClassroomSession(HttpTransport(client), client.springboardUrl("common_freeclassroom"))
}

private class HttpTransport(client: SdgyClient) : SdgyFreeClassroomTransport {
    private val auth = client.webAuth()
    private val http = okhttp3.OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(false)
        .cookieJar(object : okhttp3.CookieJar {
            private val cookies = mutableListOf<okhttp3.Cookie>()
            override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<okhttp3.Cookie>) {
                this.cookies.removeAll { old ->
                    cookies.any { it.name == old.name && it.domain == old.domain && it.path == old.path }
                }
                this.cookies.addAll(cookies)
                cookies.firstOrNull { it.name == "ydxy_token" }?.value?.let { token = it }
            }
            override fun loadForRequest(url: okhttp3.HttpUrl): List<okhttp3.Cookie> {
                cookies.removeAll { it.expiresAt < System.currentTimeMillis() }
                return cookies.filter { it.matches(url) }
            }
        }).build()
    private var token = ""

    override fun page(url: String, form: Map<String, String>): SdgyFreeClassroomResponse =
        request(url, form, auth.headers.filterKeys { !it.equals("Content-Type", true) })

    override fun request(url: String, form: Map<String, String>,
                         headers: Map<String, String>, method: String): SdgyFreeClassroomResponse {
        var current = url
        repeat(6) {
            val query = if (method == "GET" && form.isNotEmpty()) "?" + encode(form) else ""
            val target = URL(current + query)
            val trustedHost = target.protocol == "http" &&
                target.host in setOf("222.206.86.42", "mcp.sdmu.edu.cn")
            val requestBuilder = okhttp3.Request.Builder().url(current + query)
                .header("User-Agent", "SDGY/3.2.0").header("Accept", "*/*")
            if (trustedHost) {
                headers.filterKeys { !it.equals("Content-Type", true) }
                    .forEach { (key, value) -> requestBuilder.header(key, value) }
            }
            if (method == "POST") {
                requestBuilder.post(
                    encode(form).toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType()),
                )
            } else requestBuilder.get()
            http.newCall(requestBuilder.build()).execute().use { response ->
                if (response.isRedirect) {
                    val location = response.header("Location") ?: throw IOException("空闲教室重定向缺少目标地址")
                    current = URL(target, location).toString()
                    return@repeat
                }
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IOException("空闲教室服务暂时不可用（HTTP ${response.code}）")
                if (token.isBlank()) throw SdgyException("网页会话校验信息缺失，请重试", "web_auth")
                return SdgyFreeClassroomResponse(body, response.request.url.toString(), token)
            }
        }
        throw IOException("空闲教室重定向次数过多，请稍后重试")
    }
}

private fun resolve(base: String, path: String): String = URL(URL(base), path).toString()
private fun encode(form: Map<String, String>) = form.entries.joinToString("&") {
    URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
}
