package com.sdmu.guanlitong.data.cx

import java.util.concurrent.ConcurrentHashMap

/**
 * 学习通课程名片的**进程内**索引：课程主页 / 章节 / 资料路由只带 courseId + clazzId，
 * 展示名、personId（资料接口必需）从这里恢复。
 *
 * 不落盘：课程对象、link、personId 都不写入新增偏好文件。生命周期与登录态绑定——
 * 列表加载成功时按账号 key（会话 uid/手机号）写入；退出/切换账号即清空，
 * 另一个账号或进程重启后无法命中，页面安全回落到课程列表重新进入。
 *
 * 与 [CxCourseCache]（章节内容内存缓存）不是一回事。
 */
object CxCourseIndex {

    private val entries = ConcurrentHashMap<String, CxCourse>()

    /** 账号 key：uid 优先，其次手机号；都没有时不缓存。 */
    private fun accountKey(session: CxSession?): String? = session?.let {
        it.uid.ifBlank { it.phone }.takeIf { k -> k.isNotBlank() }
    }

    private fun key(session: CxSession?, courseId: String, clazzId: String): String? =
        accountKey(session)?.let { "$it|$courseId|$clazzId" }

    /** 课程列表加载成功时调用：只覆盖当前账号自己的名片。 */
    fun save(session: CxSession?, courses: List<CxCourse>) {
        courses.forEach { course ->
            if (course.courseId.isBlank()) return@forEach
            key(session, course.courseId, course.clazzId)?.let { entries[it] = course }
        }
    }

    fun peek(session: CxSession?, courseId: String, clazzId: String): CxCourse? {
        if (courseId.isBlank()) return null
        return key(session, courseId, clazzId)?.let { entries[it] }
    }

    /** 退出账号、退出全部账号时调用。 */
    fun clear() = entries.clear()

    internal val size: Int get() = entries.size
}
