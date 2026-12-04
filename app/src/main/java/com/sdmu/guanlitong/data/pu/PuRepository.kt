package com.sdmu.guanlitong.data.pu

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 山东管理学院 go_id（§6.4）。 */
internal const val PU_SCHOOL_GO_ID = 208791531159552L

/**
 * 进程级运行时：持有当前 [PuApi] 与登录凭证。
 *
 * 项目没有 Application 类，无法在 `onCreate` 里初始化；所以由 [PuCredStore]
 * 的构造（每个 PU 页面都会调用 `rememberPuCredStore()`）完成 attach + bind。
 *
 * [revision] 在登录态真的变化（token 由无到有、换号、退出）时自增：
 * 页面不在自己的登录流程里，也能感知到「别处登录/退出」并重建登录门。
 * 内存里同时留一份 token，Keystore 不可用、token 没能落盘时，
 * 同一进程内后续打开的页面仍能识别登录状态。
 */
internal object PuRuntime {

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var api: PuApi? = null

    @Volatile
    private var memoryToken: String? = null

    @Volatile
    private var memoryGoId: String? = null

    private val _revision = MutableStateFlow(0)

    /** 登录态变化计数，供 Compose 侧 collect 后重建 [PuCredStore]。 */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    fun bind(token: String, goId: String) {
        api = PuApi(token, goId)
        val changed = token != memoryToken || goId != memoryGoId
        memoryToken = token
        memoryGoId = goId
        if (changed) bump()
    }

    fun unbind() {
        api = null
        val hadToken = memoryToken != null || memoryGoId != null
        memoryToken = null
        memoryGoId = null
        if (hadToken) bump()
    }

    /** Keystore 解密失败时的进程内兜底；跨进程仍需重新登录。 */
    fun tokenOrNull(): String? = memoryToken

    fun goIdOrNull(): String? = memoryGoId

    /** 未登录 / 已清凭据时抛 401，交给 `puCall()` 统一处理。 */
    fun requireApi(): PuApi = api ?: throw PuException("请先登录第二课堂", 401)

    /** 保留给需要 Application 级 context 的场景（当前未使用）。 */
    fun contextOrNull(): Context? = appContext

    /** 测试专用：把进程级状态复位，避免用例之间互相影响。 */
    internal fun resetForTest() {
        api = null
        memoryToken = null
        memoryGoId = null
        _revision.value = 0
    }

    private fun bump() {
        _revision.value = _revision.value + 1
    }
}

/**
 * PU 数据层入口：登录 / 退出 + 凭据存储。
 *
 * 业务动作统一走 `PuActions`（阶段 B 的 UI 就是这样调用的），
 * 这里只负责「拿到 token 并落到 [PuCredStore]」。
 */
class PuRepository(context: Context) {

    val store: PuCredStore = PuCredStore(context.applicationContext)

    /**
     * 登录：密码只在这一个请求里出现，不保存、不打印（§6.4 第 5 条）。
     * 成功后 [PuCredStore.save] 会把 token（Keystore 加密）+ goId + 姓名 + 学号落盘。
     */
    suspend fun login(
        account: String,
        password: String,
        schoolId: Long = PU_SCHOOL_GO_ID,
    ): PuSession {
        val session = PuLoginApi.login(account, password, schoolId)
        store.save(session)
        return session
    }

    /** 退出登录：清凭据 + 解绑运行时。 */
    fun logout() {
        store.clear()
    }
}