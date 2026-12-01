package com.sdmu.guanlitong.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WebView 导航分类：回调、平台原域与外部链接；纯 JVM，不联网。 */
class DeepSeekLoginUrlsTest {

    private val redirect = "http://127.0.0.1:53421/oauth/callback"

    @Test
    fun loopbackCallbackCarriesCodeAndState() {
        val target = DeepSeekLoginUrls.classify("$redirect?code=abc123&state=xyz789", redirect)
        assertEquals(DeepSeekLoginUrl.Callback("abc123", "xyz789"), target)
    }

    @Test
    fun callbackDecodesQueryValues() {
        val target = DeepSeekLoginUrls.classify(
            "$redirect?code=a%2Bb&state=s%20x",
            redirect,
        )
        assertEquals(DeepSeekLoginUrl.Callback("a+b", "s x"), target)
    }

    @Test
    fun platformHostStaysInWebView() {
        assertTrue(
            DeepSeekLoginUrls.classify(
                "https://platform.deepseek.com/auth-api/v0/dsh/authorize?x=1",
                redirect,
            ) is DeepSeekLoginUrl.InApp,
        )
    }

    @Test
    fun otherHostsAndSchemesAreExternal() {
        assertTrue(
            DeepSeekLoginUrls.classify("https://passport.deepseek.com/", redirect)
                is DeepSeekLoginUrl.External,
        )
        assertTrue(
            DeepSeekLoginUrls.classify("https://example.com/help", redirect)
                is DeepSeekLoginUrl.External,
        )
        assertTrue(
            DeepSeekLoginUrls.classify("intent://scan/#Intent;scheme=zxing;end", redirect)
                is DeepSeekLoginUrl.External,
        )
    }

    @Test
    fun lookalikeCallbackPathIsNotAccepted() {
        assertTrue(
            DeepSeekLoginUrls.classify("$redirect/evil?code=x&state=y", redirect)
                is DeepSeekLoginUrl.External,
        )
    }

    @Test
    fun blankUrlIsExternal() {
        assertTrue(DeepSeekLoginUrls.classify("", redirect) is DeepSeekLoginUrl.External)
        assertTrue(DeepSeekLoginUrls.classify(null, redirect) is DeepSeekLoginUrl.External)
    }
}
