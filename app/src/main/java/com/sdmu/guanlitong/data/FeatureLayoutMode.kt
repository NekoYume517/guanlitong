package com.sdmu.guanlitong.data

/**
 * 「功能」页的主布局：一页平铺全部服务，或左侧竖栏 + 右侧内容的分栏。
 *
 * 旧版本还有顶部横向服务 tab 的 `tabs`，现已移除；
 * 迁移时 `tabs` 与未知值一律回到默认的全部平铺，不再打开旧布局。
 */
enum class FeatureLayoutMode(val key: String) {
    /** 全部平铺：收藏、最近使用和各服务分组排在同一页。 */
    Stacked("stacked"),

    /** 分栏：左侧垂直服务导航，右侧当前服务内容。 */
    Split("split"),
    ;

    companion object {
        fun fromKey(key: String?): FeatureLayoutMode = when (key) {
            Split.key -> Split
            // null、未知值、旧 tabs、旧 stacked 都落到默认平铺。
            else -> Stacked
        }
    }
}

/** 主布局偏好的存储键；旧值 tabs/stacked 由 [FeatureLayoutMode.fromKey] 迁移。 */
const val FEATURE_LAYOUT_PREF_KEY = "feature_layout"
