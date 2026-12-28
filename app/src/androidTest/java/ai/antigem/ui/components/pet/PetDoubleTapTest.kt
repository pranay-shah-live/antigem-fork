package ai.antigem.ui.components.pet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PetDoubleTapTest {
    @Test fun oldChoicesAndExplicitJarvisChoiceSurviveReload() {
        val actions = listOf(PetSettings.TAP_NOTHING, PetSettings.TAP_FLOAT, PetSettings.TAP_APP, PetSettings.TAP_JARVIS)
        for (action in actions) {
            val saved = PetSettings(outside = true, outsideDoubleTap = action).toJson()
            val restored = PetSettings.fromJson(saved)
            assertTrue(restored.outside)
            assertEquals(action, restored.outsideDoubleTap)
        }
    }

    @Test fun missingOrInvalidActionsKeepTheSpinAndOtherSettings() {
        assertEquals(PetSettings.TAP_NOTHING, PetSettings.fromJson("{}").outsideDoubleTap)
        for (invalid in listOf("-1", "4", "3.5", "4294967299", "null", "true")) {
            val restored = PetSettings.fromJson("""{"outside":true,"outsideTap":$invalid}""")
            assertTrue(restored.outside)
            assertEquals(PetSettings.TAP_NOTHING, restored.outsideDoubleTap)
        }
    }
}
