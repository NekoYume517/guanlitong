package com.sdmu.guanlitong.data.cx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 旧项目 enc_utils.get_pos 的 Kotlin 移植：格式、非空、固定种子可复现。 */
class CxSelfTestPosTest {

    @Test
    fun posHasExpectedFormat() {
        val pos = CxSelfTestPos.getPos(
            uid = "405539101",
            qid = "890384149",
            random = Random(42),
            nowMs = 1_796_130_488_110,
        )
        assertTrue(pos.startsWith("pos="))
        assertTrue(
            "pos=$pos",
            Regex("""^pos=[0-9a-f]{20,40}&rd=[0-9.]+&value=\(\d+%7C\d+\)&qid=890384149&_edt=\d+$""")
                .matches(pos),
        )
    }

    @Test
    fun fixedSeedIsReproducible() {
        val first = CxSelfTestPos.getPos("405539101", "890384149", Random(7), 1_700_000_000_000)
        val second = CxSelfTestPos.getPos("405539101", "890384149", Random(7), 1_700_000_000_000)
        assertEquals(first, second)
        assertTrue(first.isNotBlank())
    }

    @Test
    fun emptyQidStillProducesNonEmptyPos() {
        val pos = CxSelfTestPos.getPos("405539101", "", Random(1), 1_700_000_000_000)
        assertTrue(pos.startsWith("pos="))
        assertTrue(pos.contains("&rd="))
    }
}