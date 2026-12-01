package com.sdmu.guanlitong.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 当前前台 Activity 的归属。全局弹窗只能由它所属的 Activity 渲染，
 * 否则 PageActivity 在前时，MainActivity 里的 Dialog 仍可能弹到当前页面之外。
 */
object AppForeground {
    var owner: Activity? by mutableStateOf(null)
        private set

    fun attach(activity: Activity) {
        owner = activity
    }

    fun detach(activity: Activity) {
        if (owner === activity) owner = null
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
