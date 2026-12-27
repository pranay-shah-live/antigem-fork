package ai.antigem.data.jarvis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidSpeechPolicyTest {
    @Test
    fun removeNumberingExtensionsButKeepScriptAndRegion() {
        assertEquals("ar-EG", speechLanguageTag("ar-EG-u-nu-latn"))
        assertEquals("zh-Hant-TW", speechLanguageTag("zh_Hant_TW"))
        assertEquals("", speechLanguageTag(""))
    }

    @Test
    fun consecutiveFailuresShareOneBudgetUntilSpeechSucceeds() {
        val retries = SpeechRetries(wakePhrase = false)
        assertEquals(250L, retries.nextDelay(false, 5000))
        assertEquals(1200L, retries.nextDelay(true, 20))
        assertEquals(1000L, retries.nextDelay(false, 5000))
        assertNull(retries.nextDelay(true, 20))
        retries.reset()
        assertEquals(600L, retries.nextDelay(true, 20))
    }

    @Test
    fun wakePhraseToleratesSilenceButStopsOnRepeatedImmediateErrors() {
        val retries = SpeechRetries(wakePhrase = true)
        repeat(10) { assertEquals(250L, retries.nextDelay(false, 5000)) }
        repeat(2) { retries.nextDelay(false, 10) }
        assertNull(retries.nextDelay(false, 10))
    }
}
