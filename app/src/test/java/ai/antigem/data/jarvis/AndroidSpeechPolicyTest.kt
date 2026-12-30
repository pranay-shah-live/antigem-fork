package ai.antigem.data.jarvis

import ai.antigem.data.jarvis.AndroidSpeechTranscriber.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun onlyWakeAndFollowUpRequestSegmentsOnAndroid13OrLater() {
        assertEquals(0, Mode.DICTATION.segmentLengthMs(37))
        assertEquals(0, Mode.WAKE_PHRASE.segmentLengthMs(32))
        assertEquals(0, Mode.FOLLOW_UP.segmentLengthMs(32))
        assertEquals(300_000, Mode.WAKE_PHRASE.segmentLengthMs(33))
        assertEquals(30_000, Mode.FOLLOW_UP.segmentLengthMs(33))
    }

    @Test
    fun multipleSegmentsCommitOnceAndLeaveTheRequestOpen() {
        val segments = SpeechSegments(300_000)
        assertEquals("turn on", segments.segment("turn on", "turn"))
        assertEquals("the light", segments.segment("", "the light"))
        assertTrue(segments.delivered)
        segments.ended(10_000)
        assertEquals(300_000, segments.minimumMs)
        segments.begin()
        assertFalse(segments.delivered)
    }

    @Test
    fun fullSessionResultCannotRepeatCommittedSegments() {
        val segments = SpeechSegments(30_000)
        segments.segment("lights", "")
        assertEquals("", segments.fullResult("lights", ""))
        assertEquals(0, segments.minimumMs)
        segments.begin()
        assertEquals("lights", segments.fullResult("lights", ""))
    }

    @Test
    fun ignoredOrRejectedRequestFallsBackOnceForThisCapture() {
        val ignored = SpeechSegments(300_000)
        assertEquals("hello", ignored.fullResult("hello", "hel"))
        ignored.begin()
        assertEquals(0, ignored.minimumMs)
        assertEquals("", ignored.segment("late callback", ""))

        val rejected = SpeechSegments(30_000)
        assertTrue(rejected.fallBack())
        rejected.begin()
        assertFalse(rejected.fallBack())
        assertEquals("partial", rejected.fullResult("", "partial"))
        assertFalse(SpeechSegments(0).fallBack())
    }

    @Test
    fun shortSilenceFallsBackButNormalSilentSessionCanReopen() {
        val segments = SpeechSegments(300_000)
        segments.ended(300_000)
        assertEquals(300_000, segments.minimumMs)
        segments.begin()
        segments.ended(5000)
        assertEquals(0, segments.minimumMs)
    }

    @Test
    fun wakeCommandCanSpanSegmentsWithoutKeepingSpeechBeforeThePhrase() {
        val wake = WakePhraseCapture(Regex("hey jarvis"))
        wake.heard("unrelated words", true, 0)
        assertNull(wake.settled(2000, 90_000))
        wake.heard("other words hey jarvis, open", true, 3000)
        wake.heard("my", false, 3500)
        wake.heard("my project", true, 4000)
        assertNull(wake.settled(5299, 90_000))
        assertEquals("open my project", wake.settled(5300, 90_000))
    }

    @Test
    fun correctedPartialDoesNotWakeAndPhraseAloneOpensListening() {
        val wake = WakePhraseCapture(Regex("hey jarvis"))
        wake.heard("hey jarvis", false, 0)
        wake.heard("hey james", true, 100)
        assertNull(wake.settled(1500, 90_000))
        wake.heard("hey jarvis", true, 2000)
        assertEquals("", wake.settled(3300, 90_000))
    }

    @Test
    fun continuousSpeechAfterAnAccidentalWakeCannotBuildAnUnlimitedCommand() {
        val wake = WakePhraseCapture(Regex("hey jarvis"))
        wake.heard("hey jarvis", true, 0)
        for (second in 1..15) {
            wake.heard("background speech", true, second * 1000L)
            assertNull(wake.settled(second * 1000L, 15_000))
        }
        assertNull(wake.settled(17_000, 15_000))
        wake.heard("hey jarvis stop", true, 18_000)
        assertEquals("stop", wake.settled(19_300, 15_000))
    }
}
