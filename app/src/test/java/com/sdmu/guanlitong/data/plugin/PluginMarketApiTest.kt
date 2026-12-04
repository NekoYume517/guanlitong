package com.sdmu.guanlitong.data.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginMarketApiTest {

    @Test
    fun parseSearchReadsRepositoriesAndSkipsMalformed() {
        val json = """
            {
              "items": [
                {
                  "name": "zkz-zw",
                  "description": "PDF 防加价",
                  "stargazers_count": 12,
                  "default_branch": "main",
                  "html_url": "https://github.com/a/zkz-zw",
                  "owner": {"login": "a"}
                },
                {"name": "", "owner": {"login": "b"}},
                {"description": "no owner"}
              ]
            }
        """.trimIndent()
        val repos = PluginMarketApi.parseSearch(json)
        assertEquals(1, repos.size)
        assertEquals("a/zkz-zw", repos[0].fullName)
        assertEquals("PDF 防加价", repos[0].description)
        assertEquals(12, repos[0].stars)
        assertEquals("main", repos[0].defaultBranch)
    }

    @Test
    fun parseLatestReleasePicksLargestGytAsset() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/a/p/releases/tag/v1.2.0",
              "assets": [
                {"name": "readme.md", "size": 999999, "browser_download_url": "https://x/readme.md"},
                {"name": "p.gyt", "size": 100, "browser_download_url": "https://x/p-small.gyt"},
                {"name": "p-full.gyt", "size": 4096, "browser_download_url": "https://x/p-full.gyt"}
              ]
            }
        """.trimIndent()
        val release = PluginMarketApi.parseLatestRelease(json)
        assertEquals("v1.2.0", release.tag)
        assertEquals("p-full.gyt", release.assetName)
        assertEquals(4096L, release.sizeBytes)
        assertEquals("https://x/p-full.gyt", release.gytUrl)
    }

    @Test(expected = PluginMarketException::class)
    fun parseLatestReleaseFailsWhenNoGyt() {
        val json = """{"tag_name":"v1","assets":[{"name":"a.zip","size":10}]}"""
        PluginMarketApi.parseLatestRelease(json)
    }

    @Test
    fun parseLatestReleaseTreatsGytCaseInsensitive() {
        val json = """{"tag_name":"v2","assets":[{"name":"PLUGIN.GYT","size":88,"browser_download_url":"u"}]}"""
        val release = PluginMarketApi.parseLatestRelease(json)
        assertEquals("PLUGIN.GYT", release.assetName)
        assertTrue(release.gytUrl == "u")
    }
}
