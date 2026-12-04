package com.sdmu.guanlitong.data

import android.content.Context
import com.sdmu.guanlitong.data.cx.CxAutoLogin
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.jwxt.SessionRelogin
import com.sdmu.guanlitong.data.pu.PuRelogin
import com.sdmu.guanlitong.data.sdgy.SdgySessionManager
import com.sdmu.guanlitong.data.sdgy.SdgySessionState
import com.sdmu.guanlitong.data.sportsyun.SportsyunAutoLogin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** 触发自动登录的时机：冷启动/回前台、点开功能、小组件刷新。 */
enum class AutoLoginTrigger {
    AppStart,
    FeatureClick,
    WidgetRefresh,
}

/**
 * 所有可静默恢复的登录渠道共用的唯一入口。
 *
 * - 渠道之间并行、各渠道独立失败，任何失败都不退出账号、不清密码；
 * - 每个渠道最多尝试 [MAX_ATTEMPTS] 次，间隔 1s / 2s（渠道内部已有等量重试的不再叠加）；
 * - 同一服务的并发调用用 Mutex 单飞，回前台、页面请求、组件刷新同时触发也只登一次；
 * - 知到/智慧树需要滑块验证，不在自动登录范围内，仍由账号页手动登录；
 * - 快速签到、刷课等写操作不属于登录保活，不会被这里触发。
 */
object AutoLogin {

    /** 单渠道最多尝试次数（含第一次）。 */
    const val MAX_ATTEMPTS = 3

    private const val BASE_DELAY_MS = 1_000L

    private class Channel(
        val serviceId: String,
        /** 渠道自身已实现 3 次重试（教务、山管）时，外层不再重复叠加。 */
        val retriesInternally: Boolean = false,
        /** 单次尝试；force 表示这是同一轮里的第 2/3 次，需要绕过失败冷却。 */
        val ensure: suspend (Context, Boolean, AutoLoginTrigger) -> Boolean,
    )

    private val channels: List<Channel> = listOf(
        Channel("jwxt", retriesInternally = true) { context, _, trigger ->
            keepJwxt(context, JwxtSource.Official, trigger)
        },
        Channel("grab", retriesInternally = true) { context, _, trigger ->
            keepJwxt(context, JwxtSource.Grab, trigger)
        },
        Channel("sdgy", retriesInternally = true) { context, _, trigger ->
            // 回前台沿用山管自己的检查间隔；点功能/组件刷新时强制检查一次。
            SdgySessionManager.ensure(
                context,
                force = trigger != AutoLoginTrigger.AppStart,
            ).state == SdgySessionState.Online
        },
        Channel("cx") { context, force, _ ->
            CxAutoLogin.ensure(context, ignoreCooldown = force)
        },
        Channel("sportsyun") { context, force, _ ->
            SportsyunAutoLogin.ensure(context, ignoreCooldown = force)
        },
        Channel("pu") { context, force, trigger ->
            PuRelogin.ensure(
                context,
                force = force,
                // 点开功能时可能先读缓存不发请求，主动探活一次；
                // 冷启动/组件刷新后面都有真实请求兜底。
                probe = !force && trigger == AutoLoginTrigger.FeatureClick,
            )
        },
    )

    private val locks = ConcurrentHashMap<String, Mutex>()

    /** 并行恢复所有渠道；用于冷启动/回前台和小组件刷新。 */
    suspend fun ensureAll(context: Context, trigger: AutoLoginTrigger) =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            supervisorScope {
                channels.forEach { channel ->
                    launch { runChannel(app, channel, trigger) }
                }
            }
        }

    /**
     * 恢复单个服务；用于点开对应功能时。返回会话是否可用。
     *
     * @param forceLogin 调用方已经明确收到 401 时传 true：跳过探活/冷却，直接重登。
     */
    suspend fun ensure(
        context: Context,
        serviceId: String,
        trigger: AutoLoginTrigger,
        forceLogin: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val channel = channels.firstOrNull { it.serviceId == serviceId } ?: return@withContext false
        runChannel(context.applicationContext, channel, trigger, forceLogin)
    }

    /** 按路由恢复该页面所属服务；不认识的页面不做任何事。 */
    suspend fun ensureForRoute(context: Context, route: String, trigger: AutoLoginTrigger) {
        val serviceId = serviceIdOfRoute(context.applicationContext, route) ?: return
        ensure(context, serviceId, trigger)
    }

    /**
     * 路由 → 服务 id。教务页跟随当前数据来源（官方/抢课助手）；
     * 知到/智慧树不返回，避免无意义的滑块登录尝试。
     */
    fun serviceIdOfRoute(context: Context, route: String): String? = when {
        route == "jwxt" || route.startsWith("jwxt/") || route.startsWith("jwxt_") ->
            SettingsStore(context.applicationContext).jwxtSource.value.serviceId
        route == "grab" || route.startsWith("grab/") -> "grab"
        route == "sdgy" || route.startsWith("sdgy/") || route.startsWith("sdgy_") -> "sdgy"
        route == "pu" || route.startsWith("pu/") || route.startsWith("pu_") -> "pu"
        route == "cx" || route.startsWith("cx/") || route.startsWith("cx_") -> "cx"
        route == "sportsyun" || route.startsWith("sportsyun/") -> "sportsyun"
        else -> null
    }

    private suspend fun runChannel(
        context: Context,
        channel: Channel,
        trigger: AutoLoginTrigger,
        forceLogin: Boolean = false,
    ): Boolean = locks.computeIfAbsent(channel.serviceId) { Mutex() }.withLock {
        val attempts = if (channel.retriesInternally) 1 else MAX_ATTEMPTS
        repeat(attempts) { attempt ->
            if (attempt > 0) delay(BASE_DELAY_MS shl (attempt - 1))
            val ok = try {
                channel.ensure(context, attempt > 0 || forceLogin, trigger)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (ok) return@withLock true
        }
        false
    }

    private suspend fun keepJwxt(
        context: Context,
        source: JwxtSource,
        trigger: AutoLoginTrigger,
    ): Boolean {
        val accounts = AccountStore(context)
        val settings = SettingsStore(context)
        val officialUrl = ServiceCatalog.byId("jwxt")?.let(settings::urlFor).orEmpty()
        val grabUrl = ServiceCatalog.byId("grab")?.let(settings::urlFor).orEmpty()
        accounts.reload()
        // 点开功能时页面可能直接读缓存、不发请求，这里主动探活一次；
        // 冷启动和组件刷新后面都会真的取数，由数据请求自己触发强制重登。
        val probe = trigger == AutoLoginTrigger.FeatureClick
        return SessionRelogin(accounts).ensureService(source.serviceId, officialUrl, grabUrl, probe)
    }
}