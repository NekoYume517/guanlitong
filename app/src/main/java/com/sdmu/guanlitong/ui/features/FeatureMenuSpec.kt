package com.sdmu.guanlitong.ui.features

/** 长按来源决定菜单动作和浮层内容；不把这两种布局的最近使用混为一类。 */
internal enum class FeatureMenuSource {
    Normal,
    Favorite,
    RecentTab,
    RecentStacked,
}

/** 两种最近使用布局都必须可移除，但只有全宽行 Tab 使用行形浮层。 */
internal data class FeatureMenuSpec(
    val showRemoveRecent: Boolean,
    val useRecentRow: Boolean,
)

internal fun featureMenuSpec(source: FeatureMenuSource): FeatureMenuSpec = when (source) {
    FeatureMenuSource.Normal,
    FeatureMenuSource.Favorite -> FeatureMenuSpec(showRemoveRecent = false, useRecentRow = false)
    FeatureMenuSource.RecentTab -> FeatureMenuSpec(showRemoveRecent = true, useRecentRow = true)
    FeatureMenuSource.RecentStacked -> FeatureMenuSpec(showRemoveRecent = true, useRecentRow = false)
}
