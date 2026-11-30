package com.sdmu.guanlitong.data.zhs

import java.util.concurrent.ConcurrentHashMap

/**
 * 知到课程名片的**进程内**索引：详情路由只带 courseId + recruitId，
 * 课程名、进度、secret（recruitAndCourseId，课程级接口必需）从这里恢复。
 *
 * 不落盘：secret 属于课程凭据，不写入新增偏好文件。生命周期与登录态绑定——
 * 列表加载成功按当前账号写入，退出/切换账号即清空；进程重启后无法命中时
 * 详情页回课程列表重新进入，而不是拿空 secret 去请求。
 */
object ZhsCourseCache {

    private val entries = ConcurrentHashMap<String, ZhsCourse>()

    private fun key(account: String?, courseId: Long, recruitId: Long): String? =
        account?.takeIf { it.isNotBlank() }?.let { "$it|$courseId|$recruitId" }

    fun save(account: String?, courses: List<ZhsCourse>) {
        courses.forEach { course ->
            key(account, course.courseId, course.recruitId)?.let { entries[it] = course }
        }
    }

    fun peek(account: String?, courseId: Long, recruitId: Long): ZhsCourse? =
        key(account, courseId, recruitId)?.let { entries[it] }

    fun clear() = entries.clear()

    internal val size: Int get() = entries.size
}
