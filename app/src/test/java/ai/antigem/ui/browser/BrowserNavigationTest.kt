package ai.antigem.ui.browser

import ai.antigem.data.agent.agy.AgyWebLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserNavigationTest {
    @Test fun attachmentDefersToPostedNavigationAndSupersededLoadsDoNothing() {
        val tab = BrowserNavigation()
        val first = tab.reserve()
        assertTrue(tab.awaitingLoad)
        assertTrue(tab.claim(first))
        assertFalse(tab.claim(first))
        assertFalse(tab.awaitingLoad)

        val old = tab.reserve()
        val replacement = tab.reserve()
        assertFalse(tab.claim(old))
        assertTrue(tab.claim(replacement))
        val cancelled = tab.reserve()
        tab.cancel()
        assertFalse(tab.claim(cancelled))
    }

    @Test fun loginUrlsAreNeverRestoredOrShownInDiagnostics() {
        val base = "http://127.0.0.1:39411/"
        val code = "a".repeat(43)
        val agy = "${base}__antigem/login?t=$code"
        val oc = "http://127.2.1.1:9999/auth/connect/$code"
        assertTrue(AgyWebLink.valid(agy, 39411, 120))
        assertFalse(AgyWebLink.valid(agy, 39411, 0))
        assertFalse(AgyWebLink.valid(agy, 39412, 120))
        assertFalse(AgyWebLink.valid(agy.replace("127.0.0.1", "127.0.0.1.example"), 39411, 120))
        assertEquals(base, browserPublicText(agy))
        assertEquals("Error loading http://127.2.1.1:9999/", browserPublicText("Error loading $oc"))
        assertEquals("${base}c/abc", browserPublicText("${base}c/abc"))
        assertFalse(AgyWebLink(true, true, true, agy).toString().contains(code))
    }
}
