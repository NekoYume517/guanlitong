package com.sdmu.guanlitong.service

import android.content.Context

/**
 * 断点快照的落盘实现：SharedPreferences 的 `commit()` 本身走 AtomicFile
 * （写临时文件再替换），单条 key 的读写不会留下半截内容。
 *
 * 每类任务只保留一份快照；新任务覆盖旧断点，终态由服务调用 [clear]。
 */
class TaskSnapshotStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** kind → 上次落盘时间，用于 [saveThrottled]。只在内存里记。 */
    private val lastSavedAt = HashMap<String, Long>()

    fun read(kind: String): TaskSnapshot? =
        TaskSnapshotCodec.decode(prefs.getString(keyOf(kind), null))

    fun write(snapshot: TaskSnapshot): Boolean {
        val ok = prefs.edit()
            .putString(keyOf(snapshot.kind), TaskSnapshotCodec.encode(snapshot))
            .commit()
        if (ok) lastSavedAt[snapshot.kind] = snapshot.savedAt
        return ok
    }

    /** 进度类保存走节流；开始/参数变化这类关键点直接 [write]。 */
    fun saveThrottled(snapshot: TaskSnapshot): Boolean {
        val last = lastSavedAt[snapshot.kind] ?: 0L
        if (!TaskSnapshotPolicy.shouldSave(last, snapshot.savedAt)) return false
        return write(snapshot)
    }

    fun clear(kind: String) {
        prefs.edit().remove(keyOf(kind)).commit()
        lastSavedAt.remove(kind)
    }

    private fun keyOf(kind: String): String = "snapshot.$kind"

    private companion object {
        const val PREFS_NAME = "brush_task_snapshots"
    }
}

/** 「自动恢复未完成任务」开关：全局一份，默认开启，用户可随时在刷课页关闭。 */
class BrushRecoverySettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var autoResumeEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RESUME, DEFAULT_AUTO_RESUME)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_RESUME, value).apply()
        }

    companion object {
        /** 缺省开启：进程被系统结束后接上未完成任务；关闭后只清断点不再自动恢复。 */
        const val DEFAULT_AUTO_RESUME = true

        private const val PREFS_NAME = "brush_recovery"
        private const val KEY_AUTO_RESUME = "auto_resume"
    }
}