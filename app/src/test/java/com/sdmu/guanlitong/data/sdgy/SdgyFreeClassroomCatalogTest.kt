package com.sdmu.guanlitong.data.sdgy

import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.SdgyPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SdgyFreeClassroomCatalogTest {
    @Test fun fallbackAndServerEntriesShareOneStableFeature() {
        val fallback = SdgyAppCatalog.fallback().flatMap { it.apps }.single { it.id == "common_freeclassroom" }
        val server = SdgyAppCatalog.parse("""
            {"code":"0","data":[{"YYFL":"学习","DATA":[{"YYID":"random-server-id","YYMC":"空闲教室","URL":"server-url","TB":"","BZ":"","LX":"2"}]}]}
        """.trimIndent()).single().apps.single()
        assertEquals(SdgyPage.FreeClassroom, fallback.resolvedNativePage)
        assertEquals(SdgyPage.FreeClassroom, server.resolvedNativePage)
        assertEquals("sdgy.app.common_freeclassroom", FeatureCatalog.sdgyApp(fallback).id)
        assertEquals("sdgy.app.common_freeclassroom", FeatureCatalog.sdgyApp(server).id)
    }

    @Test fun legacyAliasAlsoOpensNativeWithoutAddingCatalogItem() {
        val alias = SdgyAppEntry("native_freeclassroom", "空闲教室", "2", "legacy-url", "")
        assertEquals(SdgyPage.FreeClassroom, alias.resolvedNativePage)
        val groups = SdgyAppCatalog.parse("""
            {"code":"0","data":[{"YYFL":"学习","DATA":[{"YYID":"random-server-id","YYMC":"空闲教室","URL":"server-url","TB":"","BZ":"","LX":"2"}]}]}
        """.trimIndent())
        assertEquals(1, groups.flatMap { it.apps }.count { it.resolvedNativePage == SdgyPage.FreeClassroom })
        assertNull(SdgyAppEntry("another-id", "成绩查询", "2", "", "").resolvedNativePage)
    }
}
