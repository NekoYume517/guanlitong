package com.sdmu.guanlitong.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** 宫格列数与单元格宽度的纯计算；覆盖分栏右栏与全部平铺两种宽度。 */
class FeatureGridMetricsTest {

    @Test fun narrowPaneUsesThreeColumnsAndWidePageUsesFour() {
        assertEquals(3, FeatureGridMetrics.gridColumns(200f))
        assertEquals(3, FeatureGridMetrics.gridColumns(259.9f))
        assertEquals(4, FeatureGridMetrics.gridColumns(260f))
        assertEquals(4, FeatureGridMetrics.gridColumns(360f))
    }

    @Test fun cellWidthSplitsAvailableWidthEvenly() {
        // 4 列 360dp：3 条 8dp 间距。
        assertEquals(84f, FeatureGridMetrics.cellWidthDp(360f, 4), 0.01f)
        // 3 列 200dp：2 条 8dp 间距。
        assertEquals(61.333f, FeatureGridMetrics.cellWidthDp(200f, 3), 0.01f)
        // 宽度不足时不为负。
        assertEquals(0f, FeatureGridMetrics.cellWidthDp(4f, 4), 0.01f)
        assertEquals(0f, FeatureGridMetrics.cellWidthDp(200f, 0), 0.01f)
    }

    @Test fun multiLayoutColumnsFollowTheMainLayoutNotTheWidth() {
        // 分栏右栏无论多宽都是 1 列全宽卡片。
        assertEquals(1, FeatureGridMetrics.multiColumns(FeatureLayoutMode.Split))
        // 全部平铺是 2 列，窄屏也不改。
        assertEquals(2, FeatureGridMetrics.multiColumns(FeatureLayoutMode.Stacked))
    }

    @Test fun tileIconNeverExceedsItsCell() {
        // 宽列仍是 52dp。
        assertEquals(52f, FeatureGridMetrics.tileIconSizeDp(84f), 0.01f)
        // 分栏下的 cell 约 61dp：取 74%。
        assertEquals(45.14f, FeatureGridMetrics.tileIconSizeDp(61f), 0.01f)
        // 极窄时按 74% 继续缩小，始终不溢出单元格。
        assertEquals(14.8f, FeatureGridMetrics.tileIconSizeDp(20f), 0.01f)
        assertEquals(0f, FeatureGridMetrics.tileIconSizeDp(0f), 0.01f)
    }
}
