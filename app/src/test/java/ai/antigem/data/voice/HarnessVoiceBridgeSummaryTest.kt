package ai.antigem.data.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The readback is only ever the short reply meant for the user, never the model's reasoning. */
class HarnessVoiceBridgeSummaryTest {

    @Test
    fun reasoningThatMentionsTheVoiceTagIsNeverReadAloud() {
        val raw = """
            <details><summary>Thinking</summary>
            I should end with the <voice> tag containing the exact reply.
            </details>
            <!-- thought -->
            The user wants a short reply ending with the `<voice>` tag.
            <!-- /thought -->
            Hi there! I'm doing well.

            <voice>Hi there! I'm doing well.</voice>
        """.trimIndent()
        assertEquals("Hi there! I'm doing well.", HarnessVoiceBridge.toSpokenSummary(raw))
    }

    @Test
    fun thoughtsAreRemovedWhenThereIsNoVoiceBlock() {
        val raw = "<!-- thought -->\nChecking the battery level now.\n<!-- /thought -->\nYou have 65% battery left."
        assertEquals("You have 65% battery left.", HarnessVoiceBridge.toSpokenSummary(raw))
    }

    @Test
    fun anUnclosedVoiceTagIsJustNoise() {
        assertEquals("Hello!", HarnessVoiceBridge.toSpokenSummary("<voice>Hello!"))
    }

    @Test
    fun codeOnlyRepliesPointToTheChat() {
        assertEquals("Full details are in the chat.", HarnessVoiceBridge.toSpokenSummary("```kotlin\nfun x() = 1\n```"))
    }

    @Test
    fun longRepliesAreCapped() {
        val out = HarnessVoiceBridge.toSpokenSummary("a".repeat(400), maxChars = 100)
        assertTrue(out.length <= 100)
        assertTrue(out.endsWith("Full details are in the chat."))
    }

    @Test
    fun theReadbackMatchesEvenWhenNumbersAreSpelledOut() {
        assertTrue(HarnessVoiceBridge.matches("You have sixty-six percent battery left.", "You have 66% battery left."))
    }

    @Test
    fun aVoicePreambleDoesNotMatchTheReadback() {
        assertTrue(!HarnessVoiceBridge.matches("I see the readback is ready and will take a look.", "You have 66% battery left."))
    }
}
