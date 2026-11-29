package com.sdmu.guanlitong.ui.features

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureMenuSpecTest {
    @Test
    fun `最近使用页和全部平铺都提供移除动作`() {
        assertTrue(featureMenuSpec(FeatureMenuSource.RecentTab).showRemoveRecent)
        assertTrue(featureMenuSpec(FeatureMenuSource.RecentStacked).showRemoveRecent)
    }

    @Test
    fun `只有全宽最近使用页使用行形浮层`() {
        assertTrue(featureMenuSpec(FeatureMenuSource.RecentTab).useRecentRow)
        assertFalse(featureMenuSpec(FeatureMenuSource.RecentStacked).useRecentRow)
        assertFalse(featureMenuSpec(FeatureMenuSource.Normal).useRecentRow)
        assertFalse(featureMenuSpec(FeatureMenuSource.Favorite).useRecentRow)
    }

    @Test
    fun `普通和收藏分组没有移除动作`() {
        assertFalse(featureMenuSpec(FeatureMenuSource.Normal).showRemoveRecent)
        assertFalse(featureMenuSpec(FeatureMenuSource.Favorite).showRemoveRecent)
    }
}
