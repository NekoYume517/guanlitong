package com.sdmu.guanlitong.data.refresh

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthRefreshPolicyTest {

    @Test fun `fresh page without relogin does not force`() {
        assertFalse(AuthRefreshPolicy.shouldForce(0, 0))
    }

    @Test fun `first page entry after relogin forces once`() {
        assertTrue(AuthRefreshPolicy.shouldForce(0, 1))
        assertFalse(AuthRefreshPolicy.shouldForce(1, 1))
    }

    @Test fun `generation change while page is open forces once`() {
        assertTrue(AuthRefreshPolicy.shouldForce(1, 2))
        assertFalse(AuthRefreshPolicy.shouldForce(2, 2))
    }

    @Test fun `reentering after handled generation does not force`() {
        assertFalse(AuthRefreshPolicy.shouldForce(2, 2))
    }

    @Test fun `tracker consumes a generation only once across page recreation`() {
        val tracker = AuthGenerationTracker()
        assertFalse(tracker.consume(0))
        assertTrue(tracker.consume(3))
        assertFalse(tracker.consume(3))
        assertTrue(tracker.consume(4))
        assertFalse(tracker.consume(4))
    }
}
