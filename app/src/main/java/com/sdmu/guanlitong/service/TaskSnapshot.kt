package com.sdmu.guanlitong.service

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 刷课类任务（学习通章节 / 学习通资料 / 知到刷课）的断点快照。
 *
 * 只存课程与文件的标识、进度和参数，**不存密码、token、Cookie**：
 * 恢复时用现有登录态重新取页面参数。三类任务共用一套字段，按 [kind] 取用。
 */
data class TaskSnapshot(
    val kind: String,
    val savedAt: Long,
    val courseId: String = "",
    val clazzId: String = "",
    val personId: String = "",
    val courseName: String = "",
    val teacher: String = "",
    val coverUrl: String = "",
    val link: String = "",
    val itemId: String = "",
    val objectId: String = "",
    val itemName: String = "",
    val itemType: String = "",
    val speed: Double = 1.0,
    val targetSec: Int = 0,
    val gainedSec: Int = 0,
    val beat: Int = 0,
    val height: Int = 0,
    val startTs: Long = 0,
    val currentIndex: Int = 0,
    val total: Int = 0,
    val currentName: String = "",
    val message: String = "",
) {
    /** 知到批量任务：恢复时只补「目标 - 已新增」，避免超过用户设定的学时。 */
    val remainingTargetSec: Int
        get() = if (targetSec > 0) (targetSec - gainedSec).coerceAtLeast(0) else 0
}

enum class SnapshotKind(val value: String) {
    CX_STUDY("cx.study"),
    CX_MATERIAL("cx.material"),
    ZHS_STUDY("zhs.study"),
}

/**
 * 快照落盘 key：单任务仍用旧的单 key（兼容历史断点）；多课程并发时每门课一条，
 * key 多一级 courseId，互不覆盖。
 */
object TaskSnapshotKeys {
    fun single(kind: String): String = "snapshot.$kind"

    fun course(kind: String, courseId: String): String = "snapshot.$kind.$courseId"

    /** 某类任务全部逐课 key 的前缀（不含旧单 key，因为旧 key 没有结尾的点）。 */
    fun coursePrefix(kind: String): String = "snapshot.$kind."
}

/** 是否恢复、以及不恢复的原因；原因要能原样说给用户。 */
enum class ResumeDecision {
    RESUME,
    DISABLED,
    STALE,
    NONE,
}

/** 快照的保存节流、过期与恢复判定，纯逻辑，便于单测。 */
object TaskSnapshotPolicy {

    /** 进度变化最多每 10 秒落一次盘：够细，又不至于每个心跳都写文件。 */
    const val SAVE_INTERVAL_MS = 10_000L

    /** 超过 12 小时的断点不再自动恢复：多半天前的进度已不可信。 */
    const val MAX_AGE_MS = 12L * 60L * 60L * 1000L

    fun shouldSave(lastSavedAt: Long, now: Long): Boolean =
        lastSavedAt <= 0L || now - lastSavedAt >= SAVE_INTERVAL_MS

    fun isStale(snapshot: TaskSnapshot, now: Long): Boolean =
        snapshot.savedAt <= 0L || now - snapshot.savedAt > MAX_AGE_MS

    fun decide(
        snapshot: TaskSnapshot?,
        autoResumeEnabled: Boolean,
        now: Long,
    ): ResumeDecision = when {
        snapshot == null -> ResumeDecision.NONE
        !autoResumeEnabled -> ResumeDecision.DISABLED
        isStale(snapshot, now) -> ResumeDecision.STALE
        else -> ResumeDecision.RESUME
    }

    /** 不恢复时给用户的一句话原因。 */
    fun reasonOf(decision: ResumeDecision): String = when (decision) {
        ResumeDecision.DISABLED -> "自动恢复未开启"
        ResumeDecision.STALE -> "断点已过期"
        ResumeDecision.NONE -> "没有找到断点"
        ResumeDecision.RESUME -> ""
    }
}

/**
 * 快照的文本编解码：一行一个字段，值用 URL 编码，避免分隔符和换行干扰。
 * 解析失败或版本不符一律返回 null，调用方按「没有断点」处理。
 */
object TaskSnapshotCodec {

    private const val VERSION = 1

    fun encode(snapshot: TaskSnapshot): String {
        val fields = linkedMapOf(
            "version" to VERSION.toString(),
            "kind" to snapshot.kind,
            "savedAt" to snapshot.savedAt.toString(),
            "courseId" to snapshot.courseId,
            "clazzId" to snapshot.clazzId,
            "personId" to snapshot.personId,
            "courseName" to snapshot.courseName,
            "teacher" to snapshot.teacher,
            "coverUrl" to snapshot.coverUrl,
            "link" to snapshot.link,
            "itemId" to snapshot.itemId,
            "objectId" to snapshot.objectId,
            "itemName" to snapshot.itemName,
            "itemType" to snapshot.itemType,
            "speed" to snapshot.speed.toString(),
            "targetSec" to snapshot.targetSec.toString(),
            "gainedSec" to snapshot.gainedSec.toString(),
            "beat" to snapshot.beat.toString(),
            "height" to snapshot.height.toString(),
            "startTs" to snapshot.startTs.toString(),
            "currentIndex" to snapshot.currentIndex.toString(),
            "total" to snapshot.total.toString(),
            "currentName" to snapshot.currentName,
            "message" to snapshot.message,
        )
        return fields.entries.joinToString(separator = "\n") { (key, value) ->
            "$key=${URLEncoder.encode(value, Charsets.UTF_8.name())}"
        }
    }

    fun decode(text: String?): TaskSnapshot? {
        if (text.isNullOrBlank()) return null
        val map = runCatching {
            text.lineSequence()
                .filter { it.isNotBlank() }
                .associate { line ->
                    val index = line.indexOf('=')
                    require(index > 0)
                    val key = line.substring(0, index)
                    val value = URLDecoder.decode(line.substring(index + 1), Charsets.UTF_8.name())
                    key to value
                }
        }.getOrNull() ?: return null

        if (map["version"] != VERSION.toString()) return null
        val kind = map["kind"].orEmpty()
        if (kind.isBlank()) return null
        val savedAt = map["savedAt"]?.toLongOrNull() ?: return null

        return TaskSnapshot(
            kind = kind,
            savedAt = savedAt,
            courseId = map["courseId"].orEmpty(),
            clazzId = map["clazzId"].orEmpty(),
            personId = map["personId"].orEmpty(),
            courseName = map["courseName"].orEmpty(),
            teacher = map["teacher"].orEmpty(),
            coverUrl = map["coverUrl"].orEmpty(),
            link = map["link"].orEmpty(),
            itemId = map["itemId"].orEmpty(),
            objectId = map["objectId"].orEmpty(),
            itemName = map["itemName"].orEmpty(),
            itemType = map["itemType"].orEmpty(),
            speed = map["speed"]?.toDoubleOrNull() ?: 1.0,
            targetSec = map["targetSec"]?.toIntOrNull() ?: 0,
            gainedSec = map["gainedSec"]?.toIntOrNull() ?: 0,
            beat = map["beat"]?.toIntOrNull() ?: 0,
            height = map["height"]?.toIntOrNull() ?: 0,
            startTs = map["startTs"]?.toLongOrNull() ?: 0L,
            currentIndex = map["currentIndex"]?.toIntOrNull() ?: 0,
            total = map["total"]?.toIntOrNull() ?: 0,
            currentName = map["currentName"].orEmpty(),
            message = map["message"].orEmpty(),
        )
    }
}