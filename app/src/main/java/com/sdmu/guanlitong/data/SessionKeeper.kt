package com.sdmu.guanlitong.data

import android.content.Context

/**
 * 回到 App 前台时的账号保活入口（兼容旧调用点）。
 *
 * 真正的渠道清单、重试次数和并行策略统一放在 [AutoLogin]；
 * 这里只把「回前台」映射成 `AutoLoginTrigger.AppStart`。
 */
object SessionKeeper {

    suspend fun onAppForeground(context: Context) =
        AutoLogin.ensureAll(context, AutoLoginTrigger.AppStart)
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