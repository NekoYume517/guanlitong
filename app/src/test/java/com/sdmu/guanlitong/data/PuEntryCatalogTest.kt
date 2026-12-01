package com.sdmu.guanlitong.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二课堂入口收敛：保留前四个业务入口，二维码相关改为「签到员扫码 + 二维码签到」。
 */
class PuEntryCatalogTest {

    private val pu = FeatureCatalog.features.filter { it.serviceId == "pu" }

    @Test
    fun `第二课堂共六个入口`() {
        assertEquals(6, pu.size)
        assertEquals(
            listOf(
                "pu.activities",
                "pu.mine",
                "pu.credit",
                "pu.friends",
                "pu.scan",
                "pu.personalcode",
            ),
            pu.map { it.id },
        )
    }

    @Test
    fun `末两位是签到员扫码与二维码签到`() {
        assertEquals(listOf("签到员扫码", "二维码签到"), pu.takeLast(2).map { it.title })
        assertEquals(
            listOf(PuPage.Scan, PuPage.PersonalCode),
            pu.takeLast(2).map { (it.action as FeatureAction.Pu).page },
        )
    }

    @Test
    fun `主办方签到码入口已移除`() {
        assertTrue(FeatureCatalog.features.none { it.id == "pu.signcode" })
    }
}
