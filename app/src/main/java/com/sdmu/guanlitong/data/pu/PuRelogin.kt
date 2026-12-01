package com.sdmu.guanlitong.data.pu

import android.content.Context
import com.sdmu.guanlitong.data.AccountStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 第二课堂自动重登。
 *
 * PU 是 token 授权：token 只经 [PuCredStore] 存在本机，没有服务端会话保活。
 * token 丢失（Keystore 解密失败、清数据、换机恢复备份）或服务端判定失效后，
 * 页面会按 `store.loggedIn` 显示「未登录」，而 [AccountStore] 里账号仍是已登录。
 * 这里在用户勾选过「记住密码」的前提下，用保存的密码静默换一次新 token，
 * 让页面登录门自行恢复。
 *
 * - 已有有效 token：直接返回 true，不发请求（已收到 401 时传 [ensure] 的 force）；
 * - 账号未登录，或账号/密码缺任一项：返回 false，**不清账号、不清密码**；
 * - [Mutex] 做 single-flight：多个页面同时恢复时只打一次登录接口；
 * - 失败后 [PuReloginPolicy.COOLDOWN_MS] 内不再重试，避免错误密码反复打服务端；
 *   成功清零冷却；
 * - 失败只返回 false，绝不 signOut；密码只在内存与一次请求体里出现，不打印、不落明文。
 */
object PuRelogin {

    /** [AccountStore] 里第二课堂的服务 id（见 `ServiceCatalog`）。 */
    private const val PU_SERVICE_ID = "pu"

    private val mutex = Mutex()

    @Volatile
    private var blockedUntil = 0L

    /**
     * 确保本地有一份可用的 PU token。
     *
     * @param force 业务请求已经收到 401 时传 true：本地残留的旧 token 已被服务端拒绝，
     *   不能因为 Keystore 里还有 token 就跳过重登。冷却窗口仍然生效。
     * @return 已有 token 或静默重登成功为 true；缺少账号/密码、冷却期内或登录失败为 false。
     */
    suspend fun ensure(context: Context, force: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val before = PuCredStore(app).token
            if (!force && !before.isNullOrBlank()) return@withContext true
            if (!PuReloginPolicy.shouldAttempt(System.currentTimeMillis(), blockedUntil)) {
                return@withContext false
            }

            mutex.withLock {
                // 等锁期间可能已有别的入口完成恢复：token 变了（或从无到有）就直接复用，
                // 不必再打一次登录接口。
                val current = PuCredStore(app).token
                if (!current.isNullOrBlank() && current != before) return@withLock true
                if (!force && !current.isNullOrBlank()) return@withLock true
                if (!PuReloginPolicy.shouldAttempt(System.currentTimeMillis(), blockedUntil)) {
                    return@withLock false
                }

                val accounts = AccountStore(app)
                val account = accounts.accountOf(PU_SERVICE_ID)
                val password = accounts.passwordOf(PU_SERVICE_ID)
                if (
                    !PuReloginPolicy.needsRelogin(
                        hasToken = false,
                        accountLoggedIn = account.loggedIn,
                        username = account.username,
                        password = password,
                    )
                ) {
                    // 没有账号或没有保存密码：交给页面继续显示「去登录」，不动任何本地状态。
                    return@withLock false
                }

                val goId = PuSchoolStore(app).selected().goId.toLongOrNull() ?: PU_SCHOOL_GO_ID
                try {
                    // 登录成功后 PuRepository 会把新 token 经 Keystore 落盘并绑定 PuRuntime。
                    PuRepository(app).login(account.username.trim(), password!!, goId)
                    blockedUntil = 0L
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // 失败只进入冷却；不清账号、不 signOut、不打印密码。
                    blockedUntil = System.currentTimeMillis() + PuReloginPolicy.COOLDOWN_MS
                    false
                }
            }
        }

    /** 测试专用：清零冷却窗口，不触网。 */
    internal fun resetCooldown() {
        blockedUntil = 0L
    }
}

/** 自动重登的纯决策逻辑，便于 JVM 单测覆盖冷却与前置条件。 */
internal object PuReloginPolicy {

    /** 登录失败后的冷却窗口：5 分钟内不再用保存的密码打服务端。 */
    const val COOLDOWN_MS = 5 * 60_000L

    /** 冷却判定：到达 [blockedUntil] 才允许再次尝试；0 表示从未失败。 */
    fun shouldAttempt(now: Long, blockedUntil: Long): Boolean = now >= blockedUntil

    /** 是否需要静默重登：已有 token 不需要；否则必须账号已登录且账号密码齐全。 */
    fun needsRelogin(
        hasToken: Boolean,
        accountLoggedIn: Boolean,
        username: String?,
        password: String?,
    ): Boolean =
        !hasToken &&
            accountLoggedIn &&
            !username.isNullOrBlank() &&
            !password.isNullOrEmpty()
}