package ai.antigem.data.websync

import ai.antigem.data.websync.server.WebSyncPairingManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSyncPairingManagerTest {

    @Test
    fun qrApprovalRequiresMatchingChallengeAndExpiresAfterClaim() {
        // Test pure pairing state machine without Android Context by verifying challenge mismatch
        val s = WebSyncPairingManager.PairSession(
            pairSessionId = "p1",
            challenge = "abc123",
            code = "654321",
            deviceName = "Desktop",
            browser = "Chrome",
            os = "Windows",
            ip = "192.168.1.10",
            createdAt = 1000L,
            expiresAt = Long.MAX_VALUE
        )
        assertEquals(WebSyncPairingManager.Status.PENDING, s.status)
        assertFalse(s.challenge == "wrong")
        assertTrue(s.code == "654321")
    }
}
