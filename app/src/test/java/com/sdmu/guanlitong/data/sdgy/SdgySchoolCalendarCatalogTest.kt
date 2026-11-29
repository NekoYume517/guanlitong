package com.sdmu.guanlitong.data.sdgy

import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.SdgyPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 校历沿用官方条目，只把打开方式换成原生页，不新增目录项。 */
class SdgySchoolCalendarCatalogTest {
    @Test fun fallbackAndServerEntriesShareOneStableFeature() {
        val fallback = SdgyAppCatalog.fallback().flatMap { it.apps }.single { it.name == "校历" }
        val server = SdgyAppCatalog.parse("""
            {"code":"0","data":[{"YYFL":"轻松校园","DATA":[{"YYID":"random-server-id","YYMC":"校历","URL":"server-url","TB":"","BZ":"","LX":"2"}]}]}
        """.trimIndent()).single().apps.single()
        assertEquals(SdgyPage.SchoolCalendar, fallback.resolvedNativePage)
        assertEquals(SdgyPage.SchoolCalendar, server.resolvedNativePage)
        assertEquals("sdgy.app.schoolCalendar", FeatureCatalog.sdgyApp(fallback).id)
        assertEquals("sdgy.app.schoolCalendar", FeatureCatalog.sdgyApp(server).id)
    }

    @Test fun legacyAliasAlsoOpensNativeWithoutAddingCatalogItem() {
        val alias = SdgyAppEntry("native_schoolcalendar", "校历", "2", "legacy-url", "")
        assertEquals(SdgyPage.SchoolCalendar, alias.resolvedNativePage)
        val groups = SdgyAppCatalog.parse("""
            {"code":"0","data":[{"YYFL":"轻松校园","DATA":[{"YYID":"random-server-id","YYMC":"校历","URL":"server-url","TB":"","BZ":"","LX":"2"}]}]}
        """.trimIndent())
        assertEquals(1, groups.flatMap { it.apps }.count { it.resolvedNativePage == SdgyPage.SchoolCalendar })
        assertNull(SdgyAppEntry("another-id", "校园新闻", "4", "https://example.invalid", "").resolvedNativePage)
    }
}
