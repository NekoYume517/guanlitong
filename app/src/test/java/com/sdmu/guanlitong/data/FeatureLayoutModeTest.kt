package com.sdmu.guanlitong.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** 主布局偏好迁移：旧 tabs 必须回退到全部平铺，不允许再打开已删除的顶部 tab 布局。 */
class FeatureLayoutModeTest {

    @Test fun missingUnknownAndLegacyTabsFallBackToStacked() {
        assertEquals(FeatureLayoutMode.Stacked, FeatureLayoutMode.fromKey(null))
        assertEquals(FeatureLayoutMode.Stacked, FeatureLayoutMode.fromKey(""))
        assertEquals(FeatureLayoutMode.Stacked, FeatureLayoutMode.fromKey("tabs"))
        assertEquals(FeatureLayoutMode.Stacked, FeatureLayoutMode.fromKey("unknown"))
        assertEquals(FeatureLayoutMode.Stacked, FeatureLayoutMode.fromKey("STACKED"))
    }

    @Test fun storedKeysMapToTheirLayouts() {
        assertEquals(FeatureLayoutMode.Stacked, FeatureLayoutMode.fromKey("stacked"))
        assertEquals(FeatureLayoutMode.Split, FeatureLayoutMode.fromKey("split"))
        assertEquals("stacked", FeatureLayoutMode.Stacked.key)
        assertEquals("split", FeatureLayoutMode.Split.key)
        assertEquals("feature_layout", FEATURE_LAYOUT_PREF_KEY)
    }

    @Test fun roundTripKeepsEachLayout() {
        FeatureLayoutMode.entries.forEach { mode ->
            assertEquals(mode, FeatureLayoutMode.fromKey(mode.key))
        }
    }
}
