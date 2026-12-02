package com.sdmu.guanlitong.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 插件契约纯 JVM 测试：路由解析与 manifest 声明解析。 */
class PluginContractTest {

    @Test
    fun pluginRouteRoundTrips() {
        val route = PluginRoutes.page("demo-plugin", "main")
        assertEquals("plugin/demo-plugin/main", route)
        val parsed = PluginRoutes.parse(route)
        assertNotNull(parsed)
        assertEquals("demo-plugin", parsed?.pluginId)
        assertEquals("main", parsed?.pageId)
    }

    @Test
    fun pluginRouteRejectsUnsafeIds() {
        assertNull(PluginRoutes.parse("plugin/../main"))
        assertNull(PluginRoutes.parse("plugin/demo/"))
        assertNull(PluginRoutes.parse("plugin/demo/main/extra"))
        assertNull(PluginRoutes.parse("other/demo/main"))
        assertFalse(PluginRoutes.isValidId(""))
        assertFalse(PluginRoutes.isValidId("a/b"))
        assertTrue(PluginRoutes.isValidId("demo.main-1"))
    }

    @Test
    fun parsesManifestDeclarations() {
        val manifest = PluginManifestJson.parse(
            """
            {
              "id": "demo-plugin",
              "name": "示例",
              "version": 3,
              "apiVersion": 1,
              "entryClass": "com.demo.DemoModule",
              "pages": [
                { "id": "main", "title": "主页", "type": "native" },
                { "id": "web", "title": "网页", "type": "web", "webEntry": "index.html" }
              ],
              "entries": [
                { "id": "demo.main", "page": "main", "title": "入口", "service": "demo-plugin", "quick": true }
              ],
              "widgets": [
                { "key": "balance", "title": "余额", "sizes": ["small"], "desktopEnabled": false }
              ]
            }
            """.trimIndent()
        )

        assertEquals("demo-plugin", manifest.id)
        assertEquals(3, manifest.version)
        assertEquals(PluginPageType.NATIVE, manifest.pages[0].type)
        assertEquals(PluginPageType.WEB, manifest.pages[1].type)
        assertEquals("index.html", manifest.pages[1].webEntry)
        assertEquals("main", manifest.entries.single().pageId)
        assertEquals("demo-plugin", manifest.entries.single().serviceId)
        assertTrue(manifest.entries.single().quick)
        assertEquals(setOf("small"), manifest.widgets.single().sizes)
    }

    @Test
    fun versionConstraintsSupportRangeRegexAndArray() {
        val range = PluginManifest(
            id = "demo",
            name = "demo",
            version = 1,
            hostVersionConstraints = listOf("1-2"),
        )
        assertNull(PluginVersionMatcher.check(range, "1.6.1"))
        assertNull(PluginVersionMatcher.check(range, "2.0.1"))
        assertNotNull(PluginVersionMatcher.check(range, "3.0.0"))

        val regex = PluginManifest(
            id = "demo",
            name = "demo",
            version = 1,
            hostVersionConstraints = listOf("regex:^1\\.6\\.[0-9]+$"),
        )
        assertNull(PluginVersionMatcher.check(regex, "1.6.1"))
        assertNotNull(PluginVersionMatcher.check(regex, "1.7.0"))

        val array = PluginManifest(
            id = "demo",
            name = "demo",
            version = 1,
            hostVersionConstraints = listOf("^2\\.", "1-2"),
        )
        assertNull(PluginVersionMatcher.check(array, "1.6.1"))

        assertTrue(PluginVersionMatcher.matches(">=1.5", "1.6.1"))
        assertFalse(PluginVersionMatcher.matches("<1.5", "1.6.1"))
        assertTrue(PluginVersionMatcher.matches("1.5-1.7", "1.7.9"))
        assertFalse(PluginVersionMatcher.matches("1.5-1.7", "1.8.0"))
    }

    @Test
    fun parsesHostVersionsAndAccounts() {
        val manifest = PluginManifestJson.parse(
            """
            {
              "id": "demo",
              "name": "demo",
              "version": 1,
              "hostVersion": ["1-2", "regex:^3\\."],
              "accounts": [
                { "id": "demo.account", "title": "账号", "page": "main", "service": "demo" }
              ]
            }
            """.trimIndent()
        )
        assertEquals(listOf("1-2", "regex:^3\\."), manifest.hostVersionConstraints)
        assertEquals("main", manifest.accounts.single().pageId)
        assertEquals("demo", manifest.accounts.single().serviceId)
    }

    @Test
    fun dropsInvalidDeclarationsInsteadOfFailing() {
        val manifest = PluginManifestJson.parse(
            """
            {
              "id": "demo-plugin",
              "pages": [
                { "id": "../evil", "title": "坏页面" },
                { "id": "ok", "title": "好页面" }
              ],
              "entries": [
                { "id": "bad", "page": "missing", "title": "缺页面" }
              ]
            }
            """.trimIndent()
        )
        assertEquals(listOf("ok"), manifest.pages.map { it.id })
        assertEquals("missing", manifest.entries.single().pageId)
    }
}
