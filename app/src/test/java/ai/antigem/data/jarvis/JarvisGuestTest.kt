package ai.antigem.data.jarvis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The "/jarvis …" trigger: what counts as the command, and what the question is. */
class JarvisGuestTest {

    @Test
    fun theQuestionIsWhatFollowsTheWord() {
        assertEquals("what is running?", JarvisGuest.parse("/jarvis what is running?"))
        assertEquals("do it", JarvisGuest.parse("  /JARVIS   do it  "))
        assertEquals("build the release and tell me when it is done", JarvisGuest.parse("/jarvis build the release and tell me when it is done"))
    }

    @Test
    fun theWordOnItsOwnAsksForHelp() {
        assertEquals("", JarvisGuest.parse("/jarvis"))
        assertEquals("", JarvisGuest.parse("  /jarvis  "))
    }

    @Test
    fun anythingElseIsAPlainMessage() {
        assertNull(JarvisGuest.parse("hello"))
        assertNull(JarvisGuest.parse("jarvis what is running?"))
        assertNull(JarvisGuest.parse("/jarvisx"))
        assertNull(JarvisGuest.parse("/jarvisstop"))
        assertNull(JarvisGuest.parse(""))
    }

    @Test
    fun aGuestKeyBelongsToItsChatAndIsNeverAJarvisChat() {
        val key = JarvisManagers.guestKey("abc123")
        assertEquals("guest:abc123", key)
        assertEquals("abc123", JarvisManagers.guestChatId(key))
        assertEquals(true, JarvisManagers.isGuest(key))
        assertEquals(false, JarvisManagers.isGuest("abc123"))
        assertEquals(false, JarvisManagers.isGuest(JarvisManagers.VOICE))
        assertNull(JarvisManagers.guestChatId("abc123"))
    }
}