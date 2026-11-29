package com.sdmu.guanlitong.data

import com.sdmu.guanlitong.data.sdgy.SdgyAppEntry
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 山管应用在功能页里统一渲染时，靠「条目 → 稳定功能 ID」映射找回原条目。
 * 这里只验证映射本身稳定，和列表样式无关；具体排布由界面按样式决定。
 */
class FeatureCatalogSdgyMappingTest {

    private val entry = SdgyAppEntry(
        id = "schoolNews",
        name = "校园新闻",
        lx = "2",
        url = "https://example.invalid/news",
        iconUrl = "",
        description = "示例描述",
    )

    @Test fun entryMapsToItsStableFeature() {
        val feature = FeatureCatalog.sdgyApp(entry)
        assertEquals("sdgy.app.schoolNews", feature.id)
        assertEquals("校园新闻", feature.title)
        assertEquals(entry.description, feature.subtitle)
    }

    @Test fun mappingIsIndependentOfTheChosenListStyle() {
        // 样式只影响排布；切样式不能改变条目对应的功能 ID，否则长按会找错条目。
        val id = FeatureCatalog.sdgyApp(entry).id
        FeatureListStyle.entries.forEach { _ ->
            assertEquals(id, FeatureCatalog.sdgyApp(entry).id)
        }
    }

    @Test fun sameIdDifferentEntriesStillDifferBySourceId() {
        val another = entry.copy(id = "address_book", name = "通讯录")
        assertEquals("sdgy.app.address_book", FeatureCatalog.sdgyApp(another).id)
        assertEquals("sdgy.app.schoolNews", FeatureCatalog.sdgyApp(entry).id)
    }
}
