package com.sdmu.guanlitong.data.update

import com.sdmu.guanlitong.ui.update.shouldPromptAutoUpdate
import com.sdmu.guanlitong.ui.update.updateCheckFailureMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * 更新检查的纯 JVM 测试：版本比较、失败分类、文案与自动弹窗节流。
 * 不访问网络，也不依赖 Android 框架。
 */
class UpdateClientTest {

    @Test
    fun versionComparisonIsNumericPerSegment() {
        assertTrue(UpdateClient.compareVersions("1.2.10", "1.2.9") > 0)
        assertTrue(UpdateClient.compareVersions("1.3", "1.2.99") > 0)
        assertEquals(0, UpdateClient.compareVersions("1.2.3", "1.2.3"))
        assertTrue(UpdateClient.compareVersions("1.2.3", "1.2") > 0)
    }

    @Test
    fun versionComparisonIgnoresVprefix() {
        assertEquals(0, UpdateClient.compareVersions("v1.2.10", "1.2.10"))
        assertTrue(UpdateClient.compareVersions("V1.3.0", "1.2.99") > 0)
        assertTrue(UpdateClient.isNewer("v1.2.10", "1.2.9"))
        assertFalse(UpdateClient.isNewer("v1.2.9", "1.2.9"))
    }

    @Test
    fun rateLimited403IsRecognizedByRemainingHeader() {
        assertEquals(
            UpdateCheckError.RATE_LIMIT,
            UpdateClient.errorKindForHttp(403, "0"),
        )
        assertEquals(
            UpdateCheckError.RATE_LIMIT,
            UpdateClient.errorKindForHttp(403, " 0 "),
        )
        // 403 但额度未耗尽时只是普通 HTTP 失败，不能误报限流。
        assertEquals(UpdateCheckError.HTTP, UpdateClient.errorKindForHttp(403, "12"))
        assertEquals(UpdateCheckError.HTTP, UpdateClient.errorKindForHttp(403, null))
        assertEquals(UpdateCheckError.RATE_LIMIT, UpdateClient.errorKindForHttp(429, null))
    }

    @Test
    fun httpStatusMapsToNoReleaseAndGenericHttp() {
        assertEquals(UpdateCheckError.NO_RELEASE, UpdateClient.errorKindForHttp(404, null))
        assertEquals(UpdateCheckError.HTTP, UpdateClient.errorKindForHttp(500, null))
        assertNull(UpdateClient.errorKindForHttp(200, "60"))
    }

    @Test
    fun throwablesAreClassifiedByCause() {
        assertEquals(UpdateCheckError.TIMEOUT, UpdateClient.classifyFailure(SocketTimeoutException()))
        assertEquals(UpdateCheckError.TIMEOUT, UpdateClient.classifyFailure(InterruptedIOException()))
        assertEquals(UpdateCheckError.NETWORK, UpdateClient.classifyFailure(UnknownHostException()))
        assertEquals(UpdateCheckError.NETWORK, UpdateClient.classifyFailure(IOException("broken pipe")))
        assertEquals(UpdateCheckError.HTTP, UpdateClient.classifyFailure(IllegalStateException("bad json")))
    }

    @Test
    fun failureMessagesAreReadablePerKind() {
        assertEquals("连不上 GitHub，请检查网络", updateCheckFailureMessage(UpdateCheckError.NETWORK))
        assertEquals("请求超时，请稍后重试", updateCheckFailureMessage(UpdateCheckError.TIMEOUT))
        assertEquals("GitHub 接口限流，请稍后再试", updateCheckFailureMessage(UpdateCheckError.RATE_LIMIT))
        assertEquals("GitHub 返回异常，请稍后重试", updateCheckFailureMessage(UpdateCheckError.HTTP))
        assertEquals("还没有可安装的版本", updateCheckFailureMessage(UpdateCheckError.NO_RELEASE))
    }

    @Test
    fun autoPromptIsSkippedAfterUserDismissesThatVersion() {
        assertTrue(shouldPromptAutoUpdate("1.2.3", dismissedVersion = null))
        assertTrue(shouldPromptAutoUpdate("1.2.4", dismissedVersion = "1.2.3"))
        assertFalse(shouldPromptAutoUpdate("1.2.3", dismissedVersion = "1.2.3"))
    }

    @Test
    fun autoCheckThrottlesForTwelveHours() {
        val interval = UpdatePrefs.INTERVAL_MS
        assertEquals(12L * 60 * 60 * 1000, interval)
        assertTrue(UpdatePrefs.isDue(lastCheckMs = 0L, nowMs = 1_000L))
        assertFalse(UpdatePrefs.isDue(lastCheckMs = 1_000L, nowMs = 1_000L + interval))
        assertTrue(UpdatePrefs.isDue(lastCheckMs = 1_000L, nowMs = 1_000L + interval + 1))
    }
}
