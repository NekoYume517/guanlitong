package com.sdmu.guanlitong.ui.features

import com.sdmu.guanlitong.data.ServiceFeature

/** 功能搜索同时认中文名、说明和稳定 ID；不能只按页面当前分类过滤。 */
internal fun featureMatchesQuery(feature: ServiceFeature, serviceName: String, query: String): Boolean {
    val keyword = query.trim()
    if (keyword.isEmpty()) return false
    return sequenceOf(feature.title, feature.subtitle, feature.id, feature.serviceId, serviceName)
        .any { it.contains(keyword, ignoreCase = true) }
}
