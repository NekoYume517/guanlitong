package com.sdmu.guanlitong.data

/**
 * 宫格/方格的列数与单元格宽度。
 *
 * 分栏布局的右栏只有 200dp 左右，固定 4 列会让 52dp 的图标底溢出单元格，
 * 所以窄于 260dp 时降到 3 列；单元格始终按列数均分，不因功能少而拉宽。
 */
object FeatureGridMetrics {

    /** 窄于这个宽度就只排 3 列。 */
    const val NARROW_WIDTH_DP = 260f

    const val SPACING_DP = 8f
    const val MAX_COLUMNS = 4
    const val MIN_COLUMNS = 3

    fun gridColumns(availableWidthDp: Float): Int =
        if (availableWidthDp < NARROW_WIDTH_DP) MIN_COLUMNS else MAX_COLUMNS

    /** 均分可用宽度：(总宽 − 间距) / 列数；宽度不足时返回 0，不产生负数。 */
    fun cellWidthDp(availableWidthDp: Float, columns: Int): Float {
        if (columns <= 0) return 0f
        val width = (availableWidthDp - SPACING_DP * (columns - 1)) / columns
        return width.coerceAtLeast(0f)
    }

    /**
     * 多列布局的列数只看主布局，不看宽度：
     * 分栏右栏是 1 列全宽卡片，全部平铺是 2 列。窄屏不能把分栏变成别的列数。
     */
    fun multiColumns(layout: FeatureLayoutMode): Int = when (layout) {
        FeatureLayoutMode.Split -> 1
        FeatureLayoutMode.Stacked -> 2
    }

    /** 图标底：不超过 52dp，也不超过单元格的 74%；极窄时先保证不溢出单元格，宁可小于 40dp。 */
    fun tileIconSizeDp(cellWidthDp: Float): Float {
        val preferred = minOf(52f, cellWidthDp * 0.74f)
        // 极窄时宁可小于 40dp，也不能让图标底溢出单元格。
        return preferred.coerceAtMost(cellWidthDp).coerceAtLeast(0f)
    }
}
