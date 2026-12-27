package ai.antigem.data.vscreen

import org.junit.Assert.assertEquals
import org.junit.Test

class VScreenHiddenTest {
    @Test
    fun fallbackNeverRequestsASeparateDisplayGroupOrOtherPrivilegedFlags() {
        with(VScreenHidden) {
            val base = FLAG_PUBLIC or FLAG_PRESENTATION or FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH or
                FLAG_ROTATES_WITH_CONTENT or FLAG_DESTROY_CONTENT_ON_REMOVAL
            for (sdk in 30..37) {
                val shared = if (sdk >= 33) base or FLAG_TOUCH_FEEDBACK_DISABLED else base
                assertEquals("fallback API $sdk", shared, displayFlags(false, sdk))
                var full = shared or FLAG_TRUSTED
                if (sdk >= 31) full = full or FLAG_OWN_DISPLAY_GROUP
                if (sdk >= 33) full = full or FLAG_ALWAYS_UNLOCKED
                if (sdk >= 34) full = full or FLAG_OWN_FOCUS or FLAG_DEVICE_DISPLAY_GROUP
                if (sdk >= 35) full = full or FLAG_STEAL_TOP_FOCUS_DISABLED
                assertEquals("trusted API $sdk", full, displayFlags(true, sdk))
            }
        }
    }
}
