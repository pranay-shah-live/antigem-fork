package ai.antigem.data.jarvis

import ai.antigem.data.jarvis.JarvisController.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

class JarvisHeadsetTest {
    @Test
    fun doubleTapWakesOnlyWhileIdle() {
        assertEquals(HeadsetAction.IGNORE, headsetAction(2, Phase.OFF))
        assertEquals(HeadsetAction.WAKE, headsetAction(2, Phase.IDLE))
        for (phase in listOf(Phase.LISTENING, Phase.THINKING, Phase.SPEAKING)) {
            assertEquals(HeadsetAction.STOP, headsetAction(2, phase))
        }
    }

    @Test
    fun singlePressStillTalksOrSends() {
        assertEquals(HeadsetAction.TALK_OR_SEND, headsetAction(1, Phase.IDLE))
        assertEquals(HeadsetAction.TALK_OR_SEND, headsetAction(1, Phase.LISTENING))
        assertEquals(HeadsetAction.STOP, headsetAction(3, Phase.LISTENING))
    }
}
