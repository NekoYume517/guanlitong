package com.sdmu.guanlitong.data.zhs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 见面课缓存 key 必须按账号隔离；空账号回退 anonymous，不能串到登录账号。 */
class ZhsMeetStoreKeyTest {

    @Test
    fun itemsKeyDiffersByAccount() {
        assertNotEquals(
            ZhsMeetStore.itemsKey("alice", 1L),
            ZhsMeetStore.itemsKey("bob", 1L),
        )
        assertEquals("items_alice_1", ZhsMeetStore.itemsKey("alice", 1L))
    }

    @Test
    fun doneKeyDiffersByAccount() {
        assertNotEquals(
            ZhsMeetStore.doneKey("alice", 9L),
            ZhsMeetStore.doneKey("bob", 9L),
        )
        assertEquals("done_alice_9", ZhsMeetStore.doneKey("alice", 9L))
    }

    @Test
    fun blankAccountFallsBackToAnonymous() {
        listOf(null, "", "   ").forEach { account ->
            assertEquals("items_anonymous_7", ZhsMeetStore.itemsKey(account, 7L))
            assertEquals("done_anonymous_8", ZhsMeetStore.doneKey(account, 8L))
        }
    }

    @Test
    fun accountIsTrimmed() {
        assertEquals("items_alice_3", ZhsMeetStore.itemsKey("  alice  ", 3L))
    }
}
