package com.sdmu.guanlitong.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 操作反馈的统一出口：保存成功、提交失败、无法读取这类一次性的结果。
 *
 * 反馈是「事件」而不是页面状态：每条带一个递增的序号，同一次操作的新提示顶掉旧的，
 * 展示完就清空，不会一直留在页面上，也不参与页面布局。
 *
 * 页面有 Scaffold 时：`Scaffold(snackbarHost = { SnackbarHost(state) })`，
 * 再调一次 [connectSnackbar]；没有 Scaffold 时（嵌在别的页面里的登录区、Dialog、
 * 底部弹层、非 Compose 回调）用 [rememberNotifier] 或 [notify]。
 */
class TransientFeedbackState internal constructor() {
    /** 最近一条还没被 Snackbar 消费的提示。 */
    internal var pending by mutableStateOf<Pending?>(null)
        private set

    private var sequence = 0

    /**
     * 发一条提示。
     *
     * @param actionLabel 动作名（如「重试」），只在有可重做的操作时才填；
     *   不放「知道了」这种没有意义的按钮。
     */
    fun show(text: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        sequence++
        pending = Pending(sequence, text, actionLabel, action)
    }

    internal fun consumed(id: Int) {
        if (pending?.id == id) pending = null
    }

    internal class Pending(
        val id: Int,
        val text: String,
        val actionLabel: String?,
        val action: (() -> Unit)?,
    )
}

@Composable
fun rememberTransientFeedbackState(): TransientFeedbackState = remember { TransientFeedbackState() }

/** 页面自己的 Snackbar 宿主状态；配 `Scaffold(snackbarHost = { SnackbarHost(it) })` 使用。 */
@Composable
fun rememberFeedbackSnackbarHostState(): SnackbarHostState = remember { SnackbarHostState() }

/**
 * 把提示接到页面的 SnackbarHostState 上：有新提示就弹出，新提示顶掉还没消失的旧提示。
 *
 * 不直接调 `SnackbarHostState.showSnackbar`：那样提示得存在页面状态里，展示完还留着，
 * 多条还会排队。这里每次只保留最新一条，消失即消费。
 */
@Composable
fun TransientFeedbackState.connectSnackbar(snackbarHostState: SnackbarHostState) {
    val pending = this.pending
    LaunchedEffect(pending?.id, snackbarHostState) {
        val current = pending ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val actionClicked = if (current.actionLabel != null && current.action != null) {
            snackbarHostState.showSnackbar(
                message = current.text,
                actionLabel = current.actionLabel,
            ) == SnackbarResult.ActionPerformed
        } else {
            snackbarHostState.showSnackbar(current.text)
            false
        }
        // 走到这里说明提示已被替换、滑掉、超时消失或点了动作，都算消费完。
        consumed(current.id)
        if (actionClicked) current.action?.invoke()
    }
}

/**
 * 页面没有 Scaffold 时用系统 Toast：登录区嵌在账号页里、Dialog、底部弹层都属于这种情况。
 * 只传一句话，不带任何账号信息。
 */
@Composable
fun rememberNotifier(): (String) -> Unit {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        val notifier: (String) -> Unit = { text -> notify(context, text) }
        notifier
    }
}

/**
 * 嵌在别的页面里、自己没有 Scaffold 的片段用：有外层给的反馈出口就走它的 Snackbar，
 * 没有就退回系统 Toast。这样同一个登录区在账号页里和单独使用时表现一致。
 */
@Composable
fun rememberNotifier(feedback: TransientFeedbackState?): (String) -> Unit {
    val notifier = rememberNotifier()
    return remember(feedback, notifier) {
        val out: (String) -> Unit = { text ->
            if (feedback != null) feedback.show(text) else notifier(text)
        }
        out
    }
}

/** 非 Compose 上下文（Activity 回调、服务）里的 Toast。 */
fun notify(context: Context, text: String) {
    Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()
}
