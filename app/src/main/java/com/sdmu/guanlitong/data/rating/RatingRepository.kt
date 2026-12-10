package com.sdmu.guanlitong.data.rating

import android.content.Context
import com.sdmu.guanlitong.BuildConfig
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.CookieUtils
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.SettingsStore
import com.sdmu.guanlitong.data.jwxt.GrabApiClient
import com.sdmu.guanlitong.data.jwxt.JwxtClient
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.sdgy.SdgySessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 匿名课程评价的客户端门面。
 *
 * - 懒绑定：第一次打开评价或提交时，用现有教务 Cookie / 山管会话换取 token；
 * - token 加密缓存，身份变化立即失效；401 自动重绑一次；
 * - 草稿按身份 + 课程 + 学期存在本机，只有提交才上传；
 * - 服务地址来自 `BuildConfig.RATING_API_BASE`，为空时所有调用明确提示未配置。
 */
class RatingRepository(context: Context) {

    private val appContext = context.applicationContext
    private val api = RatingApi(BuildConfig.RATING_API_BASE)
    private val deviceKeys = DeviceKeyStore()
    private val tokenStore = RatingTokenStore(appContext)
    private val drafts = RatingDraftStore(appContext)
    private val accounts = AccountStore(appContext)
    private val settings = SettingsStore(appContext)

    val configured: Boolean get() = api.configured

    // ── 身份 ────────────────────────────────────────────────

    /** 当前可用于绑定评价的身份；没有登录态时返回 null。 */
    fun identityKey(): String? = candidates().firstOrNull()?.identityKey

    fun loggedIn(): Boolean = identityKey() != null

    // ── 读 ──────────────────────────────────────────────────

    suspend fun summary(target: RatingCourseTarget): RatingSummary {
        requireConfigured()
        return try {
            api.summary(target.courseKey)
        } catch (e: RatingApiException) {
            val fallback = fallbackKey(target)
            if (e.status == 404 && fallback != target.courseKey) api.summary(fallback) else throw e
        }
    }

    /** 当前课程我的评价；没有返回 null，网络失败照常抛出。 */
    suspend fun myRating(target: RatingCourseTarget): RemoteRating? = authed { token, _ ->
        val found = api.myRating(token, target.courseKey)
        if (found == null) {
            val fallback = fallbackKey(target)
            if (fallback != target.courseKey) api.myRating(token, fallback) else null
        } else {
            found
        }
    }

    suspend fun myRatings(): RatingHistory = authed { token, _ ->
        api.myRatings(token)
    }

    /** 评价中心：按课程名/教师搜索，不需要登录。 */
    suspend fun searchCourses(query: String): List<CourseSearchItem> {
        requireConfigured()
        return api.searchCourses(query)
    }

    /** 评价中心课程详情：汇总、词条、匿名留言与分数分布。 */
    suspend fun courseDetail(courseKey: String): RatingSummary {
        requireConfigured()
        return api.summary(courseKey)
    }

    // ── 写 ──────────────────────────────────────────────────

    suspend fun submit(draft: RatingDraft): RemoteRating {
        requireConfigured()
        if (!draft.complete) throw RatingApiException("先选完严格程度和点名频率")
        return try {
            submitOnce(draft)
        } catch (e: RatingApiException) {
            // 山管偶发返回空课表时，绑定快照会缺课；这时不能直接认定「不在课表」，
            // 换其它已登录来源（教务系统 / 教务助手）重新绑定核对一次，再提交。
            if (e.status == 403 && e.message?.contains("课表") == true) {
                rebindAllSources()
                try {
                    submitOnce(draft)
                } catch (retry: RatingApiException) {
                    if (retry.status == 403 && retry.message?.contains("课表") == true) {
                        throw RatingApiException(
                            "没在课表里找到这门课：山管课表可能暂时取不到。" +
                                "稍后再试，或先到教务系统确认这门课在课表里",
                            403,
                        )
                    }
                    throw retry
                }
            } else {
                throw e
            }
        }
    }

    private suspend fun submitOnce(draft: RatingDraft): RemoteRating = authed { token, deviceKey ->
        try {
            api.submit(token, deviceKey, draft.toRequestJson(deviceKey))
        } catch (e: RatingApiException) {
            // 服务端绑定快照可能只有名称键（或只有课程号键），404 时换另一种键重试一次。
            val fallback = fallbackKey(
                RatingCourseTarget(
                    courseKey = draft.courseKey,
                    courseName = draft.courseName,
                    teacherName = draft.teacherName,
                    semester = draft.semester,
                )
            )
            if (e.status == 404 && fallback != draft.courseKey) {
                api.submit(token, deviceKey, draft.copy(courseKey = fallback).toRequestJson(deviceKey))
            } else {
                throw e
            }
        }
    }

    /**
     * 把当前已登录的所有来源（教务系统、教务助手、山管）都绑定一遍。
     *
     * 服务端按学号累积 `binding_courses`，多绑几路能把某一路临时返回的课表补齐，
     * 避免因为单一路来源抽风就把课判成「不在课表」。
     */
    private suspend fun rebindAllSources() = withContext(Dispatchers.IO) {
        tokenStore.clear()
        val candidates = candidates()
        if (candidates.isEmpty()) throw RatingLoginRequiredException()
        val deviceKey = deviceKeys.deviceKey()
        val publicKey = deviceKeys.publicKeyBase64()
        var last: Throwable? = null
        var bound = false
        for (candidate in candidates) {
            try {
                val result = api.bind(
                    source = candidate.source,
                    cookie = candidate.cookie,
                    sk = candidate.sk,
                    accessToken = candidate.accessToken,
                    uniqueCode = candidate.uniqueCode,
                    schoolId = candidate.schoolId,
                    upstreamDeviceId = candidate.upstreamDeviceId,
                    deviceKey = deviceKey,
                    publicKeyBase64 = publicKey,
                )
                tokenStore.save(
                    RatingTokenStore.Token(
                        token = result.token,
                        expiresAt = result.expiresAt,
                        deviceKey = deviceKey,
                        identityKey = candidate.identityKey,
                    )
                )
                bound = true
            } catch (e: RatingApiException) {
                // 401 说明这一路没登录，502/503 说明上游暂时不可用，都继续试下一路。
                if (e.status == 401 || e.status == 502 || e.status == 503) {
                    last = e
                    continue
                }
                throw e
            }
        }
        if (!bound) throw last ?: RatingLoginRequiredException()
    }

    suspend fun delete(ratingId: String) {
        requireConfigured()
        authed { token, deviceKey ->
            api.delete(token, deviceKey, ratingId)
        }
    }

    // ── 草稿 ────────────────────────────────────────────────

    fun loadDraft(target: RatingCourseTarget): RatingDraft? {
        val identity = identityKey() ?: return null
        return drafts.load(identity, target.courseKey, target.semester)
    }

    fun saveDraft(identityKey: String, draft: RatingDraft) {
        drafts.save(identityKey, draft)
    }

    fun clearDraft(identityKey: String, target: RatingCourseTarget) {
        drafts.clear(identityKey, target.courseKey, target.semester)
    }

    fun clearLocal() {
        tokenStore.clear()
        drafts.clearAll()
        RatingIdlePromptStore(appContext).clear()
    }

    // ── 内部 ────────────────────────────────────────────────

    private suspend fun <T> authed(block: suspend (token: String, deviceKey: String) -> T): T {
        requireConfigured()
        var token = ensureToken(force = false)
        val deviceKey = withContext(Dispatchers.IO) { deviceKeys.deviceKey() }
        return try {
            block(token, deviceKey)
        } catch (e: RatingAuthException) {
            tokenStore.clear()
            token = ensureToken(force = true)
            block(token, deviceKey)
        }
    }

    private suspend fun ensureToken(force: Boolean): String {
        val candidates = candidates()
        if (candidates.isEmpty()) throw RatingLoginRequiredException()
        val now = System.currentTimeMillis() / 1000
        fun cacheHit(cached: RatingTokenStore.Token?): Boolean =
            !force && cached != null &&
                cached.expiresAt > now + 300 &&
                candidates.any { it.identityKey == cached.identityKey }
        val cached = tokenStore.load()
        if (cacheHit(cached)) return cached!!.token
        return BIND_MUTEX.withLock {
            val fresh = tokenStore.load()
            if (cacheHit(fresh)) return@withLock fresh!!.token
            bind(candidates)
        }
    }

    /** 教务（当前来源优先）→ 另一路教务 → 山管，任一路登录有效即可。 */
    private suspend fun bind(candidates: List<BindCandidate>): String = withContext(Dispatchers.IO) {
        val deviceKey = deviceKeys.deviceKey()
        val publicKey = deviceKeys.publicKeyBase64()
        var last: Throwable? = null
        for (candidate in candidates) {
            try {
                val result = api.bind(
                    source = candidate.source,
                    cookie = candidate.cookie,
                    sk = candidate.sk,
                    accessToken = candidate.accessToken,
                    uniqueCode = candidate.uniqueCode,
                    schoolId = candidate.schoolId,
                    upstreamDeviceId = candidate.upstreamDeviceId,
                    deviceKey = deviceKey,
                    publicKeyBase64 = publicKey,
                )
                tokenStore.save(
                    RatingTokenStore.Token(
                        token = result.token,
                        expiresAt = result.expiresAt,
                        deviceKey = deviceKey,
                        identityKey = candidate.identityKey,
                    )
                )
                return@withContext result.token
            } catch (e: RatingApiException) {
                // 401 登录失效、502/503 该来源暂不可验证，都换下一个来源再试。
                if (e.status == 401 || e.status == 502 || e.status == 503) {
                    last = e
                    continue
                }
                throw e
            }
        }
        throw last ?: RatingLoginRequiredException()
    }

    private data class BindCandidate(
        val source: RatingSource,
        val identityKey: String,
        val cookie: String? = null,
        val sk: String? = null,
        val accessToken: String? = null,
        val uniqueCode: String? = null,
        val schoolId: String? = null,
        val upstreamDeviceId: String? = null,
    )

    private fun candidates(): List<BindCandidate> {
        val official = jwxtCookie()
        val grab = grabCookie()
        val list = mutableListOf<BindCandidate>()

        fun addJwxt(source: RatingSource, cookie: String) {
            if (cookie.isBlank()) return
            val accountId = if (source == RatingSource.Grab) "grab" else "jwxt"
            val user = accounts.accountOf(accountId).username
            val key = if (user.isNotBlank()) {
                "${source.serverName}:$user"
            } else {
                "${source.serverName}:cookie:" +
                    RatingSigning.sha256Hex(cookie.toByteArray()).take(16)
            }
            list += BindCandidate(source = source, identityKey = key, cookie = cookie)
        }

        if (settings.jwxtSource.value == JwxtSource.Grab) {
            addJwxt(RatingSource.Grab, grab)
            addJwxt(RatingSource.Jwxt, official)
        } else {
            addJwxt(RatingSource.Jwxt, official)
            addJwxt(RatingSource.Grab, grab)
        }

        val store = SdgySessionStore(appContext)
        val session = store.load()
        if (session?.hasSession == true) {
            list += BindCandidate(
                source = RatingSource.Sdgy,
                identityKey = "sdgy:" + session.userId.ifBlank { store.deviceId() },
                sk = session.sk,
                accessToken = session.identityJson(),
                uniqueCode = session.onlyCode,
                schoolId = session.user.optString("schoolId")
                    .takeUnless { it.isBlank() || it == "null" }
                    .orEmpty(),
                upstreamDeviceId = store.deviceId(),
            )
        }
        return list
    }

    private fun fallbackKey(target: RatingCourseTarget): String =
        if (target.courseName.isBlank()) {
            // 没有课程名就拼不出可靠别名，保留原键，不做危险的空名称回退。
            target.courseKey
        } else {
            RatingCourseKey.nameKey(
                RatingCourseKey.SCHOOL,
                target.courseName,
                target.teacherName,
            )
        }

    private fun requireConfigured() {
        if (!configured) throw RatingNotConfiguredException()
    }

    /** 官方教务 Cookie（与当前选择的抓取来源无关）。 */
    private fun jwxtCookie(): String {
        val service = ServiceCatalog.byId("jwxt") ?: return ""
        val url = settings.urlFor(service)
        if (url.isBlank()) return ""
        val origin = JwxtClient.baseOf(url)
        if (origin.isBlank()) return ""
        return CookieUtils.cookieFor("$origin/")
    }

    /** 自建教务助手 Cookie。 */
    private fun grabCookie(): String {
        val service = ServiceCatalog.byId("grab") ?: return ""
        val url = settings.urlFor(service)
        if (url.isBlank()) return ""
        val origin = GrabApiClient.baseOf(url)
        if (origin.isBlank()) return ""
        return CookieUtils.cookieFor("$origin/")
    }

    private companion object {
        /** 跨页面实例的 single-flight：同一时刻只发起一次绑定。 */
        val BIND_MUTEX = Mutex()
    }
}