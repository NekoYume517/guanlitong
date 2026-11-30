package com.sdmu.guanlitong.data.jwxt

import android.content.Context
import com.sdmu.guanlitong.data.SharedPrefsShelf

/**
 * 教学计划条目缓存：二级详情路由只带 planId，标题等展示字段从这里恢复，
 * 避免把整份计划对象放进路由或 SavedState。
 *
 * 缓存只是「上次看到的标题」，详情内容仍由 `fetchTeachingPlanDetail(planId)` 现取；
 * 取不到时详情页回退显示「教学计划」，不影响数据正确性。
 */
object JwxtTeachingPlanCache {

    private const val PREFS = "jwxt_teaching_plan_cache"

    @Volatile
    private var store: JwxtTeachingPlanCacheData? = null

    private fun store(context: Context): JwxtTeachingPlanCacheData =
        store ?: synchronized(this) {
            store ?: JwxtTeachingPlanCacheData(SharedPrefsShelf(context, PREFS)).also { store = it }
        }

    fun peek(context: Context, planId: String): TeachingPlanItem? =
        store(context).peek(planId)

    fun save(context: Context, plans: List<TeachingPlanItem>) = store(context).save(plans)

    fun clear(context: Context) = store(context).clear()
}

/** 缓存读写逻辑，脱离 Android 运行时，便于单测隔离与容错。 */
internal class JwxtTeachingPlanCacheData(
    private val shelf: com.sdmu.guanlitong.data.CacheShelf,
) {
    private val keyPrefix = "plan_"

    fun peek(planId: String): TeachingPlanItem? {
        if (planId.isBlank()) return null
        val raw = shelf.get(keyPrefix + planId) ?: return null
        val root = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return null
        if (root.optString("id") != planId) return null
        return TeachingPlanItem(
            id = planId,
            major = root.optString("major"),
            majorNo = root.optString("majorNo"),
            grade = root.optString("grade"),
            years = root.optString("years"),
            courseCount = root.optString("courseCount"),
            category = root.optString("category"),
        )
    }

    fun save(plans: List<TeachingPlanItem>) {
        plans.forEach { plan ->
            if (plan.id.isBlank()) return@forEach
            val root = org.json.JSONObject().apply {
                put("id", plan.id)
                put("major", plan.major)
                put("majorNo", plan.majorNo)
                put("grade", plan.grade)
                put("years", plan.years)
                put("courseCount", plan.courseCount)
                put("category", plan.category)
            }
            runCatching { shelf.put(keyPrefix + plan.id, root.toString()) }
        }
    }

    fun clear() = shelf.clear()
}
