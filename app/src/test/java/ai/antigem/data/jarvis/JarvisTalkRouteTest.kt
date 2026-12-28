package ai.antigem.data.jarvis

import org.junit.Assert.assertEquals
import org.junit.Test

class JarvisTalkRouteTest {
    private fun route(
        callActive: Boolean = false,
        attached: Boolean = true,
        voiceEnabled: Boolean = true,
        hasMic: Boolean = true,
        inApp: Boolean = false
    ) = jarvisTalkRoute(callActive, attached, voiceEnabled, hasMic, inApp)

    @Test fun restoredPetWaitsForPreferencesBeforeDecidingWhetherToOpenSettings() {
        assertEquals(JarvisTalkRoute.OPEN_APP, route(attached = false, voiceEnabled = false, hasMic = false))
        assertEquals(JarvisTalkRoute.SETTINGS, route(inApp = true, voiceEnabled = false, hasMic = false))
        assertEquals(JarvisTalkRoute.LISTEN_IN_APP, route(inApp = true))
    }

    @Test fun disabledVoiceGoesToSetupBeforeAskingForTheMicrophone() {
        assertEquals(JarvisTalkRoute.SETTINGS, route(voiceEnabled = false))
        assertEquals(JarvisTalkRoute.SETTINGS, route(voiceEnabled = false, hasMic = false))
    }

    @Test fun missingPermissionHandsOffOnceToTheInAppPermissionNotice() {
        assertEquals(JarvisTalkRoute.OPEN_APP, route(hasMic = false))
        assertEquals(JarvisTalkRoute.LISTEN_IN_APP, route(inApp = true, hasMic = false))
    }

    @Test fun aCallBlocksBothTheInitialTapAndDelayedDelivery() {
        assertEquals(JarvisTalkRoute.TALK_OUTSIDE, route())
        assertEquals(JarvisTalkRoute.CALL_ACTIVE, route(callActive = true))
        assertEquals(JarvisTalkRoute.CALL_ACTIVE, route(callActive = true, attached = false))
        assertEquals(JarvisTalkRoute.CALL_ACTIVE, route(callActive = true, inApp = true))
    }
}
