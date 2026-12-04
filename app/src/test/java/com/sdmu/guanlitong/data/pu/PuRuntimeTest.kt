package com.sdmu.guanlitong.data.pu

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 进程级登录态的变更通知：登录/换号/退出才自增，重复 bind 同一凭据保持安静。
 *
 * 页面靠 [PuRuntime.revision] 感知「别处登录」，重复自增会让已经稳定的
 * 页面反复重建凭据 store，所以这里重点验证「只在该变的时候变」。
 */
class PuRuntimeTest {

    @Before
    fun setUp() {
        PuRuntime.resetForTest()
    }

    @After
    fun tearDown() {
        PuRuntime.resetForTest()
    }

    @Test
    fun firstBindBumpsRevisionAndExposesToken() {
        val before = PuRuntime.revision.value
        PuRuntime.bind("A".repeat(32), "208791531159552")
        assertEquals(before + 1, PuRuntime.revision.value)
        assertEquals("A".repeat(32), PuRuntime.tokenOrNull())
        assertEquals("208791531159552", PuRuntime.goIdOrNull())
    }

    @Test
    fun rebindingSameCredentialsDoesNotBump() {
        PuRuntime.bind("A".repeat(32), "208791531159552")
        val afterFirst = PuRuntime.revision.value
        PuRuntime.bind("A".repeat(32), "208791531159552")
        assertEquals(afterFirst, PuRuntime.revision.value)
    }

    @Test
    fun switchingAccountBumpsRevision() {
        PuRuntime.bind("A".repeat(32), "208791531159552")
        val afterFirst = PuRuntime.revision.value
        PuRuntime.bind("B".repeat(32), "208791531159552")
        assertEquals(afterFirst + 1, PuRuntime.revision.value)
    }

    @Test
    fun unbindBumpsOnlyWhenThereWasALogin() {
        PuRuntime.unbind()
        assertEquals(0, PuRuntime.revision.value)

        PuRuntime.bind("A".repeat(32), "208791531159552")
        val loggedIn = PuRuntime.revision.value
        PuRuntime.unbind()
        assertEquals(loggedIn + 1, PuRuntime.revision.value)
        assertNull(PuRuntime.tokenOrNull())
        assertNull(PuRuntime.goIdOrNull())
    }
}
