package com.sdmu.guanlitong.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 列表样式的默认值、解析和稳定的存储 key；不涉及界面。 */
class FeatureListStyleTest {

    @Test fun flowIsTheDefault() {
        assertEquals(FeatureListStyle.Flow, FeatureListStyle.fromKey(null))
        assertEquals(FeatureListStyle.Flow, FeatureListStyle.fromKey(""))
        assertEquals(FeatureListStyle.Flow, FeatureListStyle.fromKey("unknown-style"))
        assertEquals("flow", FeatureListStyle.Flow.key)
    }

    @Test fun everyStyleHasAStableKeyAndAReadableLabel() {
        assertEquals(
            listOf("grid", "square", "flow", "single", "multi"),
            FeatureListStyle.entries.map { it.key },
        )
        assertEquals(
            listOf("宫格布局", "方格布局", "流式布局", "垂直单列", "多列布局"),
            FeatureListStyle.entries.map { it.label },
        )
        assertEquals(5, FeatureListStyle.entries.map { it.key }.distinct().size)
        assertTrue(FeatureListStyle.entries.all { it.label.isNotBlank() })
    }

    @Test fun keysRoundTrip() {
        FeatureListStyle.entries.forEach { style ->
            assertEquals(style, FeatureListStyle.fromKey(style.key))
        }
        assertEquals("feature_list_style", FEATURE_LIST_STYLE_PREF_KEY)
    }
}
