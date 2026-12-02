package com.sdmu.guanlitong.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 当前前台 Activity 的归属。全局弹窗只能由它所属的 Activity 渲染，
 * 否则 PageActivity 在前时，MainActivity 里的 Dialog 仍可能弹到当前页面之外。
 *
 * 同时区分「应用内切换 Activity」与「整个 App 从后台回来」：
 * 最后一个 Activity 离开后延迟 [BACKGROUND_DELAY_MS] 仍无前台，才记为后台；
 * 应用内 A→B 的毫秒级间隔不会被误判。
 */
object AppForeground {

    /** 最后一个 Activity 离开后等待多久才判定为进入后台。 */
    const val BACKGROUND_DELAY_MS = 600L

    var owner: Activity? by mutableStateOf(null)
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val returnPolicy = ForegroundReturnPolicy()

    /** attach 时若刚从后台回来，先暂存，由 [consumeReturnedFromBackground] 取一次。 */
    private var returnedPending = false

    private val backgroundCheck = Runnable {
        returnPolicy.onBackgroundDelayElapsed()
    }

    fun attach(activity: Activity) {
        mainHandler.removeCallbacks(backgroundCheck)
        returnedPending = returnPolicy.onAttach()
        owner = activity
    }

    fun detach(activity: Activity) {
        // 只有当前 owner 自己离开才排后台检查；A.pause 晚于 B.resume 时不会抹掉 B。
        if (owner === activity) {
            owner = null
            returnPolicy.onDetach()
            mainHandler.removeCallbacks(backgroundCheck)
            mainHandler.postDelayed(backgroundCheck, BACKGROUND_DELAY_MS)
        }
    }

    /** Activity.onResume 里 attach 之后调用：只有真正从后台回来才返回 true（仅一次）。 */
    fun consumeReturnedFromBackground(): Boolean {
        val returned = returnedPending
        returnedPending = false
        return returned
    }
}

/** 当前组合是否属于前台 Activity；后台 Activity 不创建全局 Dialog 窗口。 */
@Composable
fun isForegroundActivity(): Boolean {
    val context = LocalContext.current
    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<Activity>()
        .firstOrNull()
    return activity != null && activity === AppForeground.owner
}
