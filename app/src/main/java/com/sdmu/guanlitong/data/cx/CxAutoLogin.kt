package com.sdmu.guanlitong.data.cx

import android.content.Context
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.AutoLoginPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 学习通前台静默重登。
 *
 * 学习通会话是 Cookie：只经 [CxCredStore] 加密保存在本机。会话丢失（Keystore
 * 解密失败、清数据、换机恢复备份）或服务端判定失效后，只要用户没退出且勾选过
 * 「记住密码」，这里就用保存的密码静默换一份新会话。
 *
 * - 已有会话：直接返回 true，不发请求；
 * - 账号未登录，或账号/密码缺任一项：返回 false，**不清账号、不清密码**；
 * - 手机号优先取会话里的 [CxRepository.phone]，为空时回退账号名；
 * - [Mutex] 做 single-flight：回前台、页面请求等入口并发时只登一次；
 *   等锁后重新检查会话，别人已经登过就直接复用；
 * - 失败后 [AutoLoginPolicy.COOLDOWN_MS] 内不再重试，成功清零冷却；
 * - 失败只返回 false，绝不 signOut、绝不删除保存的密码；密码不打印、不落明文。
 *
 * 知到/智慧树需要滑块验证，不在静默重登的渠道内，仍由账号页手动登录。
 */
object CxAutoLogin {

    /** [AccountStore] 里学习通的服务 id（见 `ServiceCatalog`）。 */
    private const val CX_SERVICE_ID = "cx"

    private val mutex = Mutex()

    @Volatile
    private var blockedUntil = 0L

    /**
     * @param ignoreCooldown 同一轮自动登录的第 2/3 次尝试传 true，跳过失败冷却；
     *   正常触发（回前台、点功能、组件刷新）保持 false，避免连续点击反复打登录接口。
     * @return 已有会话或静默重登成功为 true；缺少账号/密码、冷却期内或登录失败为 false。
     */
    suspend fun ensure(context: Context, ignoreCooldown: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        if (CxRepository(app).loggedIn) return@withContext true
        if (!ignoreCooldown && !AutoLoginPolicy.shouldAttempt(System.currentTimeMillis(), blockedUntil)) {
            return@withContext false
        }

        mutex.withLock {
            // 等锁期间可能已有别的入口完成重登：用新实例重新读会话，有就直接复用。
            val repo = CxRepository(app)
            if (repo.loggedIn) return@withLock true
            if (!ignoreCooldown && !AutoLoginPolicy.shouldAttempt(System.currentTimeMillis(), blockedUntil)) {
                return@withLock false
            }

            val accounts = AccountStore(app)
            val account = accounts.accountOf(CX_SERVICE_ID)
            val password = accounts.passwordOf(CX_SERVICE_ID)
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

            // 会话里记录的手机号比账号名更贴近登录账号；没有时回退账号名。
            val phone = repo.phone?.takeIf { it.isNotBlank() } ?: account.username
            try {
                repo.login(phone.trim(), password!!, rememberPassword = true)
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
