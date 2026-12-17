package com.sdmu.guanlitong.data.dpxt

import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.SdgyPage
import com.sdmu.guanlitong.data.sdgy.SdgyAppCatalog
import com.sdmu.guanlitong.ui.navigation.Dest
import com.sdmu.guanlitong.ui.navigation.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** 督评页面注册链路：山管条目 → 稳定功能 → 原生路由；不连网。 */
class DpxtCatalogMappingTest {

    @Test fun officialDpxtEntryResolvesToNativePage() {
        val entry = SdgyAppCatalog.fallback()
            .flatMap { it.apps }
            .single { it.id == "dpxt" }
        assertEquals(SdgyPage.Dpxt, entry.resolvedNativePage)
        assertEquals(FeatureAction.Sdgy(SdgyPage.Dpxt), FeatureCatalog.sdgyApp(entry).action)
        // 原生页不重复补进「常用工具」。
        assertEquals(
            1,
            SdgyAppCatalog.fallback().flatMap { it.apps }
                .count { it.resolvedNativePage == SdgyPage.Dpxt },
        )
    }

    @Test fun featureEntryAndRouteAreRegistered() {
        val feature = FeatureCatalog.byId("sdgy.dpxt")
        assertNotNull(feature)
        assertEquals(FeatureAction.Sdgy(SdgyPage.Dpxt), feature!!.action)
        assertEquals(Routes.sdgy(SdgyPage.Dpxt), Routes.feature(feature))
        assertEquals(Dest.Sdgy(SdgyPage.Dpxt), Routes.decode(Routes.sdgy(SdgyPage.Dpxt)))
    }
}
