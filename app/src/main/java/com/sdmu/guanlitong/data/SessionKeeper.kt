package com.sdmu.guanlitong.data

import android.content.Context
import com.sdmu.guanlitong.data.cx.CxAutoLogin
import com.sdmu.guanlitong.data.jwxt.SessionRelogin
import com.sdmu.guanlitong.data.pu.PuRelogin
import com.sdmu.guanlitong.data.sdgy.SdgySessionManager
import com.sdmu.guanlitong.data.sportsyun.SportsyunAutoLogin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

/**
 * 回到 App 前台时唯一的账号保活入口。
 *
 * 所有可静默重登的渠道都登记在 [channels] 里，由 [onAppForeground] 并行触发：
 * 只有「用户没退出 + 保存了密码 + 本地会话不见了」才会真的重登；每个渠道各自
 * 独立失败，任何失败都不会清除登录状态（学校服务器半夜会关机），也不会退出账号。
 *
 * 知到/智慧树的登录需要滑块验证，无法静默完成，因此**不在此列**，仍由账号页
 * 手动登录。`MainActivity.onResume` 只调用 [onAppForeground]，页面和组件不得再
 * 各自维护一份启动重登清单。
 */
object SessionKeeper {

    /**
     * 渠道列表：新增自动重登能力时只在这里登记一次。
     *
     * 每个渠道都是 `suspend (Context) -> Unit`，约定内部只做登录态恢复，
     * 失败只返回 false / 抛异常，不允许 signOut 或清理密码。
     */
    private val channels: List<suspend (Context) -> Unit> = listOf(
        // 本校教务官方 + 抢课助手（SessionRelogin）。
        { keepJwxtAccounts(it) },
        // 山管 app。
        { SdgySessionManager.ensure(it) },
        // 学习通。
        { CxAutoLogin.ensure(it) },
        // 体测查询。
        { SportsyunAutoLogin.ensure(it) },
        // 第二课堂。
        { PuRelogin.ensure(it) },
    )

    suspend fun onAppForeground(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        supervisorScope {
            channels.forEach { channel ->
                launch {
                    try {
                        channel(appContext)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 保活失败只影响这一次尝试，不会退出任何账号。
                    }
                }
            }
        }
    }

    private suspend fun keepJwxtAccounts(context: Context) {
        val accounts = AccountStore(context)
        val settings = SettingsStore(context)
        val officialUrl = ServiceCatalog.byId("jwxt")?.let { settings.urlFor(it) }.orEmpty()
        val grabUrl = ServiceCatalog.byId("grab")?.let { settings.urlFor(it) }.orEmpty()
        val relogin = SessionRelogin(accounts)

        // 两个账号各自保活，不依赖当前教务数据来源。
        relogin.ensureService("jwxt", officialUrl, grabUrl)
        relogin.ensureService("grab", officialUrl, grabUrl)
    }
}

/**
 * 静默重登的纯决策逻辑，供学习通、体测等渠道复用，便于 JVM 单测覆盖。
 *
 * 语义与 `PuReloginPolicy` 一致，但各渠道的失败冷却互相独立。
 */
internal object AutoLoginPolicy {

    /** 登录失败后的冷却窗口：5 分钟内不再用保存的密码打服务端。 */
    const val COOLDOWN_MS = 5 * 60_000L

    /** 冷却判定：到达 [blockedUntil] 才允许再次尝试；0 表示从未失败。 */
    fun shouldAttempt(now: Long, blockedUntil: Long): Boolean = now >= blockedUntil

    /** 是否需要静默重登：已有会话不需要；否则必须账号已登录且账号密码齐全。 */
    fun needsRelogin(
        hasSession: Boolean,
        accountLoggedIn: Boolean,
        username: String?,
        password: String?,
    ): Boolean =
        !hasSession &&
            accountLoggedIn &&
            !username.isNullOrBlank() &&
            !password.isNullOrEmpty()
}
