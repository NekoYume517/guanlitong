package com.sdmu.guanlitong.data.cx

/**
 * 一条课程详情缓存：章节内容 + 刷课所需的课程上下文（cpi / enc）+ 写入时间。
 *
 * [course] 为空表示这条缓存只由详情页写入、未带刷课上下文（旧签名写入的条目），
 * 此时刷课不能直接复用它，只能回退到完整扫描。
 */
data class CxCourseCacheEntry(
    val groups: List<CxChapterContent>,
    val course: CxStudyCourse? = null,
    val savedAtMs: Long = 0L,
)

/**
 * 课程详情缓存：二次进入同一门课直接秒开，下拉刷新（forceReload）才重新扫描；
 * 批量刷课也会优先消费详情页刚扫好的结果，避免同一门课扫两遍。
 *
 * 缓存键带上会话 Cookie 的指纹：切换账号或重新登录后 Cookie 变了，旧条目自然
 * 不会被命中，不需要手动清理。只缓存在内存里，进程结束即失效。
 *
 * 有章节读取失败的结果**不缓存**——那种「部分数据」不该在二次进入时冒充完整结果。
 */
class CxCourseCache(private val maxEntries: Int = MAX_ENTRIES) {

    /** accessOrder=true：按访问顺序淘汰最久未用的条目。 */
    private val entries = LinkedHashMap<String, CxCourseCacheEntry>(8, 0.75f, true)

    @Synchronized
    fun get(key: String): List<CxChapterContent>? = entries[key]?.groups

    /** 兼容旧调用：只写章节内容，不带刷课上下文。 */
    @Synchronized
    fun put(key: String, groups: List<CxChapterContent>) {
        put(key, groups, course = null)
    }

    @Synchronized
    fun put(
        key: String,
        groups: List<CxChapterContent>,
        course: CxStudyCourse?,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        entries[key] = CxCourseCacheEntry(groups, course, nowMs)
        while (entries.size > maxEntries) {
            val oldest = entries.keys.firstOrNull() ?: break
            entries.remove(oldest)
        }
    }

    /**
     * 取未过期条目；超过 [ttlMs] 视为未命中并移除。
     *
     * 刷课读取后应立即 [invalidate]（读取即消费），保证第二轮重扫与详情页再进入
     * 都拿到新数据，而不是一直吃同一条缓存。
     */
    @Synchronized
    fun getFresh(
        key: String,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = DEFAULT_TTL_MS,
    ): CxCourseCacheEntry? {
        val entry = entries[key] ?: return null
        if (nowMs - entry.savedAtMs > ttlMs) {
            entries.remove(key)
            return null
        }
        return entry
    }

    @Synchronized
    fun invalidate(key: String) {
        entries.remove(key)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun size(): Int = entries.size

    companion object {
        /** 批量刷课最多 8 门并发，缓存容量与之对齐。 */
        const val MAX_ENTRIES = 8

        /** 详情页结果对刷课可复用的有效期。 */
        const val DEFAULT_TTL_MS = 10 * 60 * 1000L

        /** 进程内共享的缓存实例。 */
        val shared = CxCourseCache()

        /** 缓存键：会话指纹 + courseId + clazzId。指纹只用 hashCode，不保留 Cookie 明文。 */
        fun keyOf(session: CxSession, course: CxCourse): String {
            val sessionKey = session.cookies.entries
                .sortedBy { it.key }
                .joinToString("&") { "${it.key}=${it.value}" }
                .hashCode()
            return "$sessionKey:${course.courseId}:${course.clazzId}"
        }
    }
}
