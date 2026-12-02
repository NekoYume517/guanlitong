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

    // ── 多课程并发：每门课一条快照，key 带 courseId ─────────────────

    /** 逐课写入（开始关键点直接写，不走节流）。 */
    fun writeCourse(snapshot: TaskSnapshot): Boolean {
        val ok = prefs.edit()
            .putString(TaskSnapshotKeys.course(snapshot.kind, snapshot.courseId), TaskSnapshotCodec.encode(snapshot))
            .commit()
        if (ok) lastSavedAt[courseThrottleKey(snapshot.kind, snapshot.courseId)] = snapshot.savedAt
        return ok
    }

    /** 逐课进度落盘节流：按 courseId 各自计时，互不影响。 */
    fun saveCourseThrottled(snapshot: TaskSnapshot): Boolean {
        val key = courseThrottleKey(snapshot.kind, snapshot.courseId)
        val last = lastSavedAt[key] ?: 0L
        if (!TaskSnapshotPolicy.shouldSave(last, snapshot.savedAt)) return false
        return writeCourse(snapshot)
    }

    /** 读取某类任务的全部逐课快照（按 courseId 排序，保证启动顺序稳定）。 */
    fun readCourses(kind: String): List<TaskSnapshot> {
        val prefix = TaskSnapshotKeys.coursePrefix(kind)
        return prefs.all.entries
            .filter { it.key.startsWith(prefix) }
            .mapNotNull { (it.value as? String)?.let(TaskSnapshotCodec::decode) }
            .filter { it.kind == kind && it.courseId.isNotBlank() }
            .sortedBy { it.courseId }
    }

    fun clearCourse(kind: String, courseId: String) {
        prefs.edit().remove(TaskSnapshotKeys.course(kind, courseId)).commit()
        lastSavedAt.remove(courseThrottleKey(kind, courseId))
    }

    fun clearAllCourses(kind: String) {
        val prefix = TaskSnapshotKeys.coursePrefix(kind)
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.commit()
        lastSavedAt.keys.filter { it.startsWith("$kind:") }.forEach { lastSavedAt.remove(it) }
    }

    private fun courseThrottleKey(kind: String, courseId: String): String = "$kind:$courseId"

    private fun keyOf(kind: String): String = TaskSnapshotKeys.single(kind)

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