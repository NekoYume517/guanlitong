package com.sdmu.guanlitong.data.sportsyun

import android.content.Context
import com.sdmu.guanlitong.data.AutoLoginPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 体测前台静默重登。
 *
 * 体测会话只有 JSESSIONID，经 [SportsyunRepository] 加密保存在本机；会话丢失或
 * 服务端判定失效后，只要用户没退出且勾选过「记住密码」，就用保存的密码静默重登。
 *
 * - 已有会话：直接返回 true，不发请求；
 * - 站点仍要求修改初始密码：[SportsyunRepository.needsInitialPasswordChange] 为
 *   true 时返回 false，初始密码必须由用户手动修改后再登录；
 * - 账号未登录，或账号/密码缺任一项：返回 false，**不清账号、不清密码**；
 * - [Mutex] 做 single-flight：回前台、页面请求等入口并发时只登一次；
 *   等锁后重新检查会话，别人已经登过就直接复用；
 * - 失败后 [AutoLoginPolicy.COOLDOWN_MS] 内不再重试，成功清零冷却；
 * - 失败只返回 false，绝不 signOut、绝不删除保存的密码；密码不打印、不落明文。
 */
object SportsyunAutoLogin {

    private val mutex = Mutex()

    @Volatile
    private var blockedUntil = 0L

    /**
     * @param ignoreCooldown 同一轮自动登录的第 2/3 次尝试传 true，跳过失败冷却。
     * @return 已有会话或静默重登成功为 true；缺少账号/密码、初始密码门槛、冷却期内或登录失败为 false。
     */
    suspend fun ensure(context: Context, ignoreCooldown: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val repo = SportsyunRepository.get(app)
        if (repo.hasSession) return@withContext true
        if (repo.needsInitialPasswordChange.value) return@withContext false
        if (!ignoreCooldown && !AutoLoginPolicy.shouldAttempt(System.currentTimeMillis(), blockedUntil)) {
            return@withContext false
        }

        mutex.withLock {
            // 等锁期间可能已有别的入口完成重登；SportsyunRepository 是进程单例，直接复检即可。
            if (repo.hasSession) return@withLock true
            if (repo.needsInitialPasswordChange.value) return@withLock false
            if (!ignoreCooldown && !AutoLoginPolicy.shouldAttempt(System.currentTimeMillis(), blockedUntil)) {
                return@withLock false
            }

            val account = repo.account
            val password = repo.savedPassword
            if (
                !AutoLoginPolicy.needsRelogin(
                    hasSession = false,
                    accountLoggedIn = account.loggedIn,
                    username = account.username,
                    password = password,
                )
            ) {
                return@withLock false
            }

            try {
                repo.login(account.username.trim(), password!!, rememberPassword = true)
                blockedUntil = 0L
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // 失败只进入冷却；不清账号、不清密码、不打印密码。
                blockedUntil = System.currentTimeMillis() + AutoLoginPolicy.COOLDOWN_MS
                false
            }
        }
    }

    /** 测试专用：清零冷却窗口，不触网。 */
    internal fun resetCooldown() {
        blockedUntil = 0L
    }
}
