package com.sdmu.guanlitong.ui.features

import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.ServiceCatalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureSearchTest {

    private val feature = FeatureCatalog.features.first { it.id == "jwxt.timetable" }
    private val serviceName = ServiceCatalog.byId(feature.serviceId)?.name.orEmpty()

    @Test fun chineseTitleFindsTimetable() {
        assertTrue(featureMatchesQuery(feature, serviceName, "课表"))
    }

    @Test fun stableIdAndServiceIdAreSearchable() {
        val sign = FeatureCatalog.features.first { it.id == "cx.sign" }
        assertTrue(featureMatchesQuery(sign, "学习通", "cx.sign"))
        assertTrue(featureMatchesQuery(sign, "学习通", "CX"))
    }

    @Test fun subtitleIsSearchable() {
        val feature = FeatureCatalog.features.first { it.subtitle.isNotBlank() }
        assertTrue(featureMatchesQuery(feature, serviceName, feature.subtitle.trim()))
    }

    @Test fun blankAndUnrelatedQueriesDoNotMatch() {
        assertFalse(featureMatchesQuery(feature, serviceName, "  "))
        assertFalse(featureMatchesQuery(feature, serviceName, "not-a-feature"))
    }
}
