package com.sdmu.guanlitong.data.refresh

import android.content.Context
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.AutoLogin
import com.sdmu.guanlitong.data.AutoLoginTrigger
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.SettingsStore
import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxCourseIndex
import com.sdmu.guanlitong.data.cx.CxCredStore
import com.sdmu.guanlitong.data.cx.CxNoticeEntity
import com.sdmu.guanlitong.data.cx.CxNoticeRunner
import com.sdmu.guanlitong.data.cx.CxNoticeStore
import com.sdmu.guanlitong.data.cx.CxRemoteNoticeGateway
import com.sdmu.guanlitong.data.cx.CxRepository
import com.sdmu.guanlitong.data.cx.signAccountKey
import com.sdmu.guanlitong.data.jwxt.ExamItem
import com.sdmu.guanlitong.data.jwxt.GradeItem
import com.sdmu.guanlitong.data.jwxt.JwxtAccessResolver
import com.sdmu.guanlitong.data.jwxt.JwxtCache
import com.sdmu.guanlitong.data.jwxt.JwxtExamCache
import com.sdmu.guanlitong.data.jwxt.JwxtGradesCache
import com.sdmu.guanlitong.data.jwxt.JwxtSemesters
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.jwxt.SessionRelogin
import com.sdmu.guanlitong.data.jwxt.Timetable
import com.sdmu.guanlitong.data.pu.PuActions
import com.sdmu.guanlitong.data.pu.PuActivity
import com.sdmu.guanlitong.data.pu.PuCache
import com.sdmu.guanlitong.data.pu.PuCredStore
import com.sdmu.guanlitong.data.pu.PuException
import com.sdmu.guanlitong.data.zhs.ZhsCourse
import com.sdmu.guanlitong.data.zhs.ZhsCourseApi
import com.sdmu.guanlitong.data.zhs.ZhsCourseCache
import com.sdmu.guanlitong.data.zhs.ZhsCourseList
import com.sdmu.guanlitong.data.zhs.ZhsProgressCourse
import com.sdmu.guanlitong.data.zhs.ZhsProgressStore
import com.sdmu.guanlitong.data.zhs.ZhsRepository
import java.util.concurrent.ConcurrentHashMap

/** 本 App 所有自动缓存刷新的唯一注册表。新缓存页先注册，再调用 coordinator。 */
object CacheRefreshService {
    const val TIMETABLE = "jwxt.timetable"
    const val EXAMS = "jwxt.exams"
    const val GRADES = "jwxt.grades"
    const val PU = "pu.overview"
    const val CX_COURSES = "cx.courses"
    const val CX_INBOX = "cx.inbox"
    const val ZHS_COURSES = "zhs.courses"

    @Volatile private var instance: RefreshCoordinator? = null

    fun coordinator(context: Context): RefreshCoordinator = instance ?: synchronized(this) {
        instance ?: RefreshCoordinator(SharedPreferencesRefreshHistory(context)).also { result ->
            val app = context.applicationContext
            val accounts = AccountStore(app)
            val settings = SettingsStore(app)
            registerJwxt(app, accounts, settings, result)
            result.register(PuSource(app))
            result.register(CxCoursesSource(app))
            result.register(CxInboxSource(app))
            result.register(ZhsCoursesSource(app, accounts))
            instance = result
        }
    }

    private fun registerJwxt(
        app: Context,
        accounts: AccountStore,
        settings: SettingsStore,
        coordinator: RefreshCoordinator,
    ) {
        fun access() = JwxtAccessResolver.current(app, relogin = {
            val officialUrl = ServiceCatalog.byId("jwxt")?.let(settings::urlFor).orEmpty()
            val grabUrl = ServiceCatalog.byId("grab")?.let(settings::urlFor).orEmpty()
            accounts.reload()
            // 已经明确收到会话失效：必须强制重登一次（内部 3 次退避），
            // 不能再因为本地还残留旧 Cookie 就直接把旧 Cookie 还回去。
            SessionRelogin(accounts).relogin(settings.jwxtSource.value, officialUrl, grabUrl)
        })
        fun identity(): RefreshIdentity? {
            val a = access() ?: return null
            accounts.reload()
            // 账号按服务 id 存储：官方来源的账号在 "jwxt"，不能拿来源 key（"official"）去查。
            val account = accounts.accountOf(a.source.serviceId)
            if (!account.loggedIn || a.client() == null) return null
            // identity.source 仍用来源 key，桌面组件（SmartNowWidget）按 jwxtSource.key 读同一份考试缓存。
            return RefreshIdentity(a.source.key, a.origin, account.username)
        }
        fun loginUnavailable(): Boolean {
            val a = access() ?: return false
            accounts.reload()
            return accounts.accountOf(a.source.serviceId).loggedIn && a.client() == null
        }
        coordinator.register(object : CacheRefreshSource<Timetable> {
            override val key = TIMETABLE
            override fun identity() = identity()
            override fun loginUnavailable() = loginUnavailable()
            override fun cached(identity: RefreshIdentity) = JwxtCache.load(app, identity.origin, identity.account)
                ?.let { CachedValue(it.timetable, it.savedAt) }
            override suspend fun fetch(identity: RefreshIdentity): CachedValue<Timetable> {
                val (year, term) = JwxtSemesters.query(JwxtSemesters.currentKey())
                val data = access()?.let { it.cookie()?.let(it::client) }?.fetchTimetable(year, term)
                    ?: throw IllegalStateException("请先登录教务系统")
                if (identity() != identity) throw IllegalStateException("账号已切换，已丢弃旧请求")
                val saved = JwxtCache.save(app, identity.origin, data, account = identity.account)
                return CachedValue(saved.timetable, saved.savedAt)
            }
        })
        coordinator.register(object : CacheRefreshSource<List<ExamItem>> {
            override val key = EXAMS
            override fun identity() = identity()
            override fun loginUnavailable() = loginUnavailable()
            override fun cached(identity: RefreshIdentity) = JwxtExamCache.peek(app, identity.source, identity.origin, identity.account)
                ?.let { CachedValue(it.exams, it.savedAt) }
            override suspend fun fetch(identity: RefreshIdentity): CachedValue<List<ExamItem>> {
                val data = access()?.client()?.fetchExams() ?: throw IllegalStateException("请先登录教务系统")
                if (identity() != identity) throw IllegalStateException("账号已切换，已丢弃旧请求")
                val saved = JwxtExamCache.save(app, identity.source, identity.origin, identity.account, data)
                return CachedValue(saved.exams, saved.savedAt)
            }
        })
        coordinator.register(object : CacheRefreshSource<List<GradeItem>> {
            override val key = GRADES
            override fun identity() = identity()
            override fun loginUnavailable() = loginUnavailable()
            override fun cached(identity: RefreshIdentity) = JwxtGradesCache.peek(app, identity.origin, identity.account)
                ?.let { CachedValue(it.grades, it.savedAt) }
            override suspend fun fetch(identity: RefreshIdentity): CachedValue<List<GradeItem>> {
                val data = access()?.client()?.fetchGrades() ?: throw IllegalStateException("请先登录教务系统")
                if (identity() != identity) throw IllegalStateException("账号已切换，已丢弃旧请求")
                val saved = JwxtGradesCache.save(app, identity.origin, data, identity.account)
                return CachedValue(saved.grades, saved.savedAt)
            }
        })
    }
}

data class PuOverview(val activities: List<PuActivity>, val totalCredit: Double)

private class PuSource(app: Context) : CacheRefreshSource<PuOverview> {
    private val context = app.applicationContext
    override val key = CacheRefreshService.PU
    override fun identity(): RefreshIdentity? {
        val cred = PuCredStore(context)
        if (!cred.loggedIn) return null
        return RefreshIdentity("pu", account = cred.account.orEmpty())
    }
    override fun cached(identity: RefreshIdentity) = PuCache.peek(context, identity.account)
        ?.let { CachedValue(PuOverview(it.activities, it.totalCredit), it.savedAt) }
    override suspend fun fetch(identity: RefreshIdentity): CachedValue<PuOverview> {
        val data = try {
            PuActions.activities(page = 1, limit = 20)
        } catch (e: PuException) {
            if (e.code != 401) throw e
            // 服务端判定 token 失效：先走统一自动登录（最多 3 次），成功后再重试一次。
            if (!AutoLogin.ensure(context, "pu", AutoLoginTrigger.WidgetRefresh, forceLogin = true)) throw e
            PuActions.activities(page = 1, limit = 20)
        }
        if (identity() != identity) throw IllegalStateException("账号已切换，已丢弃旧请求")
        val credit = runCatching { PuActions.me().second.total }
            .getOrElse { PuCache.peek(context, identity.account)?.totalCredit ?: 0.0 }
        val saved = PuCache.save(context, data.list, credit, account = identity.account)
        return CachedValue(PuOverview(saved.activities, saved.totalCredit), saved.savedAt)
    }
}

/** 课程列表进程内已有读取端；每个身份独立保存，不引入额外持久化。 */
object CxCourseListStore {
    private val entries = ConcurrentHashMap<String, CachedValue<List<CxCourse>>>()
    fun peek(identity: String): CachedValue<List<CxCourse>>? = entries[identity]
    fun save(identity: String, courses: List<CxCourse>): CachedValue<List<CxCourse>> =
        CachedValue(courses, System.currentTimeMillis()).also { entries[identity] = it }
}

private class CxCoursesSource(app: Context) : CacheRefreshSource<List<CxCourse>> {
    private val context = app.applicationContext
    override val key = CacheRefreshService.CX_COURSES
    override fun identity(): RefreshIdentity? = CxCredStore(context).session?.let {
        RefreshIdentity("cx", account = signAccountKey(it))
    }
    override fun cached(identity: RefreshIdentity) = CxCourseListStore.peek(identity.account)
    override suspend fun fetch(identity: RefreshIdentity): CachedValue<List<CxCourse>> {
        val data = CxRepository(context).courses()
        if (identity() != identity) throw IllegalStateException("账号已切换，已丢弃旧请求")
        CxCourseIndex.save(CxCredStore(context).session, data)
        return CxCourseListStore.save(identity.account, data)
    }
}

private class CxInboxSource(app: Context) : CacheRefreshSource<List<CxNoticeEntity>> {
    private val context = app.applicationContext
    override val key = CacheRefreshService.CX_INBOX
    override fun identity(): RefreshIdentity? = CxCredStore(context).session?.let {
        RefreshIdentity("cx", account = signAccountKey(it))
    }
    override fun cached(identity: RefreshIdentity): CachedValue<List<CxNoticeEntity>>? {
        val store = CxNoticeStore(context)
        val savedAt = store.lastSyncedAt(identity.account).takeIf { it > 0 } ?: return null
        return CachedValue(store.notices(identity.account), savedAt)
    }
    override suspend fun fetch(identity: RefreshIdentity): CachedValue<List<CxNoticeEntity>> {
        val repo = CxRepository(context)
        val store = CxNoticeStore(context)
        // 只同步收件箱；签到扫描和通知提醒仍由 UI 的显式操作负责。
        CxNoticeRunner(CxRemoteNoticeGateway(repo), store, identity.account).poll()
        if (identity() != identity) throw IllegalStateException("账号已切换，已丢弃旧请求")
        return CachedValue(store.notices(identity.account), store.lastSyncedAt(identity.account))
    }
}

/** 课程对象含 secret，沿用 ZhsCourseCache 的进程内身份隔离，不落盘。 */
private class ZhsCoursesSource(app: Context, private val accounts: AccountStore) : CacheRefreshSource<ZhsCourseList> {
    private val context = app.applicationContext
    private val entries = ConcurrentHashMap<String, CachedValue<ZhsCourseList>>()
    override val key = CacheRefreshService.ZHS_COURSES
    override fun identity(): RefreshIdentity? {
        val repo = ZhsRepository(context)
        if (!repo.loggedIn) return null
        val account = repo.account?.takeIf { it.isNotBlank() } ?: return null
        return RefreshIdentity("zhs", account = account)
    }
    override fun cached(identity: RefreshIdentity) = entries[identity.account]
    override suspend fun fetch(identity: RefreshIdentity): CachedValue<ZhsCourseList> {
        accounts.reload()
        if (!accounts.accountOf("zhs").loggedIn) throw IllegalStateException("请先登录知到")
        val data = ZhsRepository(context).courses()
        if (identity() != identity) throw IllegalStateException("账号已切换，已丢弃旧请求")
        ZhsCourseCache.save(identity.account, data.shared + data.flipped)
        // 零新增请求：列表刚拉到，顺手把可持久化的最小进度字段落盘（不含 secret）。
        val savedAt = System.currentTimeMillis()
        ZhsProgressStore.replace(
            context = context,
            account = identity.account,
            courses = (data.shared + data.flipped).map {
                ZhsProgressCourse(
                    courseId = it.courseId,
                    recruitId = it.recruitId,
                    name = it.name,
                    shared = it.shared,
                    progress = it.progress,
                )
            },
            savedAt = savedAt,
            mayHaveMore = data.shared.size >= ZhsCourseApi.PAGE_SIZE ||
                data.flipped.size >= ZhsCourseApi.PAGE_SIZE,
        )
        return CachedValue(data, savedAt).also { entries[identity.account] = it }
    }
}
