package com.sdmu.guanlitong.service

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * 刷课后台保活的系统状态判断。
 *
 * 电池优化白名单读不到时按「未允许」处理：自动恢复只在明确已允许时进行，
 * 不做乐观假设；界面上的提示由 UI 层自己决定文案。
 */
object BatteryOptimization {

    private const val TAG = "BatteryOptimization"

    fun isIgnored(context: Context): Boolean = try {
        context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    } catch (e: Throwable) {
        Log.w(TAG, "read battery optimization state failed: ${e.javaClass.simpleName}")
        false
    }
}

/** 是否存在未完成的刷课断点（旧单课程快照或逐课快照）。 */
object StudyRecovery {

    fun hasPending(context: Context): Boolean = try {
        val store = TaskSnapshotStore(context.applicationContext)
        val kind = SnapshotKind.CX_STUDY.value
        store.read(kind) != null || store.readCourses(kind).isNotEmpty()
    } catch (e: Throwable) {
        Log.w("StudyRecovery", "read study snapshots failed: ${e.javaClass.simpleName}")
        false
    }
}
