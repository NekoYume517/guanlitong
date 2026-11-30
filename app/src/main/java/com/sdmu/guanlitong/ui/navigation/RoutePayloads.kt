package com.sdmu.guanlitong.ui.navigation

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 路由参数的内存暂存。
 *
 * 路由只允许稳定 ID / 受控枚举；带会话的 URL、作业入口、网页标题这类敏感或
 * 不可持久化的对象放这里，路由里只带一次性句柄。进程死亡后句柄失效，调用方
 * 必须回落到对应列表或安全入口，绝不把原文写进 SavedState / Intent。
 */
class PayloadVault<T> {
    private val values = ConcurrentHashMap<String, T>()

    fun put(value: T): String {
        val handle = UUID.randomUUID().toString()
        values[handle] = value
        return handle
    }

    /** 只读不取走：同一目的地的重复重组/进程内恢复都要能读到。 */
    fun peek(handle: String): T? = values[handle]

    fun remove(handle: String) {
        values.remove(handle)
    }

    fun clear() = values.clear()

    val size: Int get() = values.size
}

/** 作业答题入口：entryUrl 是 intoexamorwork 全链接，可能带会话参数。 */
object WorkRequests {
    data class Payload(val entryUrl: String, val title: String)

    private val vault = PayloadVault<Payload>()

    fun put(entryUrl: String, title: String): String = vault.put(Payload(entryUrl, title))
    fun peek(handle: String): Payload? = vault.peek(handle)
    fun remove(handle: String) = vault.remove(handle)
    fun clear() = vault.clear()
}

/** 山管网页容器：原始 URL 只在打开前暂存，不进路由与持久化。 */
object WebRequests {
    private val vault = PayloadVault<String>()

    fun put(url: String): String = vault.put(url)
    fun peek(handle: String): String? = vault.peek(handle)
    fun remove(handle: String) = vault.remove(handle)
    fun clear() = vault.clear()
}

/**
 * 目的地参数随页面生命周期回收：
 * 全屏 Activity 真正结束时才 remove；配置重建中的 ON_DESTROY 不代表出栈。
 *
 * 用法：在目的地 Screen 里 `ReleasePayloadOnDestroy("web") { WebRequests.remove(handle) }`。
 */
@Composable
fun ReleasePayloadOnDestroy(key: Any?, onDestroy: () -> Unit) {
    val current by rememberUpdatedState(onDestroy)
    val activity = LocalContext.current as Activity
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, activity, key) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY && activity.isFinishing) current()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}
