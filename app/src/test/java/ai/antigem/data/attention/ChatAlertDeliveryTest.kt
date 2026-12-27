package ai.antigem.data.attention

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatAlertDeliveryTest {
    private fun delivery(
        visible: Boolean, sameChat: Boolean = false, banners: Boolean = true,
        event: Boolean = true, fresh: Boolean = true, sound: Boolean = true
    ) = chatAlertDelivery(visible, sameChat, banners, event, fresh, sound)

    @Test fun freshAlertUsesOneDestinationAndOnlyAnOpenVisibleChatIsExempt() {
        assertEquals(ChatAlertDelivery(true, true), delivery(visible = true))
        assertNull(delivery(visible = true, sameChat = true))
        assertEquals(ChatAlertDelivery(false, true), delivery(visible = false, sameChat = true))
        assertNull(delivery(visible = true, banners = false))
        assertEquals(ChatAlertDelivery(false, true), delivery(visible = false, banners = false))
    }

    @Test fun muteKeepsBothVisualSurfaces() {
        assertEquals(ChatAlertDelivery(true, false), delivery(visible = true, sound = false))
        assertEquals(ChatAlertDelivery(false, false), delivery(visible = false, sound = false))
    }

    @Test fun existingWaitingItemsOnlyRefreshTheShadeQuietly() {
        assertNull(delivery(visible = true, fresh = false))
        assertEquals(ChatAlertDelivery(false, false), delivery(visible = false, fresh = false))
    }

    @Test fun disabledEventsCannotChime() {
        assertNull(delivery(visible = false, event = false))
        assertEquals(ChatAlertDelivery(true, false), delivery(visible = true, event = false))
        assertNull(delivery(visible = true, banners = false, event = false))
    }
}
